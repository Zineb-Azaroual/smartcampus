from fastapi.testclient import TestClient

from app.core.config import Settings
from app.main import create_app


def test_health_reports_service_metadata() -> None:
    settings = Settings(
        _env_file=None,
        app_name="Test AI Service",
        app_version="9.9.9",
        environment="test",
    )

    with TestClient(create_app(settings)) as client:
        response = client.get("/health")

    assert response.status_code == 200
    assert response.json() == {
        "status": "UP",
        "service": "Test AI Service",
        "version": "9.9.9",
        "environment": "test",
    }
