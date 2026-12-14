"""FastAPI AI/PDF Worker for PulseGrid SOP ingestion and cited RAG Q&A."""

from __future__ import annotations

import io
import uuid
from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from pydantic import BaseModel, Field
from pypdf import PdfReader

from app.rag import (
    StoredChunk,
    chunk_text,
    cosine_similarity,
    embed_text,
    infer_structured_triage,
    normalize_tokens,
)

app = FastAPI(title="PulseGrid AI Worker", version="1.0.0")

# In-memory store for standalone worker runs; Java/Postgres persists chunks in full stack
CHUNKS: list[StoredChunk] = []
DOCUMENTS: dict[str, dict] = {}


class IngestRequest(BaseModel):
    document_id: str | None = None
    title: str = Field(..., min_length=2)
    category: str = Field(default="SOP")
    content: str = Field(..., min_length=10)


class QueryRequest(BaseModel):
    question: str = Field(..., min_length=3)
    top_k: int = Field(default=3, ge=1, le=10)


def _seed_default_sop() -> None:
    """Seed one emergency triage SOP so out-of-the-box demos work immediately."""
    if DOCUMENTS:
        return
    default_text = "Training exercise only. The sample drill labels a respiratory case with SpO2 below 90 percent as CRITICAL and records a request for oxygen_cylinders. The reviewer checks stock before marking the simulated dispatch. In the diabetes drill the insulin_vials request has HIGH priority. The pediatric drill files acute watery diarrhea in children under dehydration and uses the HIGH priority sample request for oral_rehydration_salts."
    _index_document("sop-default-01", "Supply drill handbook v1", "CLINICAL_SOP", default_text)


def _index_document(doc_id: str, title: str, category: str, content: str) -> dict:
    chunks = chunk_text(content)
    if not chunks:
        raise HTTPException(status_code=400, detail="Document contains no extractable text")

    # Replace existing chunks if re-indexing same document_id
    CHUNKS[:] = [c for c in CHUNKS if c.document_id != doc_id]
    for idx, text in enumerate(chunks):
        CHUNKS.append(
            StoredChunk(
                document_id=doc_id,
                document_title=title,
                category=category,
                chunk_index=idx,
                content=text,
                embedding=embed_text(text),
            )
        )

    meta = {
        "documentId": doc_id,
        "title": title,
        "category": category,
        "chunkCount": len(chunks),
    }
    DOCUMENTS[doc_id] = meta
    return meta


_seed_default_sop()


@app.get("/health")
def health() -> dict:
    return {
        "status": "up",
        "documentsIndexed": len(DOCUMENTS),
        "chunksIndexed": len(CHUNKS),
    }


@app.get("/documents")
def list_documents() -> list[dict]:
    return list(DOCUMENTS.values())


@app.post("/ingest")
def ingest_text(req: IngestRequest) -> dict:
    doc_id = req.document_id or f"sop-{uuid.uuid4().hex[:8]}"
    return _index_document(doc_id, req.title, req.category, req.content)


@app.post("/ingest-pdf")
async def ingest_pdf(
    title: str = Form(...),
    category: str = Form("CLINICAL_SOP"),
    file: UploadFile = File(...),
) -> dict:
    max_bytes = 5 * 1024 * 1024
    raw = await file.read(max_bytes + 1)
    if len(raw) > max_bytes:
        raise HTTPException(status_code=413, detail="PDF exceeds 5 MiB")
    if not raw:
        raise HTTPException(status_code=400, detail="Uploaded file is empty")
    try:
        reader = PdfReader(io.BytesIO(raw))
        extracted = "\n".join((page.extract_text() or "") for page in reader.pages).strip()
    except Exception as exc:
        raise HTTPException(status_code=400, detail="Invalid or unreadable PDF file") from exc
    if not extracted:
        raise HTTPException(status_code=400, detail="No readable text found in PDF")
    doc_id = f"sop-{uuid.uuid4().hex[:8]}"
    return _index_document(doc_id, title, category, extracted)


@app.post("/query")
def query_sops(req: QueryRequest) -> dict:
    q_tokens = set(normalize_tokens(req.question))
    if not CHUNKS or not q_tokens:
        return {
            "answer": "No matching protocol found in uploaded documents.",
            "citations": [],
            "structuredTriage": infer_structured_triage(req.question, []),
        }

    q_vec = embed_text(req.question)

    scored: list[tuple[float, StoredChunk]] = []
    for chunk in CHUNKS:
        vec_score = cosine_similarity(q_vec, chunk.embedding)
        c_tokens = set(normalize_tokens(f"{chunk.document_title} {chunk.content}"))
        overlap = len(q_tokens & c_tokens) / len(q_tokens)
        if not ((q_tokens & c_tokens) - {"critical", "high", "low", "medium", "urgent"}):
            continue
        combined_score = 0.60 * vec_score + 0.40 * overlap
        scored.append((combined_score, chunk))

    scored.sort(key=lambda pair: pair[0], reverse=True)
    top_matches = [(s, c) for s, c in scored[: req.top_k] if s >= 0.16]

    if not top_matches:
        return {
            "answer": "No matching protocol found in uploaded documents.",
            "citations": [],
            "structuredTriage": infer_structured_triage(req.question, []),
        }

    citations = [
        {
            "documentId": chunk.document_id,
            "documentTitle": chunk.document_title,
            "chunkIndex": chunk.chunk_index,
            "score": round(score, 3),
            "excerpt": chunk.content,
        }
        for score, chunk in top_matches
    ]

    lead_excerpt = top_matches[0][1].content
    answer = (
        f"Based on {top_matches[0][1].document_title} (chunk #{top_matches[0][1].chunk_index}): "
        f"{lead_excerpt}"
    )

    return {
        "answer": answer,
        "citations": citations,
        "structuredTriage": infer_structured_triage(req.question, [c.content for _, c in top_matches]),
    }
