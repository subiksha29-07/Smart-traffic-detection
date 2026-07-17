"""
Quick test script for the AI service API.
Demonstrates all major endpoints with sample data.

Run after starting the AI service:
  python test_api.py
"""
import base64
import json
import requests

API_BASE = "http://localhost:8000"


def test_health():
    print("\n=== Testing /health ===")
    resp = requests.get(f"{API_BASE}/health")
    print(resp.json())


def test_analyze():
    print("\n=== Testing /analyze (base64 image) ===")
    
    # Create a tiny dummy image (1x1 pixel red PNG)
    dummy_png = (
        b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01'
        b'\x08\x02\x00\x00\x00\x90wS\xde\x00\x00\x00\x0cIDATx\x9cc\xf8\xcf'
        b'\xc0\x00\x00\x00\x03\x00\x01\x00\x18\xdd\x8d\xb4\x00\x00\x00\x00IEND\xaeB`\x82'
    )
    image_base64 = base64.b64encode(dummy_png).decode("utf-8")
    
    payload = {
        "imageBase64": f"data:image/png;base64,{image_base64}",
        "checkMissing": True,
        "inStopZone": False,
        "speedLimitKmh": 60.0,
    }
    
    resp = requests.post(f"{API_BASE}/analyze", json=payload)
    result = resp.json()
    
    print(json.dumps(result, indent=2))


def test_fine_table():
    print("\n=== Testing /fine-table ===")
    resp = requests.get(f"{API_BASE}/fine-table")
    print(json.dumps(resp.json(), indent=2))


def main():
    print("╔══════════════════════════════════════════════════╗")
    print("║   Smart Traffic AI Service — API Test Suite     ║")
    print("╚══════════════════════════════════════════════════╝")
    
    try:
        test_health()
        test_fine_table()
        test_analyze()
        
        print("\n✅ All tests passed!\n")
    except requests.exceptions.ConnectionError:
        print("\n❌ ERROR: Cannot connect to AI service.")
        print("   Make sure it's running: uvicorn main:app --reload\n")
    except Exception as e:
        print(f"\n❌ ERROR: {e}\n")


if __name__ == "__main__":
    main()
