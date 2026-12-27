@echo off
setlocal
title FoodAI - Scanner V3.1
set "FOODAI_MODEL_VERSION=foodai-scanner-v3.1"
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command ^
  "Import-Module '%~dp0tools\launcher\FoodAI-Launcher.psm1' -Force -ErrorAction Stop; Start-FoodAI"
set "foodai_result=%errorlevel%"
if not "%FOODAI_NONINTERACTIVE%"=="1" pause
exit /b %foodai_result%
