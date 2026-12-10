"""Unit and API tests for PulseGrid AI Worker."""

from fastapi.testclient import TestClient

from app.main import app
from app.rag import chunk_text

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
