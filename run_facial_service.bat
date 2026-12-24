@echo off
setlocal
cd /d "%~dp0"
echo ========================================================
echo   CPMA - Servico Biometrico Facial (Python: 8001)
echo ========================================================

set PYTHONPATH=cpma-facial-service
python cpma-facial-service/app/main.py
if %ERRORLEVEL% NEQ 0 (
    echo.
    echo [ERRO] O servico facial encerrou com erro. Leia a mensagem acima.
    pause
)
