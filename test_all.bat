@echo off
setlocal
cd /d "%~dp0"
echo ========================================================
echo   CPMA - EXECUTANDO BATERIA COMPLETA DE TESTES
echo ========================================================

if not defined CPMA_TEST_DB_URL (
    echo [ERRO] Defina CPMA_TEST_DB_URL com um PostgreSQL descartavel, fora da porta 5432.
    echo        Os testes criam, alteram e apagam dados: nunca use o banco real.
    echo        docker run -d --rm --name cpma-test -p 127.0.0.1:55432:5432 -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=cpma postgres:16-alpine
    echo        set CPMA_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/cpma
    exit /b 1
)

set MVN_CMD=mvn
where mvn >nul 2>nul
if %ERRORLEVEL% NEQ 0 (
    if exist "D:\apache-maven-3.9.9\bin\mvn.cmd" set MVN_CMD=D:\apache-maven-3.9.9\bin\mvn.cmd
)

echo.
echo [1/4] Testando cpma-backend (Java Spring Boot 3 + MockMvc)...
call %MVN_CMD% test -f cpma-backend/pom.xml
if %ERRORLEVEL% NEQ 0 (
    echo [ERRO] Falha nos testes do cpma-backend!
    exit /b %ERRORLEVEL%
)

echo.
echo [2/4] Testando cpma-facial-service (Python FastAPI + Biometria)...
set PYTHONPATH=cpma-facial-service
python -m pytest -c cpma-facial-service/pytest.ini cpma-facial-service/tests
if %ERRORLEVEL% NEQ 0 (
    echo [ERRO] Falha nos testes do servico biometrico!
    exit /b %ERRORLEVEL%
)

echo.
echo [3/4] Testando e validando build de cpma-desktop-delegado (Vitest + React + TypeScript + Vite)...
call npm --prefix cpma-desktop-delegado test
if %ERRORLEVEL% NEQ 0 (
    echo [ERRO] Falha nos testes do cpma-desktop-delegado!
    exit /b %ERRORLEVEL%
)
call npm --prefix cpma-desktop-delegado run build
if %ERRORLEVEL% NEQ 0 (
    echo [ERRO] Falha no build do cpma-desktop-delegado!
    exit /b %ERRORLEVEL%
)

echo.
echo [4/4] Testando e validando build de cpma-desktop-totem (Vitest + React + TypeScript + Vite)...
call npm --prefix cpma-desktop-totem test
if %ERRORLEVEL% NEQ 0 (
    echo [ERRO] Falha nos testes do cpma-desktop-totem!
    exit /b %ERRORLEVEL%
)
call npm --prefix cpma-desktop-totem run build
if %ERRORLEVEL% NEQ 0 (
    echo [ERRO] Falha no build do cpma-desktop-totem!
    exit /b %ERRORLEVEL%
)

echo.
echo ========================================================
echo   TODOS OS TESTES E BUILDS FORAM APROVADOS COM SUCESSO!
echo ========================================================
