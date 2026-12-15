@echo off
rem Start portfolio-ledger on this PC for testing (http://localhost:8080).
rem Uses data\ledger.db and API keys from .env in the project root.
rem Close this window or press Ctrl+C to stop the server.

setlocal
cd /d "%~dp0"

curl.exe -fs -o nul http://127.0.0.1:8080/actuator/health
if not errorlevel 1 (
    echo portfolio-ledger is already running. Opening the browser.
    start "" http://localhost:8080
    exit /b 0
)

if not exist .env echo [warning] .env not found. Exchange rates and prices will not be fetched automatically.

rem Open the browser once the server answers (gives up after about 2 minutes)
start "" /b powershell -NoProfile -WindowStyle Hidden -Command "for ($i = 0; $i -lt 120; $i++) { try { Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 http://127.0.0.1:8080/actuator/health | Out-Null; Start-Process 'http://localhost:8080'; break } catch { Start-Sleep -Seconds 1 } }"

echo Starting portfolio-ledger... the browser opens when it is ready.
rem Full path: some shells do not run programs from the current folder
call "%~dp0gradlew.bat" bootRun --console=plain
endlocal
