import uuid

from fastapi.testclient import TestClient

from app.main import app, distance_km


def register(client: TestClient, label: str) -> dict:
    response = client.post(
        "/auth/register",
        json={
            "email": f"{label}-{uuid.uuid4().hex[:8]}@example.test",
            "display_name": label,
            "password": "safe-test-password-123",
        },
    )
    assert response.status_code == 201, response.text
    return {"Authorization": f"Bearer {response.json()['access_token']}"}


def test_health_and_distance():
    with TestClient(app) as client:
        response = client.get("/health")
        assert response.status_code == 200
        assert response.json()["status"] == "ok"

    assert distance_km(0, 0, 0, 0) == 0
    assert 110 < distance_km(0, 0, 0, 1) < 112


def test_request_offer_chat_and_notification_flow():
    with TestClient(app) as client:
        owner_headers = register(client, "Owner")
        helper_headers = register(client, "Helper")

        created = client.post(
            "/requests",
            headers=owner_headers,
            json={
                "title": "Help carry grocery bags",
                "description": "Could someone help carry two grocery bags to my building?",
                "category": "daily",
                "latitude": 36.8969,
                "longitude": 30.7133,
                "public_location_note": "Near the public park entrance",
            },
        )
        assert created.status_code == 201, created.text
        request_id = created.json()["id"]
        assert created.json()["public_location_note"] == "Near the public park entrance"

        nearby_before_offer = client.post(
            "/requests/nearby",
            headers=helper_headers,
            json={"latitude": 36.8970, "longitude": 30.7135, "radius_km": 15},
        )
        assert nearby_before_offer.status_code == 200, nearby_before_offer.text
        before = next(item for item in nearby_before_offer.json() if item["id"] == request_id)
        assert before["public_location_note"] is None

        offer = client.post(f"/requests/{request_id}/offers", headers=helper_headers)
        assert offer.status_code == 201, offer.text
        offer_id = offer.json()["id"]

        request_after_offer = client.get(f"/requests/{request_id}", headers=helper_headers)
        assert request_after_offer.status_code == 200
        assert request_after_offer.json()["public_location_note"] == "Near the public park entrance"

        nearby = client.post(
            "/requests/nearby",
            headers=helper_headers,
            json={"latitude": 36.8970, "longitude": 30.7135, "radius_km": 15},
        )
        assert nearby.status_code == 200, nearby.text
        assert any(item["id"] == request_id for item in nearby.json())
        assert "latitude" not in nearby.json()[0]
        assert "longitude" not in nearby.json()[0]

        message = client.post(
            f"/offers/{offer_id}/messages",
            headers=helper_headers,
            json={"text": "Hello! I can help. Which entrance should I use?"},
        )
        assert message.status_code == 201, message.text

        messages = client.get(f"/offers/{offer_id}/messages", headers=owner_headers)
        assert messages.status_code == 200
        assert len(messages.json()) == 1

        notifications = client.get("/notifications", headers=owner_headers)
        assert notifications.status_code == 200
        assert any(item["kind"] == "new_offer" for item in notifications.json())
        assert any(item["kind"] == "new_message" for item in notifications.json())


def test_nearby_limit_cannot_exceed_15_km():
    with TestClient(app) as client:
        headers = register(client, "RadiusTest")
        response = client.post(
            "/requests/nearby",
            headers=headers,
            json={"latitude": 36.9, "longitude": 30.7, "radius_km": 25},
        )
        assert response.status_code == 422
