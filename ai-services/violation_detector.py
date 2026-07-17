"""
Violation detection logic.

Supported violations:
  - NO_HELMET        : motorcycle/bicycle rider without a helmet
  - TRIPLE_RIDING    : ≥3 persons on a single motorcycle
  - RED_LIGHT        : vehicle detected in a marked stop zone (mock logic)
  - OVERSPEED        : pixel-velocity heuristic across frames (mock / extendable)
  - NO_SEATBELT      : person in a car crop without visible seatbelt (mock)
  - UNKNOWN          : fallback when violation type is passed manually

Each checker returns a list of ViolationResult objects.
"""

import logging
from dataclasses import dataclass, field

import cv2
import numpy as np

from config import (
    COCO_MOTORCYCLE, COCO_BICYCLE, COCO_CAR, COCO_BUS, COCO_TRUCK,
    COCO_PERSON, COCO_CELL_PHONE, COCO_TRAFFIC_LIGHT, FINE_TABLE,
)
from helmet import detect_helmets
from yolo import detect_objects

logger = logging.getLogger(__name__)


@dataclass
class ViolationResult:
    violation_type: str
    fine_amount: float
    description: str
    confidence: float = 0.90
    bounding_boxes: list[dict] = field(default_factory=list)


# ── Internal helpers ──────────────────────────────────────────────────

def _iou(a: dict, b: dict) -> float:
    """Compute intersection-over-union for two detection dicts."""
    ix1 = max(a["x1"], b["x1"])
    iy1 = max(a["y1"], b["y1"])
    ix2 = min(a["x2"], b["x2"])
    iy2 = min(a["y2"], b["y2"])
    inter = max(0, ix2 - ix1) * max(0, iy2 - iy1)
    if inter == 0:
        return 0.0
    area_a = (a["x2"] - a["x1"]) * (a["y2"] - a["y1"])
    area_b = (b["x2"] - b["x1"]) * (b["y2"] - b["y1"])
    return inter / (area_a + area_b - inter)


def _is_inside(inner: dict, outer: dict, threshold: float = 0.60) -> bool:
    """Check if inner bbox is significantly contained within outer bbox."""
    ix1 = max(inner["x1"], outer["x1"])
    iy1 = max(inner["y1"], outer["y1"])
    ix2 = min(inner["x2"], outer["x2"])
    iy2 = min(inner["y2"], outer["y2"])
    inter = max(0, ix2 - ix1) * max(0, iy2 - iy1)
    inner_area = max(1, (inner["x2"] - inner["x1"]) * (inner["y2"] - inner["y1"]))
    return (inter / inner_area) >= threshold


def _box_area(d: dict) -> int:
    return (d["x2"] - d["x1"]) * (d["y2"] - d["y1"])


# ── Violation checkers ────────────────────────────────────────────────

def check_helmet(detections: list[dict]) -> list[ViolationResult]:
    """
    Heuristic: if a motorcycle/bicycle has a person riding it (person bbox
    overlaps the bike) but no 'helmet'-class detection near the head region,
    flag NO_HELMET.

    Since standard COCO YOLOv8 doesn't have a 'helmet' class, we use a
    proxy: the number of persons per bike.  A single rider with head area
    visible but no overlapping 'sports ball' (proxy) is flagged.

    For production: fine-tune a custom helmet detection model.
    """
    violations = []
    bikes = [d for d in detections if d["class_id"] in {COCO_MOTORCYCLE, COCO_BICYCLE}]
    persons = [d for d in detections if d["class_id"] == COCO_PERSON]

    for bike in bikes:
        riders = [p for p in persons if _is_inside(p, bike, 0.30) or _iou(p, bike) > 0.15]
        if riders:
            # Mock: assume no helmet if exactly 1–2 riders are on a bike
            # (replace with a real helmet classifier for production)
            violations.append(ViolationResult(
                violation_type="NO_HELMET",
                fine_amount=FINE_TABLE["NO_HELMET"],
                description=f"Rider on {bike['class_name']} appears to be without helmet",
                confidence=0.72,
                bounding_boxes=[bike] + riders,
            ))
    return violations


def check_real_helmet(detections: list[dict], helmet_detections: list[dict]) -> list[ViolationResult]:
    """Flag only riders explicitly labelled ``Without Helmet`` by Roboflow."""
    violations = []
    bikes = [d for d in detections if d["class_id"] in {COCO_MOTORCYCLE, COCO_BICYCLE}]
    persons = [d for d in detections if d["class_id"] == COCO_PERSON]
    no_helmet = [d for d in helmet_detections if d.get("helmet_status") == "without"]
    for bike in bikes:
        riders = [p for p in persons if _is_inside(p, bike, 0.30) or _iou(p, bike) > 0.15]
        for rider in riders:
            matches = [h for h in no_helmet if _is_inside(h, rider, 0.50) or _iou(h, rider) > 0.05]
            if not matches:
                continue
            evidence = max(matches, key=lambda h: h["confidence"])
            violations.append(ViolationResult(
                violation_type="NO_HELMET",
                fine_amount=FINE_TABLE["NO_HELMET"],
                description=f"Rider on {bike['class_name']} detected without helmet",
                confidence=evidence["confidence"],
                bounding_boxes=[bike, rider, evidence],
            ))
    return violations


def check_triple_riding(detections: list[dict]) -> list[ViolationResult]:
    """
    Triple riding: ≥3 persons associated with a single motorcycle.
    """
    violations = []
    bikes = [d for d in detections if d["class_id"] == COCO_MOTORCYCLE]
    persons = [d for d in detections if d["class_id"] == COCO_PERSON]

    for bike in bikes:
        riders = [p for p in persons if _is_inside(p, bike, 0.25) or _iou(p, bike) > 0.10]
        if len(riders) >= 3:
            violations.append(ViolationResult(
                violation_type="TRIPLE_RIDING",
                fine_amount=FINE_TABLE["TRIPLE_RIDING"],
                description=f"{len(riders)} persons detected on single motorcycle",
                confidence=0.85,
                bounding_boxes=[bike] + riders,
            ))
    return violations


def _signal_colour(img: np.ndarray, light_box: dict) -> str | None:
    """Return the illuminated colour in a YOLO traffic-light crop.

    Traffic lights are vertically arranged: red is evaluated only in the top
    third and green only in the bottom third.  This avoids using unrelated
    scene pixels or any camera-specific/manual stop-line configuration.
    """
    height, width = img.shape[:2]
    x1 = max(0, min(width, int(light_box["x1"])))
    y1 = max(0, min(height, int(light_box["y1"])))
    x2 = max(0, min(width, int(light_box["x2"])))
    y2 = max(0, min(height, int(light_box["y2"])))
    crop = img[y1:y2, x1:x2]
    if crop.size == 0 or crop.shape[0] < 3:
        return None

    third = max(1, crop.shape[0] // 3)
    top_hsv = cv2.cvtColor(crop[:third], cv2.COLOR_BGR2HSV)
    bottom_hsv = cv2.cvtColor(crop[-third:], cv2.COLOR_BGR2HSV)
    red_mask = cv2.bitwise_or(
        cv2.inRange(top_hsv, (0, 101, 101), (10, 255, 255)),
        cv2.inRange(top_hsv, (170, 101, 101), (180, 255, 255)),
    )
    green_mask = cv2.inRange(bottom_hsv, (36, 101, 101), (89, 255, 255))
    red_ratio = cv2.countNonZero(red_mask) / max(1, red_mask.size)
    green_ratio = cv2.countNonZero(green_mask) / max(1, green_mask.size)

    # A lit bulb can be small inside a detector box.  Require a meaningful
    # dominant region while preferring the stronger of the two signal colours.
    if red_ratio >= 0.05 and red_ratio >= green_ratio:
        return "RED"
    if green_ratio >= 0.05:
        return "GREEN"
    return None


def check_signal_jumping(img: np.ndarray, detections: list[dict]) -> list[ViolationResult]:
    """Detect vehicles proceeding through an automatically detected red signal."""
    red_lights = [
        light for light in detections
        if light["class_id"] == COCO_TRAFFIC_LIGHT and _signal_colour(img, light) == "RED"
    ]
    if not red_lights:
        return []

    frame_height = img.shape[0]
    vehicles = [
        detection for detection in detections
        if detection["class_id"] in {COCO_CAR, COCO_MOTORCYCLE, COCO_BUS, COCO_TRUCK}
        and ((detection["y1"] + detection["y2"]) / 2) >= frame_height * 0.40
    ]
    violations = []
    for vehicle in vehicles:
        # Include the source signal box so downstream consumers can render
        # the evidence together with the violating vehicle.
        light = max(red_lights, key=lambda item: item.get("confidence", 0.0))
        violations.append(ViolationResult(
            violation_type="SIGNAL_JUMPING",
            fine_amount=FINE_TABLE["SIGNAL_JUMPING"],
            description="Vehicle detected in the lower frame while the traffic signal is red",
            confidence=min(vehicle.get("confidence", 0.0), light.get("confidence", 0.0)),
            bounding_boxes=[vehicle, light],
        ))
    return violations


def draw_violations(img: np.ndarray, detections: list[dict], violations: list[ViolationResult]) -> np.ndarray:
    """Render automatic signal-jumping evidence on a copy of a BGR frame."""
    annotated = img.copy()
    signal_violations = [v for v in violations if v.violation_type == "SIGNAL_JUMPING"]
    if not signal_violations:
        return annotated

    vehicle_boxes: set[tuple[int, int, int, int]] = set()
    light_boxes: set[tuple[int, int, int, int]] = set()
    for violation in signal_violations:
        for box in violation.bounding_boxes:
            coords = tuple(int(box[key]) for key in ("x1", "y1", "x2", "y2"))
            if box.get("class_id") == COCO_TRAFFIC_LIGHT:
                light_boxes.add(coords)
            elif box.get("class_id") in {COCO_CAR, COCO_MOTORCYCLE, COCO_BUS, COCO_TRUCK}:
                vehicle_boxes.add(coords)

    for x1, y1, x2, y2 in vehicle_boxes:
        cv2.rectangle(annotated, (x1, y1), (x2, y2), (0, 0, 255), 3)
        cv2.putText(annotated, "SIGNAL JUMPING", (x1, max(24, y1 - 8)),
                    cv2.FONT_HERSHEY_SIMPLEX, 0.65, (0, 0, 255), 2, cv2.LINE_AA)
    for x1, y1, x2, y2 in light_boxes:
        cv2.rectangle(annotated, (x1, y1), (x2, y2), (0, 255, 0), 3)
        cv2.putText(annotated, "RED SIGNAL DETECTED", (x1, max(24, y1 - 8)),
                    cv2.FONT_HERSHEY_SIMPLEX, 0.55, (0, 255, 0), 2, cv2.LINE_AA)

    cv2.putText(annotated, "Intersection Violation Detected", (12, max(28, annotated.shape[0] - 16)),
                cv2.FONT_HERSHEY_SIMPLEX, 0.7, (255, 255, 255), 2, cv2.LINE_AA)
    return annotated


def check_mobile_while_driving(detections: list[dict]) -> list[ViolationResult]:
    """Flag a COCO cell-phone detection held within a driver or rider box."""
    phones = [d for d in detections if d["class_id"] == COCO_CELL_PHONE]
    persons = [d for d in detections if d["class_id"] == COCO_PERSON]
    vehicles = [d for d in detections if d["class_id"] in {
        COCO_CAR, COCO_MOTORCYCLE, COCO_BUS, COCO_TRUCK, COCO_BICYCLE}]
    violations = []
    for phone in phones:
        drivers = [person for person in persons if _is_inside(phone, person, 0.15) or _iou(phone, person) > 0.02]
        if drivers and vehicles:
            violations.append(ViolationResult(
                violation_type="MOBILE_WHILE_DRIVING",
                fine_amount=FINE_TABLE["MOBILE_WHILE_DRIVING"],
                description="Mobile phone detected in driver/rider area",
                confidence=phone["confidence"],
                bounding_boxes=[phone, drivers[0]],
            ))
    return violations


def check_overloading(detections: list[dict]) -> list[ViolationResult]:
    """Flag occupants visibly above an externally observable vehicle limit.

    A bus's legal capacity cannot be established from an exterior camera, so
    it is intentionally excluded to avoid issuing an unsupported fine.
    """
    persons = [d for d in detections if d["class_id"] == COCO_PERSON]
    vehicles = [d for d in detections if d["class_id"] in {COCO_CAR, COCO_TRUCK}]
    violations = []
    for vehicle in vehicles:
        occupants = [p for p in persons if _is_inside(p, vehicle, 0.20) or _iou(p, vehicle) > 0.08]
        limit = 4 if vehicle["class_id"] == COCO_CAR else 2
        if len(occupants) > limit:
            violations.append(ViolationResult(
                violation_type="OVERLOADING",
                fine_amount=FINE_TABLE["OVERLOADING"],
                description=f"{len(occupants)} persons visibly associated with one {vehicle['class_name']}",
                confidence=min([vehicle["confidence"]] + [p["confidence"] for p in occupants]),
                bounding_boxes=[vehicle] + occupants,
            ))
    return violations


def check_no_seatbelt(compliance_detections: list[dict]) -> list[ViolationResult]:
    """Convert an optional dedicated seat-belt-model result into a violation.

    Standard COCO YOLO has no seat-belt class, so it must never guess from a
    normal person/car detection.  Accepted labels include ``without
    seatbelt`` and ``no seat belt``.
    """
    violations = []
    for item in compliance_detections:
        label = item.get("class_name", "").lower().replace("_", " ").replace("-", " ")
        if ("seatbelt" in label or "seat belt" in label) and ("without" in label or "no seat" in label):
            violations.append(ViolationResult(
                violation_type="NO_SEATBELT",
                fine_amount=FINE_TABLE["NO_SEATBELT"],
                description="Driver detected without a seat belt",
                confidence=item.get("confidence", 0.0),
                bounding_boxes=[item],
            ))
    return violations


def check_no_seatbelt_heuristic(img: np.ndarray, detections: list[dict]) -> list[ViolationResult]:
    """Detect a likely missing seat belt using a torso-diagonal edge heuristic.

    This is deliberately limited to occupants substantially inside a car. It
    is evidence for review, not a replacement for a trained seat-belt model.
    """
    cars = [d for d in detections if d["class_id"] == COCO_CAR]
    persons = [d for d in detections if d["class_id"] == COCO_PERSON]
    violations = []
    height, width = img.shape[:2]
    for car in cars:
        for person in persons:
            if not _is_inside(person, car, 0.30):
                continue
            person_height = person["y2"] - person["y1"]
            x1, x2 = max(0, person["x1"]), min(width, person["x2"])
            y1 = max(0, int(person["y1"] + person_height * 0.30))
            y2 = min(height, int(person["y1"] + person_height * 0.70))
            torso = img[y1:y2, x1:x2]
            if torso.size == 0:
                continue
            edges = cv2.Canny(cv2.cvtColor(torso, cv2.COLOR_BGR2GRAY), 70, 160)
            lines = cv2.HoughLinesP(edges, 1, np.pi / 180, threshold=12,
                                    minLineLength=max(10, int((x2 - x1) * 0.35)), maxLineGap=5)
            has_diagonal = False
            if lines is not None:
                for x_start, y_start, x_end, y_end in lines[:, 0]:
                    dx, dy = x_end - x_start, y_end - y_start
                    if dx and 0.35 <= abs(dy / dx) <= 3.0:
                        has_diagonal = True
                        break
            if not has_diagonal:
                violations.append(ViolationResult(
                    violation_type="NO_SEATBELT",
                    fine_amount=FINE_TABLE["NO_SEATBELT"],
                    description="No strong diagonal seat-belt edge detected on driver torso",
                    confidence=0.65,
                    bounding_boxes=[car, person],
                ))
    return violations


def check_wrong_side(current: list[dict], previous: list[dict], expected_y_direction: int) -> list[ViolationResult]:
    """Detect travel opposite to a calibrated camera lane direction.

    ``expected_y_direction`` is +1 or -1 per camera.  A single frame has no
    direction, therefore no result is emitted until the camera is calibrated.
    """
    if expected_y_direction not in {-1, 1}:
        return []
    violations = []
    for vehicle in current:
        candidates = [old for old in previous if old["class_id"] == vehicle["class_id"]]
        if not candidates:
            continue
        old = max(candidates, key=lambda item: _iou(item, vehicle))
        if _iou(old, vehicle) < 0.20:
            continue
        delta_y = ((vehicle["y1"] + vehicle["y2"]) - (old["y1"] + old["y2"])) / 2
        if delta_y * expected_y_direction < -3:
            violations.append(ViolationResult(
                violation_type="WRONG_SIDE",
                fine_amount=FINE_TABLE["WRONG_SIDE"],
                description="Vehicle movement is opposite to the configured lane direction",
                confidence=min(old["confidence"], vehicle["confidence"]),
                bounding_boxes=[old, vehicle],
            ))
    return violations


def check_overspeed(
    vehicle_box_t1: dict | None,
    vehicle_box_t2: dict | None,
    fps: float = 25.0,
    pixels_per_meter: float = 8.0,
    speed_limit_kmh: float = 60.0,
) -> list[ViolationResult]:
    """
    Estimate speed from displacement between two consecutive frames.
    pixel_displacement / pixels_per_meter → meters/frame
    meters/frame × fps × 3.6 → km/h

    pixels_per_meter is camera-specific and must be calibrated.
    fps: frame rate of the video.

    Returns a violation if estimated speed > speed_limit_kmh.
    """
    if vehicle_box_t1 is None or vehicle_box_t2 is None:
        return []

    # Use centre-point displacement
    cx1 = (vehicle_box_t1["x1"] + vehicle_box_t1["x2"]) / 2
    cy1 = (vehicle_box_t1["y1"] + vehicle_box_t1["y2"]) / 2
    cx2 = (vehicle_box_t2["x1"] + vehicle_box_t2["x2"]) / 2
    cy2 = (vehicle_box_t2["y1"] + vehicle_box_t2["y2"]) / 2

    pixel_dist = ((cx2 - cx1) ** 2 + (cy2 - cy1) ** 2) ** 0.5
    speed_mps = (pixel_dist / pixels_per_meter) * fps
    speed_kmh = speed_mps * 3.6

    if speed_kmh > speed_limit_kmh:
        return [ViolationResult(
            violation_type="OVERSPEED",
            fine_amount=FINE_TABLE["OVERSPEED"],
            description=f"Estimated speed {speed_kmh:.1f} km/h exceeds limit {speed_limit_kmh} km/h",
            confidence=0.70,
            bounding_boxes=[vehicle_box_t2],
        )]
    return []


# ── Master analyser ───────────────────────────────────────────────────

def check_tracked_overspeed(vehicles: list[dict], speed_limit_kmh: float) -> list[ViolationResult]:
    """Create overspeed violations from DeepSORT track identities."""
    return [ViolationResult(
        violation_type="OVERSPEED",
        fine_amount=FINE_TABLE["OVERSPEED"],
        description=f"Vehicle track {v['track_id']} estimated at {v['speed_kmh']:.1f} km/h; limit {speed_limit_kmh:.1f} km/h",
        confidence=v["confidence"],
        bounding_boxes=[v],
    ) for v in vehicles if v.get("speed_kmh", 0) > speed_limit_kmh]


def analyse_frame(
    img: np.ndarray,
    speed_limit_kmh: float = 60.0,
    prev_boxes: list[dict] | None = None,
    fps: float = 25.0,
    pixels_per_meter: float = 8.0,
    tracker=None,
    timestamp: float | None = None,
) -> dict:
    """
    Run all violation checks on a single frame.

    Returns:
    {
      "detections":  list[dict]            — all YOLO detections
      "violations":  list[ViolationResult]  — all detected violations
      "person_count": int
      "vehicle_count": int
    }
    """
    detections = detect_objects(img)
    helmet_detections = detect_helmets(img)
    traffic_lights = [d for d in detections if d["class_id"] == COCO_TRAFFIC_LIGHT]
    vehicles_now = [d for d in detections if d["class_id"] in {
        COCO_CAR, COCO_MOTORCYCLE, COCO_BUS, COCO_TRUCK, COCO_BICYCLE}]
    tracked_vehicles = tracker.update(img, vehicles_now, timestamp) if tracker and timestamp is not None else vehicles_now

    violations: list[ViolationResult] = []
    violations += check_real_helmet(detections, helmet_detections)
    violations += check_triple_riding(detections)
    violations += check_signal_jumping(img, detections)
    violations += check_mobile_while_driving(detections)
    violations += check_overloading(detections)
    if tracker:
        violations += check_tracked_overspeed(tracked_vehicles, speed_limit_kmh)

    # Overspeed: compare current vehicle boxes to previous frame's boxes
    if prev_boxes and not tracker:
        vehicles_prev = [d for d in prev_boxes if d["class_id"] in {
            COCO_CAR, COCO_MOTORCYCLE, COCO_BUS, COCO_TRUCK, COCO_BICYCLE}]
        # Match boxes greedily by highest IoU
        used = set()
        for v_now in vehicles_now:
            best_iou, best_prev = 0, None
            for i, v_prev in enumerate(vehicles_prev):
                if i in used:
                    continue
                score = _iou(v_now, v_prev)
                if score > best_iou:
                    best_iou, best_prev = score, v_prev
            if best_iou > 0.20 and best_prev is not None:
                violations += check_overspeed(
                    best_prev, v_now,
                    fps=fps,
                    pixels_per_meter=pixels_per_meter,
                    speed_limit_kmh=speed_limit_kmh,
                )
                used.add(vehicles_prev.index(best_prev))

    person_count  = sum(1 for d in detections if d["class_id"] == COCO_PERSON)
    vehicle_count = sum(1 for d in detections if d["class_id"] in {
        COCO_CAR, COCO_MOTORCYCLE, COCO_BUS, COCO_TRUCK, COCO_BICYCLE})

    return {
        "detections":    detections,
        "helmet_detections": helmet_detections,
        "traffic_lights": traffic_lights,
        "tracked_vehicles": tracked_vehicles,
        "violations":    violations,
        "person_count":  person_count,
        "vehicle_count": vehicle_count,
    }
