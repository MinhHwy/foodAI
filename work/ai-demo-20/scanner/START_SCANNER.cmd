@echo off
setlocal
cd /d "%~dp0..\..\.."
echo Smart Scanner - http://127.0.0.1:8002/
echo Press Ctrl+C to stop.
"foodai-ai-service\venv\Scripts\python.exe" "work\ai-demo-20\scanner\scanner.py"
if errorlevel 1 pause
