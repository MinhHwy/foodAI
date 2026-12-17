@echo off
title FoodAI - Stopping...
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command ^
  "Import-Module '%~dp0tools\launcher\FoodAI-Launcher.psm1' -Force; Stop-FoodAI"
if not "%FOODAI_NONINTERACTIVE%"=="1" pause
