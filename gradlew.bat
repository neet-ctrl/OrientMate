@echo off
where gradle >nul 2>nul
if %ERRORLEVEL% NEQ 0 (
  echo Gradle is not available. Run this project through the GitHub Actions workflow.
  exit /b 1
)
gradle %*