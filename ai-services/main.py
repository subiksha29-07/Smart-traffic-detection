"""
Smart Traffic AI Service — FastAPI application.

Endpoints:
  GET  /health                  — liveness check
  POST /analyze                 — analyse a single base64 image
  POST /detect                  — upload image file, get YOLO detections
  POST /ocr                     — upload image file, get plate text
  POST /scan                    — full pipeline: detections + plate + violations
  POST /scan-video              — upload video file, returns per-frame results
  POST /camera-start            — start real-time camera processing (background)
  GET  /camera-stop             — stop the running camera task
  GET  /camera-results          — get results captured so far
"""

import asyncio
import logging
import tempfile
import os
import time
from contextlib import asynccontextmanager
from dataclasses import asdict
from typing import Annotated

import cv2
import numpy as np
from fastapi import FastAPI, File, Form, HTTPException, UploadFile, WebSocket, WebSocketDisconnect
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel

from config import FINE_TABLE
from missing_vehicle_checker import is_missing_vehicle
from ocr import read_plate
from plate_extractor import extract_plate_from_image
from utils import decode_base64_image, is_good_quality, encode_image_base64
from violation_detector import analyse_frame, check_signal_jumping, draw_violations
from video_processor import process_video_file, process_camera_stream

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(name)s — %(message)s",
)
logger = logging.getLogger(__name__)

# ── Camera state (single-task, in-memory) ─────────────────────────────
_camera_task: asyncio.Task | None = None
_camera_results: list = []
_camera_running = False
_models_ready = False
_model_load_error: str | None = None
AI_BUILD = "live-camera-v3-2026-07-15"


async def _warm_optional_models() -> None:
    """Warm non-essential models without delaying live-object readiness."""
    try:
        from helmet import _get_model as _get_helmet_model, using_dedicated_helmet_model
        if not using_dedicated_helmet_model():
            logger.info("=== No dedicated helmet model configured; skipping optional warm-up ===")
            return
        await asyncio.to_thread(_get_helmet_model)
        logger.info("=== Optional helmet model warmed ===")
    except Exception:
        # Object/red-signal detection remains usable if a custom helmet model
        # is unavailable or fails to initialise.
        logger.exception("Optional helmet model warm-up failed")


@asynccontextmanager
async def lifespan(app: FastAPI):
    global _models_ready, _model_load_error
    logger.info("=== Smart Traffic AI Service starting ===")
    _models_ready = False
    _model_load_error = None
    # The general YOLO detector is all that is required to start the live
    # camera.  The dedicated helmet model is warmed in the background so it
    # cannot hold the UI on "Loading AI model" during application startup.
    try:
        from yolo import _get_model
        _get_model()
        _models_ready = True
        asyncio.create_task(_warm_optional_models())
        logger.info("=== Live object model loaded and ready ===")
    except Exception as e:
        _model_load_error = str(e)
        logger.exception("Model pre-warm failed; service will remain unavailable")
    yield
    logger.info("=== AI Service shutting down ===")


app = FastAPI(
    title="Smart Traffic AI Service",
    version="2.0.0",
    description="Vehicle detection, plate OCR, violation analysis",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)


# ── Request / Response models ─────────────────────────────────────────

class AnalyzeRequest(BaseModel):
    imageBase64: str
    checkMissing: bool = True
    speedLimitKmh: float = 60.0


class CameraStartRequest(BaseModel):
    cameraSource: int | str = 0
    maxFrames: int = 100
    speedLimitKmh: float = 60.0


LIVE_CONFIDENCE_THRESHOLD = 0.25
LIVE_FALLBACK_CONFIDENCE_THRESHOLD = 0.12
LIVE_COOLDOWN_SECONDS = 7.0
LIVE_CONFIRMATION_FRAMES = 3


def _center_y(box: dict) -> float:
    return (box["y1"] + box["y2"]) / 2


def _overlaps(a: dict, b: dict) -> bool:
    ix1 = max(a["x1"], b["x1"])
    iy1 = max(a["y1"], b["y1"])
    ix2 = min(a["x2"], b["x2"])
    iy2 = min(a["y2"], b["y2"])
    inter = max(0, ix2 - ix1) * max(0, iy2 - iy1)
    if inter <= 0:
        return False
    area_a = max(1, (a["x2"] - a["x1"]) * (a["y2"] - a["y1"]))
    return (inter / area_a) > 0.05


def _center(box: dict) -> tuple[float, float]:
    return ((box["x1"] + box["x2"]) / 2, (box["y1"] + box["y2"]) / 2)


def _center_inside_expanded(inner: dict, outer: dict, x_pad_ratio: float = 0.25, y_pad_ratio: float = 0.20) -> bool:
    cx, cy = _center(inner)
    width = outer["x2"] - outer["x1"]
    height = outer["y2"] - outer["y1"]
    return (
        outer["x1"] - width * x_pad_ratio <= cx <= outer["x2"] + width * x_pad_ratio
        and outer["y1"] - height * y_pad_ratio <= cy <= outer["y2"] + height * y_pad_ratio
    )


def _person_near_motorcycle(person: dict, motorcycle: dict) -> bool:
    if _overlaps(person, motorcycle):
        return True
    person_cx, _ = _center(person)
    bike_width = motorcycle["x2"] - motorcycle["x1"]
    horizontal_match = motorcycle["x1"] - bike_width * 0.70 <= person_cx <= motorcycle["x2"] + bike_width * 0.70
    vertical_match = person["y2"] >= motorcycle["y1"] - 140 and person["y1"] <= motorcycle["y2"] + 80
    return horizontal_match and vertical_match


def _phone_near_rider(phone: dict, person: dict) -> bool:
    if _overlaps(phone, person):
        return True
    cx, cy = _center(phone)
    width = person["x2"] - person["x1"]
    height = person["y2"] - person["y1"]
    return (
        person["x1"] - width * 0.25 <= cx <= person["x2"] + width * 0.25
        and person["y1"] - height * 0.10 <= cy <= person["y1"] + height * 0.70
    )


def _find_display_region(img: np.ndarray) -> tuple[int, int, int, int] | None:
    """Find the bright road/video rectangle inside a mostly dark webcam frame."""
    height, width = img.shape[:2]
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    _, mask = cv2.threshold(gray, 35, 255, cv2.THRESH_BINARY)
    kernel = cv2.getStructuringElement(cv2.MORPH_RECT, (9, 9))
    mask = cv2.morphologyEx(mask, cv2.MORPH_CLOSE, kernel, iterations=2)
    contours, _ = cv2.findContours(mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)

    best = None
    best_area = 0
    frame_area = width * height
    for contour in contours:
        x, y, crop_width, crop_height = cv2.boundingRect(contour)
        area = crop_width * crop_height
        if area < frame_area * 0.06:
            continue
        aspect = crop_width / max(1, crop_height)
        if not 0.35 <= aspect <= 2.4:
            continue
        if area > best_area:
            best_area = area
            best = (x, y, min(width, x + crop_width), min(height, y + crop_height))
    return best


def _detect_in_region(img: np.ndarray, region: tuple[int, int, int, int], scale: float, detect_objects) -> list[dict]:
    x1, y1, x2, y2 = region
    crop = img[y1:y2, x1:x2]
    if crop.size == 0:
        return []
    enlarged = cv2.resize(crop, None, fx=scale, fy=scale, interpolation=cv2.INTER_CUBIC)
    detections = detect_objects(enlarged)
    for det in detections:
        det["x1"] = int(det["x1"] / scale) + x1
        det["x2"] = int(det["x2"] / scale) + x1
        det["y1"] = int(det["y1"] / scale) + y1
        det["y2"] = int(det["y2"] / scale) + y1
        det["source"] = "display_crop"
    return detections


def _detect_live_objects(img: np.ndarray) -> tuple[list[dict], bool]:
    """Run full-frame YOLO, then enlarge the centre if no vehicle is found."""
    from config import VEHICLE_CLASSES
    from yolo import detect_objects

    # Cropping out the webcam bezel/phone border makes small riders much more
    # visible, but their COCO confidence can still be below the full-scene
    # threshold. Keep this lower threshold limited to those fallback crops.
    def detect_fallback(crop: np.ndarray) -> list[dict]:
        return detect_objects(crop, confidence=LIVE_FALLBACK_CONFIDENCE_THRESHOLD)

    detections = detect_objects(img)
    if any(d["class_id"] in VEHICLE_CLASSES for d in detections):
        return detections, False

    height, width = img.shape[:2]
    combined = list(detections)

    display_region = _find_display_region(img)
    if display_region:
        combined += _detect_in_region(img, display_region, 2.4, detect_fallback)
        if any(d["class_id"] in VEHICLE_CLASSES for d in combined) or any(d["class_id"] == 0 for d in combined):
            return combined, True

    x1, x2 = int(width * 0.08), int(width * 0.92)
    y1, y2 = int(height * 0.05), int(height * 0.95)
    crop = img[y1:y2, x1:x2]
    if crop.size == 0:
        return detections, False
    enlarged = cv2.resize(crop, None, fx=1.8, fy=1.8, interpolation=cv2.INTER_CUBIC)
    scale = 1.8
    fallback = detect_fallback(enlarged)
    for det in fallback:
        det["x1"] = int(det["x1"] / scale) + x1
        det["x2"] = int(det["x2"] / scale) + x1
        det["y1"] = int(det["y1"] / scale) + y1
        det["y2"] = int(det["y2"] / scale) + y1
        det["source"] = "center_crop"
    combined += fallback

    # A phone screen often yields a rider box but hides the motorcycle class.
    # Search a larger region below each detected person for the vehicle.
    person_detections = [d for d in combined if d["class_id"] == 0]
    for person in person_detections:
        person_height = person["y2"] - person["y1"]
        person_width = person["x2"] - person["x1"]
        px1 = max(0, int(person["x1"] - person_width * 0.60))
        px2 = min(width, int(person["x2"] + person_width * 0.60))
        py1 = max(0, int(person["y1"] + person_height * 0.20))
        py2 = min(height, int(person["y2"] + person_height * 1.10))
        person_crop = img[py1:py2, px1:px2]
        if person_crop.size == 0:
            continue
        enlarged_person_crop = cv2.resize(person_crop, None, fx=2.2, fy=2.2, interpolation=cv2.INTER_CUBIC)
        for det in detect_fallback(enlarged_person_crop):
            det["x1"] = int(det["x1"] / 2.2) + px1
            det["x2"] = int(det["x2"] / 2.2) + px1
            det["y1"] = int(det["y1"] / 2.2) + py1
            det["y2"] = int(det["y2"] / 2.2) + py1
            det["source"] = "person_crop"
            combined.append(det)
    return combined, True


def _find_phone_screen_plate_region(img: np.ndarray):
    """
    Try to detect the bright phone/tablet screen in the camera frame
    and return a crop of its lower portion where the number plate appears.
    Falls back to None if no bright rectangle is found.
    """
    import cv2
    h, w = img.shape[:2]
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    # Threshold to find bright regions (phone screens are bright)
    _, thresh = cv2.threshold(gray, 180, 255, cv2.THRESH_BINARY)
    contours, _ = cv2.findContours(thresh, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    best_area = 0
    best_crop = None
    for cnt in contours:
        x, y, cw, ch = cv2.boundingRect(cnt)
        area = cw * ch
        # Must be a reasonable size (at least 10% of frame) and roughly rectangular
        if area > (w * h * 0.08) and cw > 80 and ch > 80:
            # Zoom into lower 40% of the detected screen (where plate is)
            plate_y1 = y + int(ch * 0.55)
            plate_y2 = min(h, y + int(ch * 0.95))
            plate_x1 = max(0, x + int(cw * 0.05))
            plate_x2 = min(w, x + int(cw * 0.95))
            crop = img[plate_y1:plate_y2, plate_x1:plate_x2]
            if crop.size > 0 and area > best_area:
                best_area = area
                best_crop = crop
    return best_crop


def _live_plate_candidate_regions(img: np.ndarray, persons: list[dict]) -> list[tuple[int, int, int, int]]:
    """Return enlarged lower-body and road regions for phone-screen plate OCR."""
    height, width = img.shape[:2]
    regions = [(int(width * 0.12), int(height * 0.42), int(width * 0.88), int(height * 0.94))]
    for person in persons:
        person_width = person["x2"] - person["x1"]
        person_height = person["y2"] - person["y1"]
        regions.append((
            max(0, int(person["x1"] - person_width * 0.60)),
            max(0, int(person["y1"] + person_height * 0.35)),
            min(width, int(person["x2"] + person_width * 0.60)),
            min(height, int(person["y2"] + person_height * 1.10)),
        ))
    return regions


def _analyse_live_frame(img: np.ndarray, tracker=None,
                        original_img: np.ndarray | None = None,
                        run_ocr: bool = True,
                        previous_detections: list[dict] | None = None,
                        expected_y_direction: int = 0,
                        compliance_detections: list[dict] | None = None) -> dict:
    from config import COCO_CELL_PHONE, COCO_MOTORCYCLE, COCO_PERSON, VEHICLE_CLASSES
    from helmet import detect_helmets, using_dedicated_helmet_model

    raw_detections, fallback_detection_used = _detect_live_objects(img)
    # Full-frame detections retain the normal production threshold.  The
    # lower cutoff is accepted only for person/vehicle classes found after a
    # focused crop removed the webcam or phone-screen border.
    fallback_sources = {"display_crop", "center_crop", "person_crop"}
    detections = [
        d for d in raw_detections
        if d["confidence"] >= LIVE_CONFIDENCE_THRESHOLD
        or (
            d.get("source") in fallback_sources
            and d["class_id"] in VEHICLE_CLASSES | {COCO_PERSON}
            and d["confidence"] >= LIVE_FALLBACK_CONFIDENCE_THRESHOLD
        )
    ]
    motorcycles = [d for d in detections if d["class_id"] == COCO_MOTORCYCLE]
    persons = [d for d in detections if d["class_id"] == COCO_PERSON]
    phones = [
        d for d in detections
        if d.get("class_id") == COCO_CELL_PHONE or d.get("class_name", "").lower() in {"cell phone", "mobile phone", "phone"}
    ]

    # A dedicated helmet model runs only when installed.  The base COCO model
    # cannot identify helmets, so running it a second time would only slow the
    # live stream without producing a valid violation.
    helmet_input = "enhanced"
    helmet_detections = detect_helmets(img)
    no_helmet = [d for d in helmet_detections if d.get("helmet_status") == "without"]
    with_helmet = [d for d in helmet_detections if d.get("helmet_status") == "with"]
    dedicated_helmet_model = using_dedicated_helmet_model()
    traffic_lights = [d for d in detections if d["class_name"] == "traffic light"]
    vehicles = [d for d in detections if d["class_id"] in VEHICLE_CLASSES]
    tracked_vehicles = tracker.update(img, vehicles, time.time()) if tracker else vehicles

    best_confidence = max([d["confidence"] for d in detections], default=0.0)
    live_violations: list[dict] = []

    def add_live_violation(vtype: str, confidence: float, description: str, boxes: list[dict] | None = None) -> None:
        nonlocal best_confidence
        if any(v["violation_type"] == vtype for v in live_violations):
            return
        confidence = float(confidence)
        live_violations.append({
            "violation_type": vtype,
            "fine_amount": FINE_TABLE.get(vtype, 0.0),
            "description": description,
            "confidence": round(confidence, 4),
            "bounding_boxes": boxes or [],
        })
        best_confidence = max(best_confidence, confidence)

    # Generic COCO detections are useful to locate a rider, but are not proof
    # of an uncovered head. A ticket requires the dedicated helmet model plus
    # a verified rider/motorcycle association in the same frame.
    if dedicated_helmet_model and no_helmet and motorcycles and persons:
        for motorcycle in motorcycles:
            riders = [person for person in persons if _person_near_motorcycle(person, motorcycle)]
            for helmet_box in no_helmet:
                matching_rider = next((
                    rider for rider in riders
                    if _overlaps(helmet_box, rider) or _center_inside_expanded(helmet_box, rider, 0.60, 0.45)
                ), None)
                if matching_rider:
                    add_live_violation(
                        "NO_HELMET",
                        min(helmet_box["confidence"], motorcycle["confidence"]),
                        "Dedicated model confirmed an uncovered rider on a motorcycle",
                        [motorcycle, matching_rider, helmet_box],
                    )
                    break
            if any(v["violation_type"] == "NO_HELMET" for v in live_violations):
                break

    for motorcycle in motorcycles:
        riders = [p for p in persons if _person_near_motorcycle(p, motorcycle)]
        if len(riders) >= 3:
            add_live_violation(
                "TRIPLE_RIDING",
                max([motorcycle["confidence"]] + [p["confidence"] for p in riders]),
                f"{len(riders)} persons detected on one motorcycle",
                [motorcycle] + riders,
            )

    # These shared rules also run for live camera frames.  The seat-belt and
    # wrong-side checks only emit results when their required model/calibration
    # data is supplied; they never infer a fine from an unrelated person box.
    from violation_detector import check_no_seatbelt, check_no_seatbelt_heuristic, check_overloading
    for rule_result in check_overloading(detections):
        add_live_violation(rule_result.violation_type, rule_result.confidence,
                           rule_result.description, rule_result.bounding_boxes)
    for rule_result in check_no_seatbelt(compliance_detections or []):
        add_live_violation(rule_result.violation_type, rule_result.confidence,
                           rule_result.description, rule_result.bounding_boxes)
    for rule_result in check_no_seatbelt_heuristic(img, detections):
        add_live_violation(rule_result.violation_type, rule_result.confidence,
                           rule_result.description, rule_result.bounding_boxes)
    for tracked_vehicle in tracked_vehicles:
        if tracked_vehicle.get("moving_wrong_side"):
            add_live_violation(
                "WRONG_SIDE", tracked_vehicle["confidence"],
                f"Vehicle track {tracked_vehicle['track_id']} moved opposite to configured traffic flow for {tracked_vehicle['wrong_side_streak']} frames",
                [tracked_vehicle],
            )

    for phone in phones:
        matching_riders = [p for p in persons if _phone_near_rider(phone, p)]
        if matching_riders and (motorcycles or vehicles):
            add_live_violation(
                "MOBILE_WHILE_DRIVING",
                phone["confidence"],
                "Mobile phone detected near rider/driver while vehicle is present",
                [phone] + matching_riders[:1],
            )
            break

    signal_violations = check_signal_jumping(img, detections)
    for rule_result in signal_violations:
        add_live_violation(rule_result.violation_type, rule_result.confidence,
                           rule_result.description, rule_result.bounding_boxes)
    auto_red = bool(signal_violations)

    speeding = next((v for v in tracked_vehicles if v.get("speed_kmh", 0) > 60.0), None)
    if speeding:
        add_live_violation(
            "OVERSPEED",
            speeding["confidence"],
            f"Vehicle estimated at {speeding.get('speed_kmh', 0):.1f} km/h",
            [speeding],
        )

    if live_violations:
        primary = max(live_violations, key=lambda item: item["confidence"])
        violation = True
        violation_type = primary["violation_type"]
        best_confidence = primary["confidence"]
    else:
        violation = False
        violation_type = ""
        if best_confidence < LIVE_CONFIDENCE_THRESHOLD:
            best_confidence = 0.0

    plate_text = ""
    plate_source = "none"
    # Plate recognition is expensive.  The WebSocket loop enables this only
    # after a violation has been confirmed across fresh frames.
    if run_ocr and violation:
        import cv2
        from plate_detector import detect_license_plates
        from ocr import read_plate as _read_plate
        from utils import crop_region as _crop

        ocr_base = original_img if original_img is not None else img
        h, w = ocr_base.shape[:2]
        source_images = [ocr_base]
        if original_img is not None:
            source_images.append(img)

        for src_img in source_images:
            plate_boxes = detect_license_plates(src_img)
            if plate_boxes:
                best_conf = 0.0
                for pb in plate_boxes:
                    crop = _crop(src_img, pb["x1"], pb["y1"], pb["x2"], pb["y2"], pad=14)
                    if crop.size == 0:
                        continue
                    crop = cv2.resize(crop, None, fx=5.0, fy=5.0, interpolation=cv2.INTER_CUBIC)
                    ocr_result = _read_plate(crop)
                    if ocr_result["plate"] and ocr_result["confidence"] > best_conf:
                        plate_text = ocr_result["plate"]
                        best_conf = ocr_result["confidence"]
                        plate_source = "dedicated_plate_detector"
                if plate_text:
                    break

        if not plate_text:
            candidate_regions = []
            candidate_regions.extend(_live_plate_candidate_regions(ocr_base, persons))
            for vehicle in vehicles + motorcycles:
                candidate_regions.append((
                    max(0, int(vehicle["x1"] - (vehicle["x2"] - vehicle["x1"]) * 0.25)),
                    max(0, int(vehicle["y1"] + (vehicle["y2"] - vehicle["y1"]) * 0.35)),
                    min(w, int(vehicle["x2"] + (vehicle["x2"] - vehicle["x1"]) * 0.25)),
                    min(h, int(vehicle["y2"] + (vehicle["y2"] - vehicle["y1"]) * 0.20)),
                ))
            screen_crop = _find_phone_screen_plate_region(ocr_base)
            regions = [
                ocr_base,
                ocr_base[int(h*0.42):int(h*0.95), int(w*0.04):int(w*0.96)],
                ocr_base[int(h*0.50):int(h*0.90), int(w*0.08):int(w*0.92)],
                ocr_base[int(h*0.55):int(h*0.86), int(w*0.12):int(w*0.88)],
            ]
            if screen_crop is not None and screen_crop.size > 0:
                regions.insert(0, screen_crop)
            for x1, y1, x2, y2 in candidate_regions:
                crop = ocr_base[y1:y2, x1:x2]
                if crop.size > 0:
                    regions.insert(0, crop)

            for region in regions:
                if region is None or region.size == 0:
                    continue
                rh, rw = region.shape[:2]
                if rw < 900:
                    region = cv2.resize(region, (900, max(1, int(900 * rh / max(1, rw)))), interpolation=cv2.INTER_CUBIC)
                result = _read_plate(region)
                if result["plate"]:
                    plate_text = result["plate"]
                    plate_source = "live_ocr_retry"
                    break

        if not plate_text:
            plate_info = extract_plate_from_image(
                ocr_base,
                detections=vehicles + detections,
                candidate_regions=_live_plate_candidate_regions(ocr_base, persons),
            )
            plate_text = plate_info.get("plate", "")
            plate_source = plate_info.get("source", "none")

    logger.info("[LIVE] motorcycles=%d persons=%d phones=%d no_helmet=%d violations=%s conf=%.2f plate=%r",
                len(motorcycles), len(persons), len(phones), len(no_helmet),
                [v["violation_type"] for v in live_violations], best_confidence, plate_text)

    response = {
        "violation": violation,
        "violation_type": violation_type,
        "violations": live_violations,
        "confidence": round(float(best_confidence), 4),
        "vehicle_number": plate_text,
        "detections": detections,
        "helmet_detections": helmet_detections,
        "traffic_lights": traffic_lights,
        "red_light_detected": auto_red,
        "tracked_vehicles": tracked_vehicles,
        "diagnostics": {
            "build": AI_BUILD,
            "detected_classes": [d["class_name"] for d in detections],
            "vehicle_count": len(vehicles),
            "person_count": len(persons),
            "motorcycle_count": len(motorcycles),
            "phone_count": len(phones),
            "traffic_light_count": len(traffic_lights),
            "fallback_detection_used": fallback_detection_used,
            "ocr_attempted": bool(run_ocr and (vehicles or persons or violation)),
            "ocr_source": plate_source,
            "dedicated_helmet_model": dedicated_helmet_model,
            "helmet_input": helmet_input,
            "wrong_side_calibrated": expected_y_direction in {-1, 1},
            "seatbelt_model_input": bool(compliance_detections),
        },
    }
    return response


def _build_full_result(
    img: np.ndarray,
    check_missing: bool = True,
    speed_limit_kmh: float = 60.0,
) -> dict:
    """
    Run the complete pipeline on a single frame and return a unified dict.
    """
    quality   = is_good_quality(img)
    analysis  = analyse_frame(img, speed_limit_kmh=speed_limit_kmh)
    plate_info = extract_plate_from_image(img)

    # Missing vehicle check
    missing_info = {"is_missing": False}
    if check_missing and plate_info["plate"]:
        missing_info = is_missing_vehicle(plate_info["plate"])

    # Serialise violations
    violations_out = []
    for v in analysis["violations"]:
        violations_out.append({
            "violationType": v.violation_type,
            "fineAmount":    v.fine_amount,
            "description":   v.description,
            "confidence":    v.confidence,
        })

    return {
        "plate": {
            "text":       plate_info["plate"],
            "confidence": plate_info["confidence"],
            "rawText":    plate_info["raw_text"],
            "source":     plate_info["source"],
        },
        "violations":    violations_out,
        "detections":    analysis["detections"],
        "personCount":   analysis["person_count"],
        "vehicleCount":  analysis["vehicle_count"],
        "quality":       quality,
        "missingVehicle": missing_info,
        "annotated_image": encode_image_base64(
            draw_violations(img, analysis["detections"], analysis["violations"])
        ),
    }


# ── Routes ────────────────────────────────────────────────────────────

@app.get("/health")
def health():
    if not _models_ready:
        raise HTTPException(
            status_code=503,
            detail={
                "status": "loading" if _model_load_error is None else "error",
                "service": "smart-traffic-ai",
                "message": _model_load_error or "Loading AI models",
            },
        )
    return {"status": "ready", "service": "smart-traffic-ai", "version": "2.0.0", "build": AI_BUILD}


@app.get("/ready")
def ready():
    """Readiness probe: returns 200 only after YOLO and EasyOCR are loaded."""
    if not _models_ready:
        raise HTTPException(status_code=503, detail="AI models are still loading")
    return {"status": "ready"}


@app.get("/fine-table")
def fine_table():
    """Return the current violation-to-fine mapping."""
    return {"fineTable": FINE_TABLE}


@app.websocket("/ws/live-detect")
async def live_detect(websocket: WebSocket):
    """
    Continuous webcam detector.

    Client sends JSON frames:
      { "imageBase64": "..." }

    Server responds:
      { violation, violation_type, confidence, vehicle_number }
    """
    # Do not establish a live stream until YOLO and EasyOCR are fully loaded.
    if not _models_ready:
        await websocket.close(code=1013, reason="AI models are still loading")
        return

    await websocket.accept()
    # Cooldown is scoped to a violation type.  A rider can legitimately commit
    # NO_HELMET and SIGNAL_JUMPING in the same frame, so one must not suppress
    # the other.
    last_trigger_by_type: dict[str, float] = {}
    previous_detections: list[dict] = []
    violation_streak_by_type: dict[str, int] = {}
    plate_votes: dict[str, int] = {}
    ocr_next_frame = False
    from config import PIXELS_PER_METER
    from tracking import VehicleTracker
    tracker = VehicleTracker(PIXELS_PER_METER)

    try:
        while True:
            payload = await websocket.receive_json()
            image_base64 = payload.get("imageBase64", "")
            frame_id = payload.get("frameId")
            expected_y_direction = payload.get("expectedYDirection", 0)
            compliance_detections = payload.get("complianceDetections", [])
            try:
                original_img = decode_base64_image(image_base64)
                # Enhance frame quality for screen/photo detection
                from utils import enhance_for_detection
                img = enhance_for_detection(original_img)
            except ValueError:
                await websocket.send_json({
                    "violation": False,
                    "violation_type": "",
                    "confidence": 0.0,
                    "vehicle_number": "",
                    "error": "Invalid imageBase64",
                })
                continue

            result = _analyse_live_frame(
                img,
                tracker,
                original_img,
                # Keep initial recognition fast: OCR starts on the frame after
                # a violation has been confirmed, not on every candidate frame.
                run_ocr=ocr_next_frame,
                previous_detections=previous_detections,
                expected_y_direction=int(expected_y_direction) if expected_y_direction in {-1, 1} else 0,
                compliance_detections=compliance_detections if isinstance(compliance_detections, list) else [],
            )
            previous_detections = result["detections"]
            result["frame_id"] = frame_id

            plate = result["vehicle_number"]
            if plate:
                plate_votes[plate] = plate_votes.get(plate, 0) + 1
                result["vehicle_number"] = max(plate_votes, key=plate_votes.get)

            # A one-frame model mistake must never create a ticket. Confirm
            # each type independently over three consecutive fresh frames;
            # at the 250 ms frame cadence this normally completes in < 1 s.
            candidate_violations = result.get("violations", [])
            candidate_types = {item["violation_type"] for item in candidate_violations}
            for violation_type in set(violation_streak_by_type) | candidate_types:
                violation_streak_by_type[violation_type] = (
                    violation_streak_by_type.get(violation_type, 0) + 1
                    if violation_type in candidate_types else 0
                )
            confirmed_violations = [
                item for item in candidate_violations
                if violation_streak_by_type[item["violation_type"]] >= LIVE_CONFIRMATION_FRAMES
            ]
            result["candidate_violations"] = candidate_violations
            result["violations"] = confirmed_violations
            result["diagnostics"]["confirmation_streaks"] = {
                violation_type: violation_streak_by_type[violation_type]
                for violation_type in candidate_types
            }
            result["diagnostics"]["confirmation_streak"] = max(
                result["diagnostics"]["confirmation_streaks"].values(), default=0
            )
            if confirmed_violations:
                primary = max(confirmed_violations, key=lambda item: item["confidence"])
                result["violation"] = True
                result["violation_type"] = primary["violation_type"]
                result["confidence"] = primary["confidence"]
            else:
                result["violation"] = False
                result["violation_type"] = ""

            # OCR runs only after the three-frame confirmation gate.  This
            # avoids expensive OCR and plate-model work on false positives.
            ocr_next_frame = bool(confirmed_violations and not result["vehicle_number"])

            now = time.time()
            if result["violation"]:
                fresh_violations = []
                cooled_down_types = []
                for item in result.get("violations", []):
                    violation_type = item["violation_type"]
                    if now - last_trigger_by_type.get(violation_type, 0.0) < LIVE_COOLDOWN_SECONDS:
                        cooled_down_types.append(violation_type)
                        continue
                    last_trigger_by_type[violation_type] = now
                    fresh_violations.append(item)

                result["violations"] = fresh_violations
                result["cooldown"] = bool(cooled_down_types)
                result["cooldown_violation_types"] = cooled_down_types
                if fresh_violations:
                    primary = max(fresh_violations, key=lambda item: item["confidence"])
                    result["violation"] = True
                    result["violation_type"] = primary["violation_type"]
                    result["confidence"] = primary["confidence"]
                else:
                    result["violation"] = False
                    result["violation_type"] = ""

            await websocket.send_json(result)
    except WebSocketDisconnect:
        logger.info("[LIVE] WebSocket client disconnected")


@app.post("/analyze")
def analyze(req: AnalyzeRequest):
    """
    Full pipeline from a base64 image.
    Body: { imageBase64, checkMissing?, speedLimitKmh? }
    """
    try:
        img = decode_base64_image(req.imageBase64)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))

    return _build_full_result(
        img,
        check_missing=req.checkMissing,
        speed_limit_kmh=req.speedLimitKmh,
    )


@app.post("/detect")
async def detect_upload(file: UploadFile = File(...)):
    """Upload an image file, return only YOLO detections."""
    content = await file.read()
    img = cv2.imdecode(np.frombuffer(content, np.uint8), cv2.IMREAD_COLOR)
    if img is None:
        raise HTTPException(status_code=400, detail="Invalid image file")

    from yolo import detect_objects
    return {"detections": detect_objects(img)}


@app.post("/ocr")
async def ocr_upload(file: UploadFile = File(...)):
    """Upload an image file, return OCR plate text."""
    content = await file.read()
    img = cv2.imdecode(np.frombuffer(content, np.uint8), cv2.IMREAD_COLOR)
    if img is None:
        raise HTTPException(status_code=400, detail="Invalid image file")

    result = read_plate(img)
    return {
        "plate":      result["plate"],
        "confidence": result["confidence"],
        "rawText":    result["raw"],
        "blurScore":  is_good_quality(img)["blur_score"],
    }


@app.post("/scan")
async def scan_upload(
    file: UploadFile = File(...),
    checkMissing: Annotated[bool, Form()] = True,
    speedLimit:   Annotated[float, Form()] = 60.0,
):
    """
    Full pipeline from uploaded image file.
    Form fields: checkMissing (bool), speedLimit (float)
    """
    content = await file.read()
    img = cv2.imdecode(np.frombuffer(content, np.uint8), cv2.IMREAD_COLOR)
    if img is None:
        raise HTTPException(status_code=400, detail="Invalid image file")

    return _build_full_result(
        img,
        check_missing=checkMissing,
        speed_limit_kmh=speedLimit,
    )


@app.post("/scan-video")
async def scan_video(
    file:         UploadFile = File(...),
    speedLimit:   Annotated[float, Form()] = 60.0,
    annotate:     Annotated[bool, Form()]  = False,
):
    """
    Upload a video file.  Returns aggregated results:
    - all unique plates detected
    - all violations found (with frame timestamp)
    - per-frame summary
    """
    content = await file.read()

    # Write to a temp file (OpenCV needs a file path)
    suffix = os.path.splitext(file.filename or ".mp4")[1] or ".mp4"
    with tempfile.NamedTemporaryFile(delete=False, suffix=suffix) as tmp:
        tmp.write(content)
        tmp_path = tmp.name

    try:
        frame_results = process_video_file(
            tmp_path,
            speed_limit_kmh=speedLimit,
            annotate=annotate,
        )
    finally:
        os.unlink(tmp_path)

    # Aggregate
    plates_seen: dict[str, float] = {}   # plate → best confidence
    all_violations = []

    for fr in frame_results:
        if fr.plate:
            if fr.plate not in plates_seen or fr.plate_confidence > plates_seen[fr.plate]:
                plates_seen[fr.plate] = fr.plate_confidence
        for v in fr.violations:
            all_violations.append({
                "frameIndex":    fr.frame_index,
                "timestampSec":  fr.timestamp_sec,
                "violationType": v.violation_type,
                "fineAmount":    v.fine_amount,
                "description":   v.description,
                "confidence":    v.confidence,
            })

    # Missing-vehicle check on best plates
    missing_alerts = []
    for plate in plates_seen:
        info = is_missing_vehicle(plate)
        if info["is_missing"]:
            missing_alerts.append({**info, "plate": plate})

    frames_out = [
        {
            "frameIndex":    fr.frame_index,
            "timestampSec":  fr.timestamp_sec,
            "plate":         fr.plate,
            "plateConf":     fr.plate_confidence,
            "violationCount": len(fr.violations),
            "vehicleCount":  fr.vehicle_count,
            "quality":       fr.quality,
            "frameb64":      fr.frame_b64,
        }
        for fr in frame_results
    ]

    return {
        "framesProcessed": len(frame_results),
        "platesDetected":  [{"plate": p, "confidence": c} for p, c in plates_seen.items()],
        "violations":      all_violations,
        "missingAlerts":   missing_alerts,
        "frames":          frames_out,
    }


@app.post("/camera-start")
async def camera_start(req: CameraStartRequest):
    """Start background real-time camera processing."""
    global _camera_task, _camera_results, _camera_running

    if _camera_running:
        return {"status": "already_running", "message": "Camera is already processing"}

    _camera_results = []
    _camera_running = True

    async def _run():
        global _camera_running, _camera_results
        try:
            loop = asyncio.get_event_loop()
            results = await loop.run_in_executor(
                None,
                lambda: process_camera_stream(
                    camera_source=req.cameraSource,
                    max_frames=req.maxFrames,
                    speed_limit_kmh=req.speedLimitKmh,
                    annotate=True,
                )
            )
            _camera_results = results
        except Exception as exc:
            logger.error("[CAM] Background task error: %s", exc)
        finally:
            _camera_running = False

    _camera_task = asyncio.create_task(_run())
    return {"status": "started", "message": f"Camera {req.cameraSource} processing started"}


@app.get("/camera-stop")
async def camera_stop():
    """Stop the running camera task."""
    global _camera_running, _camera_task
    _camera_running = False
    if _camera_task:
        _camera_task.cancel()
    return {"status": "stopped"}


@app.get("/camera-results")
def camera_results():
    """Return results captured by the camera so far."""
    return {
        "running":         _camera_running,
        "framesProcessed": len(_camera_results),
        "results": [
            {
                "frameIndex":     fr.frame_index,
                "timestampSec":   fr.timestamp_sec,
                "plate":          fr.plate,
                "plateConf":      fr.plate_confidence,
                "violationCount": len(fr.violations),
                "vehicleCount":   fr.vehicle_count,
                "violations": [
                    {
                        "type":        v.violation_type,
                        "fine":        v.fine_amount,
                        "description": v.description,
                    }
                    for v in fr.violations
                ],
                "frameB64": fr.frame_b64,
            }
            for fr in _camera_results
        ],
    }
