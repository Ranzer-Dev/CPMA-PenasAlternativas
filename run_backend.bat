@echo off
setlocal
cd /d "%~dp0"
echo ========================================================
echo   CPMA - Servidor Backend REST API (Spring Boot: 8080)
echo ========================================================

set MVN_CMD=mvn
where mvn >nul 2>nul
if %ERRORLEVEL% NEQ 0 (
    if exist "D:\apache-maven-3.9.9\bin\mvn.cmd" set MVN_CMD=D:\apache-maven-3.9.9\bin\mvn.cmd
)

echo Iniciando Spring Boot na porta 8080...
call %MVN_CMD% spring-boot:run -f cpma-backend/pom.xml
if %ERRORLEVEL% NEQ 0 (
    echo.
    echo [ERRO] O Spring Boot encerrou com erro. Leia a mensagem acima.
    pause
)
