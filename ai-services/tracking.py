"""DeepSORT vehicle tracking and calibrated speed estimation."""
from collections import defaultdict
import math

from deep_sort_realtime.deepsort_tracker import DeepSort
from config import TRAFFIC_FLOW_DIRECTION, WRONG_SIDE_CONSECUTIVE_FRAMES, WRONG_SIDE_MIN_X_DELTA


class VehicleTracker:
    def __init__(self, pixels_per_meter: float, max_age: int = 30):
        self.pixels_per_meter = pixels_per_meter
        self.tracker = DeepSort(max_age=max_age, n_init=2)
        self.positions: dict[int, tuple[float, float, float]] = {}
        self.reverse_direction_streaks: dict[int, int] = {}
        self.expected_x_direction = -1 if TRAFFIC_FLOW_DIRECTION == "right_to_left" else 1

    def update(self, frame, vehicles: list[dict], timestamp: float) -> list[dict]:
        raw = [(
            [v["x1"], v["y1"], v["x2"] - v["x1"], v["y2"] - v["y1"]],
            v["confidence"], v["class_name"],
        ) for v in vehicles]
        tracks = self.tracker.update_tracks(raw, frame=frame)
        tracked = []
        for track in tracks:
            if not track.is_confirmed():
                continue
            x1, y1, x2, y2 = map(float, track.to_ltrb())
            candidate = max(vehicles, key=lambda v: _iou_ltrb((x1, y1, x2, y2), v), default=None)
            if candidate is None or _iou_ltrb((x1, y1, x2, y2), candidate) < 0.20:
                continue
            item = {**candidate, "track_id": int(track.track_id)}
            center = ((x1 + x2) / 2, (y1 + y2) / 2)
            previous = self.positions.get(item["track_id"])
            reverse_streak = 0
            if previous and self.pixels_per_meter > 0:
                elapsed = timestamp - previous[2]
                if elapsed > 0:
                    pixels = math.dist(center, previous[:2])
                    item["speed_kmh"] = round((pixels / self.pixels_per_meter) / elapsed * 3.6, 1)
            if previous:
                delta_x = center[0] - previous[0]
                if delta_x * self.expected_x_direction <= -WRONG_SIDE_MIN_X_DELTA:
                    reverse_streak = self.reverse_direction_streaks.get(item["track_id"], 0) + 1
                else:
                    reverse_streak = 0
            self.reverse_direction_streaks[item["track_id"]] = reverse_streak
            item["wrong_side_streak"] = reverse_streak
            item["moving_wrong_side"] = reverse_streak >= WRONG_SIDE_CONSECUTIVE_FRAMES
            self.positions[item["track_id"]] = (*center, timestamp)
            tracked.append(item)
        return tracked


def _iou_ltrb(box: tuple[float, float, float, float], det: dict) -> float:
    x1, y1, x2, y2 = box
    ix1, iy1 = max(x1, det["x1"]), max(y1, det["y1"])
    ix2, iy2 = min(x2, det["x2"]), min(y2, det["y2"])
    inter = max(0, ix2 - ix1) * max(0, iy2 - iy1)
    union = max(1, (x2 - x1) * (y2 - y1) + (det["x2"] - det["x1"]) * (det["y2"] - det["y1"]) - inter)
    return inter / union
