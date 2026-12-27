@echo off
setlocal
cd /d "%~dp0..\..\.."
echo FoodAI V3 - http://127.0.0.1:8003/
set "FOODAI_EXPERT=1"
"foodai-ai-service\venv\Scripts\python.exe" -u "work\ai-demo-20\scanner-v3\scanner.py"
if errorlevel 1 pause
