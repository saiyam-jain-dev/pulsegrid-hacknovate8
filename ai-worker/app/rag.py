"""Sentence-aware chunking, lightweight vector embeddings, and grounded RAG helpers."""

from __future__ import annotations

import hashlib
import math
import re
from dataclasses import dataclass

VECTOR_DIM = 256
STOPWORDS = {
    "the", "a", "an", "is", "are", "was", "were", "in", "on", "at", "for",
    "to", "of", "and", "or", "with", "this", "that", "what", "how", "when",
    "who", "which", "be", "by", "as", "it", "from", "under", "if",
}

SYNONYM_GROUPS = {
    "cardiac": "heart",
    "myocardial": "heart",
    "chest": "heart",
    "respiratory": "breathing",
    "hypoxia": "oxygen",
    "spo2": "oxygen",
    "breathless": "breathing",
    "pediatric": "child",
    "infant": "child",
    "glucose": "insulin",
    "diabetic": "insulin",
    "diabetes": "insulin",
    "fever": "temperature",
    "pyrexia": "temperature",
}


@dataclass
class StoredChunk:
    document_id: str
    document_title: str
    category: str
    chunk_index: int
    content: str
    embedding: list[float]


def normalize_tokens(text: str) -> list[str]:
    """Lowercase, normalize medical synonyms, and remove trivial stopwords."""
    raw = re.findall(r"[a-z0-9]+", text.lower())
    tokens: list[str] = []
    for tok in raw:
        if tok in STOPWORDS or len(tok) < 2:
            continue
        tokens.append(SYNONYM_GROUPS.get(tok, tok))
    return tokens


def chunk_text(text: str, max_chars: int = 450, overlap_sentences: int = 1) -> list[str]:
    """Split text into sentence-aware chunks without cutting medical instructions mid-sentence."""
    cleaned = re.sub(r"\s+", " ", text).strip()
    if not cleaned:
        return []

    sentences = re.split(r"(?<=[.!?])\s+", cleaned)
    chunks: list[str] = []
    current: list[str] = []
    current_len = 0

    for sentence in sentences:
        s = sentence.strip()
        if not s:
            continue
        if current and current_len + len(s) + 1 > max_chars:
            chunks.append(" ".join(current))
            tail = current[-overlap_sentences:] if overlap_sentences > 0 else []
            current = list(tail)
            current_len = sum(len(x) + 1 for x in current)
        current.append(s)
        current_len += len(s) + 1

    if current:
        chunks.append(" ".join(current))
    return chunks


def embed_text(text: str) -> list[float]:
    """Build a normalized 256-dim semantic/token vector suitable for offline edge mode."""
    vec = [0.0] * VECTOR_DIM
    tokens = normalize_tokens(text)
    if not tokens:
        return vec

    for tok in tokens:
        digest = hashlib.sha256(tok.encode("utf-8")).digest()
        idx = int.from_bytes(digest[:2], "big") % VECTOR_DIM
        sign = 1.0 if digest[2] % 2 == 0 else -1.0
        vec[idx] += sign

        # Add character trigram signal for partial medical term matching
        if len(tok) >= 4:
            for i in range(len(tok) - 2):
                tri = tok[i : i + 3]
                td = hashlib.md5(tri.encode("utf-8")).digest()
                tidx = int.from_bytes(td[:2], "big") % VECTOR_DIM
                vec[tidx] += 0.35

    norm = math.sqrt(sum(v * v for v in vec))
    if norm == 0.0:
        return vec
    return [v / norm for v in vec]


def cosine_similarity(a: list[float], b: list[float]) -> float:
    return sum(x * y for x, y in zip(a, b))


def infer_structured_triage(question: str, excerpts: list[str]) -> dict:
    """Derive deterministic structured triage fields grounded in retrieved protocol text."""
    combined = f"{question} {' '.join(excerpts)}".lower()
    if any(w in combined for w in ["critical", "oxygen", "spo2", "unconscious", "cardiac", "heart", "bleeding"]):
        severity = "CRITICAL"
    elif any(w in combined for w in ["urgent", "insulin", "high fever", "fracture", "dehydration"]):
        severity = "HIGH"
    elif excerpts:
        severity = "MEDIUM"
    else:
        severity = "UNKNOWN"

    suggested_item = "general_medical_kit"
    for keyword, item in [
        ("oxygen", "oxygen_cylinders"),
        ("insulin", "insulin_vials"),
        ("blood", "blood_units"),
        ("antibiotic", "antibiotics"),
        ("ors", "oral_rehydration_salts"),
    ]:
        if keyword in combined:
            suggested_item = item
            break

    return {
        "recommendedSeverity": severity,
        "suggestedSupplyItem": suggested_item,
        "grounded": len(excerpts) > 0,
        "protocolCount": len(excerpts),
    }
