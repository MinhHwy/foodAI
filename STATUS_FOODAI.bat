@echo off
title FoodAI - Status
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command ^
  "Import-Module '%~dp0tools\launcher\FoodAI-Launcher.psm1' -Force; Show-FoodAIStatus"
pause
