from fastapi.testclient import TestClient

import ai_gateway


def test_reports_ok_and_version(client: TestClient) -> None:
    response = client.get("/health")

    assert response.status_code == 200
    assert response.json() == {"status": "ok", "version": ai_gateway.__version__}


def test_generated_api_docs_are_off(client: TestClient) -> None:
    # The contract is the hand-written OpenAPI file, not FastAPI's generated one.
    assert client.get("/openapi.json").status_code == 404
    assert client.get("/docs").status_code == 404
