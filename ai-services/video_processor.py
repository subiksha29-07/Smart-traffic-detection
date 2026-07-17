"""
Video and real-time camera processing.

Two modes:
  1. process_video_file(path)  — analyse a recorded video file
  2. process_camera_stream()   — real-time webcam / RTSP stream

Both return a list of FrameResult objects (one per processed frame).
Frames are sampled every VIDEO_FRAME_SKIP frames to reduce load.
"""
import logging
import time
from dataclasses import dataclass, field

import cv2
import numpy as np

from config import (
    VIDEO_FRAME_SKIP, VIDEO_MAX_FRAMES, CAMERA_INDEX, PIXELS_PER_METER,
)
from tracking import VehicleTracker
from plate_extractor import extract_plate_from_image
from violation_detector import analyse_frame, draw_violations, ViolationResult
from utils import is_good_quality, encode_image_base64

logger = logging.getLogger(__name__)


@dataclass
class FrameResult:
    frame_index:    int
    timestamp_sec:  float
    plate:          str
    plate_confidence: float
    violations:     list[ViolationResult]
    person_count:   int
    vehicle_count:  int
    quality:        dict
    frame_b64:      str = ""          # base64 of the annotated frame (optional)


def _annotate_frame(img: np.ndarray, result: dict, plate: str) -> np.ndarray:
    """Draw bounding boxes and labels on a frame for debugging/display."""
    annotated = img.copy()
    color_map = {
        "car":        (0, 255, 0),
        "motorcycle": (0, 200, 255),
        "person":     (255, 128, 0),
        "bicycle":    (128, 255, 0),
        "bus":        (0, 128, 255),
        "truck":      (200, 0, 255),
    }

    for det in result.get("detections", []):
        color = color_map.get(det["class_name"], (200, 200, 200))
        cv2.rectangle(annotated, (det["x1"], det["y1"]), (det["x2"], det["y2"]), color, 2)
        label = f"{det['class_name']} {det['confidence']:.2f}"
        cv2.putText(annotated, label, (det["x1"], max(det["y1"] - 5, 10)),
                    cv2.FONT_HERSHEY_SIMPLEX, 0.5, color, 1)

    for v in result.get("violations", []):
        cv2.putText(annotated, f"! {v.violation_type}", (10, 30),
                    cv2.FONT_HERSHEY_SIMPLEX, 0.8, (0, 0, 255), 2)

    if plate:
        cv2.putText(annotated, f"PLATE: {plate}", (10, 60),
                    cv2.FONT_HERSHEY_SIMPLEX, 0.8, (0, 255, 255), 2)

    return draw_violations(annotated, result.get("detections", []), result.get("violations", []))


def process_video_file(
    video_path: str,
    speed_limit_kmh: float = 60.0,
    annotate: bool = False,
) -> list[FrameResult]:
    """
    Process a recorded video file and return a list of FrameResult objects.

    Args:
        video_path:     path to the video file
        speed_limit_kmh: local speed limit for overspeed detection
        annotate:       if True, encode annotated frame as base64 in result
    """
    cap = cv2.VideoCapture(video_path)
    if not cap.isOpened():
        raise ValueError(f"Cannot open video: {video_path}")

    fps = cap.get(cv2.CAP_PROP_FPS) or 25.0
    results: list[FrameResult] = []
    frame_idx = 0
    processed = 0
    prev_boxes = None
    tracker = VehicleTracker(PIXELS_PER_METER)

    logger.info("[VIDEO] Processing %s  fps=%.1f", video_path, fps)

    try:
        while True:
            ret, frame = cap.read()
            if not ret:
                break

            if frame_idx % VIDEO_FRAME_SKIP == 0:
                ts = frame_idx / fps
                quality = is_good_quality(frame)

                analysis = analyse_frame(
                    frame,
                    speed_limit_kmh=speed_limit_kmh,
                    prev_boxes=prev_boxes,
                    fps=fps,
                    tracker=tracker,
                    timestamp=ts,
                )

                plate_info = extract_plate_from_image(frame)
                prev_boxes = analysis["detections"]

                frame_b64 = ""
                if annotate:
                    ann = _annotate_frame(frame, analysis, plate_info["plate"])
                    frame_b64 = encode_image_base64(ann)

                results.append(FrameResult(
                    frame_index=frame_idx,
                    timestamp_sec=round(ts, 3),
                    plate=plate_info["plate"],
                    plate_confidence=plate_info["confidence"],
                    violations=analysis["violations"],
                    person_count=analysis["person_count"],
                    vehicle_count=analysis["vehicle_count"],
                    quality=quality,
                    frame_b64=frame_b64,
                ))
                processed += 1

            frame_idx += 1
            if processed >= VIDEO_MAX_FRAMES:
                logger.info("[VIDEO] Reached max frame limit (%d), stopping.", VIDEO_MAX_FRAMES)
                break

    finally:
        cap.release()

    logger.info("[VIDEO] Done. Frames processed: %d / %d", processed, frame_idx)
    return results


def process_camera_stream(
    camera_source: int | str = CAMERA_INDEX,
    max_frames: int = 200,
    speed_limit_kmh: float = 60.0,
    annotate: bool = True,
) -> list[FrameResult]:
    """
    Process frames from a live camera or RTSP stream.

    camera_source: int (webcam index) or str (RTSP URL)
    max_frames:    stop after this many *processed* frames
    """
    cap = cv2.VideoCapture(camera_source)
    if not cap.isOpened():
        raise ValueError(f"Cannot open camera source: {camera_source}")

    # Try to read FPS from the stream
    fps = cap.get(cv2.CAP_PROP_FPS) or 25.0

    results: list[FrameResult] = []
    frame_idx = 0
    processed = 0
    prev_boxes = None
    tracker = VehicleTracker(PIXELS_PER_METER)
    start_time = time.time()

    logger.info("[CAM] Starting stream from source=%s", camera_source)

    try:
        while processed < max_frames:
            ret, frame = cap.read()
            if not ret:
                logger.warning("[CAM] Frame read failed — end of stream or camera error.")
                break

            if frame_idx % VIDEO_FRAME_SKIP == 0:
                ts = time.time() - start_time
                quality = is_good_quality(frame)

                analysis = analyse_frame(
                    frame,
                    speed_limit_kmh=speed_limit_kmh,
                    prev_boxes=prev_boxes,
                    fps=fps,
                    tracker=tracker,
                    timestamp=ts,
                )

                plate_info = extract_plate_from_image(frame)
                prev_boxes = analysis["detections"]

                frame_b64 = ""
                if annotate:
                    ann = _annotate_frame(frame, analysis, plate_info["plate"])
                    frame_b64 = encode_image_base64(ann)

                results.append(FrameResult(
                    frame_index=frame_idx,
                    timestamp_sec=round(ts, 3),
                    plate=plate_info["plate"],
                    plate_confidence=plate_info["confidence"],
                    violations=analysis["violations"],
                    person_count=analysis["person_count"],
                    vehicle_count=analysis["vehicle_count"],
                    quality=quality,
                    frame_b64=frame_b64,
                ))
                processed += 1

            frame_idx += 1

    finally:
        cap.release()

    logger.info("[CAM] Stream ended. Frames processed: %d", processed)
    return results
