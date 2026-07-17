"""
Missing vehicle check.

Calls the Spring Boot backend to check whether a detected plate number
is listed in the missing_vehicles table.

Falls back gracefully if the backend is unreachable (returns not-found).
"""
import logging

import httpx

from config import BACKEND_URL, BACKEND_AI_TOKEN

logger = logging.getLogger(__name__)

_HEADERS = {"Authorization": f"Bearer {BACKEND_AI_TOKEN}"} if BACKEND_AI_TOKEN else {}


def is_missing_vehicle(plate: str) -> dict:
    """
    Query backend /api/ai/missing-check?plate=<plate>

    Returns:
    {
      "is_missing":    bool
      "vehicle_number": str
      "status":        str   — e.g. "REPORTED" | "INVESTIGATING"
      "owner_name":    str | None
      "station_id":    str | None
      "error":         str | None  — set if backend unreachable
    }
    """
    if not plate:
        return _not_found(plate)

    url = f"{BACKEND_URL}/api/ai/missing-check"
    try:
        with httpx.Client(timeout=5.0) as client:
            resp = client.get(url, params={"plate": plate}, headers=_HEADERS)
        if resp.status_code == 200:
            data = resp.json()
            # Backend response: { success: true, data: { isMissing, vehicleNumber, ... } }
            payload = data.get("data", {})
            return {
                "is_missing":     payload.get("isMissing", False),
                "vehicle_number": plate,
                "status":         payload.get("status", ""),
                "owner_name":     payload.get("ownerName"),
                "station_id":     payload.get("stationId"),
                "error":          None,
            }
        logger.warning("[MISSING] Backend returned %d for plate %s", resp.status_code, plate)
    except Exception as exc:
        logger.warning("[MISSING] Backend unreachable: %s", exc)
        return {**_not_found(plate), "error": str(exc)}

    return _not_found(plate)


def _not_found(plate: str) -> dict:
    return {
        "is_missing":     False,
        "vehicle_number": plate,
        "status":         "",
        "owner_name":     None,
        "station_id":     None,
        "error":          None,
    }
