"""Unit and API tests for PulseGrid AI Worker."""

from fastapi.testclient import TestClient

from app.main import app
from app.rag import chunk_text, infer_structured_triage

client = TestClient(app)


def test_health_reports_seeded_sop():
    res = client.get("/health")
    assert res.status_code == 200
    body = res.json()
    assert body["status"] == "up"
    assert body["documentsIndexed"] >= 1


def test_chunk_text_respects_sentence_boundaries():
    text = "First sentence here. Second medical rule stays intact. Third instruction follows."
    chunks = chunk_text(text, max_chars=55, overlap_sentences=1)
    assert len(chunks) >= 2
    assert all(c.endswith(".") for c in chunks)


def test_ingest_and_cited_query_returns_structured_triage():
    ingest = client.post(
        "/ingest",
        json={
            "document_id": "sop-test-burn",
            "title": "Burn Unit Protocol",
            "category": "CLINICAL_SOP",
            "content": (
                "Thermal Burn Protocol: Cool burn area with clean water for 20 minutes. "
                "For severe burns above 20 percent body area, mark severity CRITICAL and request sterile_dressings."
            ),
        },
    )
    assert ingest.status_code == 200
    assert ingest.json()["chunkCount"] >= 1

    query = client.post("/query", json={"question": "How to treat severe thermal burn?", "top_k": 2})
    assert query.status_code == 200
    data = query.json()
    assert len(data["citations"]) >= 1
    assert data["citations"][0]["documentTitle"] == "Burn Unit Protocol"
    assert data["structuredTriage"]["grounded"] is True
    assert data["structuredTriage"]["recommendedSeverity"] == "CRITICAL"


def test_unrelated_query_refuses_gracefully():
    res = client.post("/query", json={"question": "quantum rocket propulsion orbital mechanics", "top_k": 3})
    assert res.status_code == 200
    data = res.json()
    assert data["citations"] == []
    assert "No matching protocol" in data["answer"]
    assert data["structuredTriage"]["grounded"] is False


def test_ungrounded_query_with_emergency_words_does_not_hallucinate_triage():
    triage = infer_structured_triage("oxygen critical failure", [])
    assert triage["grounded"] is False
    assert triage["recommendedSeverity"] == "UNKNOWN"
    assert triage["suggestedSupplyItem"] == "none"

    res = client.post("/query", json={"question": "asteroid telemetry critical propulsion", "top_k": 3})
    assert res.status_code == 200
    data = res.json()
    assert data["citations"] == []
    assert data["structuredTriage"]["grounded"] is False
    assert data["structuredTriage"]["recommendedSeverity"] == "UNKNOWN"
    assert data["structuredTriage"]["suggestedSupplyItem"] == "none"


def test_chunk_text_splits_unpunctuated_long_blocks():
    text = " ".join(["protocol"] * 80)
    chunks = chunk_text(text, max_chars=120, overlap_sentences=1)
    assert len(chunks) >= 4
    assert all(len(c) <= 120 for c in chunks)


def test_pediatric_diarrhea_query_extracts_ors_and_high_severity():
    res = client.post("/query", json={"question": "What to do for acute watery diarrhea in children?", "top_k": 2})
    assert res.status_code == 200
    data = res.json()
    assert len(data["citations"]) >= 1
    assert data["structuredTriage"]["grounded"] is True
    assert data["structuredTriage"]["recommendedSeverity"] == "HIGH"
    assert data["structuredTriage"]["suggestedSupplyItem"] == "oral_rehydration_salts"


def test_reingest_replaces_existing_document_chunks():
    first = client.post(
        "/ingest",
        json={
            "document_id": "sop-replace-test",
            "title": "Field Triage Draft",
            "category": "CLINICAL_SOP",
            "content": "Initial draft note about splints and fracture care.",
        },
    )
    assert first.status_code == 200

    second = client.post(
        "/ingest",
        json={
            "document_id": "sop-replace-test",
            "title": "Field Triage Final",
            "category": "CLINICAL_SOP",
            "content": "Updated instruction: administer antibiotics for open compound wound infections.",
        },
    )
    assert second.status_code == 200

    docs = client.get("/documents").json()
    matching = [d for d in docs if d["documentId"] == "sop-replace-test"]
    assert len(matching) == 1
    assert matching[0]["title"] == "Field Triage Final"


def test_ingest_pdf_rejects_empty_and_corrupt_files():
    empty_res = client.post(
        "/ingest-pdf",
        data={"title": "Empty", "category": "CLINICAL_SOP"},
        files={"file": ("empty.pdf", b"", "application/pdf")},
    )
    assert empty_res.status_code == 400

    corrupt_res = client.post(
        "/ingest-pdf",
        data={"title": "Bad", "category": "CLINICAL_SOP"},
        files={"file": ("bad.pdf", b"not-a-pdf", "application/pdf")},
    )
    assert corrupt_res.status_code == 400


def test_oversized_pdf_rejected_before_parsing():
    res = client.post("/ingest-pdf", data={"title": "Large file"},
                      files={"file": ("large.pdf", b"0" * (5 * 1024 * 1024 + 1), "application/pdf")})
    assert res.status_code == 413
