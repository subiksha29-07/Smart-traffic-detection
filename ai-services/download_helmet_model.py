"""Download the approved Roboflow helmet model to ai-services/models/helmet.pt.

The private API key is read only from ROBOFLOW_API_KEY in the process environment.
"""
import os
from pathlib import Path

from roboflow import Roboflow

from config import HELMET_MODEL_PATH

WORKSPACE = "learning-evidence"
PROJECT = "helmet-detection_yolov8"
VERSION = 3


def main():
    api_key = os.getenv("ROBOFLOW_API_KEY")
    if not api_key:
        raise RuntimeError("ROBOFLOW_API_KEY must be set before downloading model weights")

    HELMET_MODEL_PATH.parent.mkdir(parents=True, exist_ok=True)
    model = Roboflow(api_key=api_key).workspace(WORKSPACE).project(PROJECT).version(VERSION).model
    if model is None:
        raise RuntimeError(
            "Roboflow did not make raw model weights available for this model/account. "
            "Download weights from a Core plan or place the approved weights.pt at "
            f"{HELMET_MODEL_PATH}."
        )
    downloaded = Path(model.download(location=str(HELMET_MODEL_PATH.parent)))
    if downloaded != HELMET_MODEL_PATH:
        downloaded.replace(HELMET_MODEL_PATH)
    print(f"Helmet model saved to {HELMET_MODEL_PATH}")


if __name__ == "__main__":
    main()
