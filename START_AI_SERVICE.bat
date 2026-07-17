@echo off
echo ============================================
echo Smart Traffic AI Service Startup
echo ============================================
echo.

cd ai-services

:: Check if venv exists
if not exist "venv\" (
    echo Creating virtual environment...
    python -m venv venv
    echo.
)

:: Activate venv
call venv\Scripts\activate

:: Install/upgrade deps
echo Installing dependencies...
pip install --upgrade pip
pip install -r requirements.txt
echo.

:: Pre-download models (optional, speeds up first request)
echo Pre-downloading AI models (this may take a few minutes on first run)...
python -c "import easyocr; easyocr.Reader(['en'], gpu=False)" 2>nul
python -c "from ultralytics import YOLO; YOLO('yolov8n.pt')" 2>nul
echo.

:: Start FastAPI
echo Starting AI service on http://localhost:8000
echo API docs: http://localhost:8000/docs
echo.
uvicorn main:app --host 0.0.0.0 --port 8000 --reload

pause
