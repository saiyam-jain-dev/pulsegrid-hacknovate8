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
    "who", "which", "be", "by", "as", "it", "from", "under", "if", "should",
    "do", "does", "we", "can", "could", "would", "have", "has", "need",
    "give", "use", "tell", "about", "please",
}

SYNONYM_GROUPS = {
    "cardiac": "heart",
    "myocardial": "heart",
    "chest": "heart",
    "respiratory": "breathing",
    "hypoxia": "oxygen",
    "spo2": "oxygen",
    "breathless": "breathing",
    "breathlessness": "breathing",
    "pediatric": "child",
    "children": "child",
    "infant": "child",
    "glucose": "insulin",
    "diabetic": "insulin",
    "diabetes": "insulin",
    "ketoacidosis": "insulin",
    "fever": "temperature",
    "pyrexia": "temperature",
    "burns": "burn",
    "thermal": "burn",
    "diarrhea": "dehydration",
    "watery": "dehydration",
    "ors": "rehydration",
    "oral": "rehydration",
    "hemorrhage": "bleeding",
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


def _split_oversized_sentence(sentence: str, max_chars: int) -> list[str]:
    """Break an unpunctuated or overly long sentence on word boundaries."""
    words = sentence.split()
    pieces: list[str] = []
    buf: list[str] = []
    buf_len = 0
    for word in words:
        added = len(word) + (1 if buf else 0)
        if buf and buf_len + added > max_chars:
            pieces.append(" ".join(buf))
            buf = [word]
            buf_len = len(word)
        else:
            buf.append(word)
            buf_len += added
    if buf:
        pieces.append(" ".join(buf))
    return pieces


def chunk_text(text: str, max_chars: int = 450, overlap_sentences: int = 1) -> list[str]:
    """Split text into sentence-aware chunks without cutting medical instructions mid-sentence."""
    cleaned = re.sub(r"\s+", " ", text).strip()
    if not cleaned:
        return []

    raw_sentences = re.split(r"(?<=[.!?])\s+", cleaned)
    sentences: list[str] = []
    for raw in raw_sentences:
        s = raw.strip()
        if not s:
            continue
        if len(s) > max_chars:
            sentences.extend(_split_oversized_sentence(s, max_chars))
        else:
            sentences.append(s)

    chunks: list[str] = []
    current: list[str] = []
    current_len = 0

    for s in sentences:
        if current and current_len + len(s) + 1 > max_chars:
            chunks.append(" ".join(current))
            tail = current[-overlap_sentences:] if overlap_sentences > 0 else []
            current = list(tail)
            current_len = sum(len(x) + 1 for x in current)
            if current and current_len + len(s) + 1 > max_chars:
                current = []
                current_len = 0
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

        # Add signed character trigram signal for partial medical term matching
        if len(tok) >= 4:
            for i in range(len(tok) - 2):
                tri = tok[i : i + 3]
                td = hashlib.md5(tri.encode("utf-8")).digest()
                tidx = int.from_bytes(td[:2], "big") % VECTOR_DIM
                tsign = 1.0 if td[2] % 2 == 0 else -1.0
                vec[tidx] += 0.35 * tsign

    norm = math.sqrt(sum(v * v for v in vec))
    if norm == 0.0:
        return vec
    return [v / norm for v in vec]


def cosine_similarity(a: list[float], b: list[float]) -> float:
    return sum(x * y for x, y in zip(a, b))


def _select_relevant_sentences(question: str, excerpts: list[str]) -> str:
    """Pick the sentences inside retrieved excerpts most aligned with the question."""
    q_tokens = set(normalize_tokens(question))
    best_score = -1.0
    best_sentences: list[str] = []

    for rank, excerpt in enumerate(excerpts):
        rank_bonus = 0.05 if rank == 0 else 0.0
        for sent in re.split(r"(?<=[.!?])\s+", excerpt.strip()):
            if not sent:
                continue
            s_tokens = set(normalize_tokens(sent))
            overlap = len(q_tokens & s_tokens) / max(len(q_tokens), 1)
            score = overlap + rank_bonus
            if score > best_score:
                best_score = score
                best_sentences = [sent]
            elif abs(score - best_score) < 1e-6 and score > 0:
                best_sentences.append(sent)

    return " ".join(best_sentences) if best_sentences else excerpts[0]


def infer_structured_triage(question: str, excerpts: list[str]) -> dict:
    """Derive deterministic structured triage fields grounded in retrieved protocol text."""
    if not excerpts:
        return {
            "recommendedSeverity": "UNKNOWN",
            "suggestedSupplyItem": "none",
            "grounded": False,
            "protocolCount": 0,
        }

    focused = _select_relevant_sentences(question, excerpts)
    combined = f"{question} {focused}".lower()
    if any(w in combined for w in ["critical", "oxygen", "spo2", "unconscious", "cardiac", "heart", "bleeding", "hemorrhage"]):
        severity = "CRITICAL"
    elif any(w in combined for w in ["high", "urgent", "insulin", "fever", "fracture", "dehydration", "diarrhea"]):
        severity = "HIGH"
    else:
        severity = "MEDIUM"

    suggested_item = "general_medical_kit"
    best_hits = 0
    for keywords, item in [
        (("oxygen", "spo2", "hypoxia"), "oxygen_cylinders"),
        (("insulin", "glucose", "diabetic", "ketoacidosis"), "insulin_vials"),
        (("oral_rehydration_salts", "rehydration", "diarrhea", "ors"), "oral_rehydration_salts"),
        (("sterile_dressings", "burn"), "sterile_dressings"),
        (("blood", "hemorrhage"), "blood_units"),
        (("antibiotic",), "antibiotics"),
    ]:
        hits = sum(1 for kw in keywords if kw in combined)
        if hits > best_hits:
            best_hits = hits
            suggested_item = item

    return {
        "recommendedSeverity": severity,
        "suggestedSupplyItem": suggested_item,
        "grounded": True,
        "protocolCount": len(excerpts),
    }
