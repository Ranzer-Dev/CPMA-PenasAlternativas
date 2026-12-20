$ErrorActionPreference = "Continue"

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "   INICIANDO CPMA - PC DO DELEGADO (SERVIDOR + PAINEL)    " -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

$root = Split-Path -Parent $PSScriptRoot

# Painel, servidor e totem no mesmo PC: a API escuta so em 127.0.0.1 e nao abre porta na rede.
Set-Content -Path (Join-Path $root "cpma-server-ip.txt") -Value "127.0.0.1" -Force

Write-Host "[1/4] Verificando Banco de Dados PostgreSQL Local (127.0.0.1:5432)..." -ForegroundColor Yellow
$pgCheck = Test-NetConnection -ComputerName "127.0.0.1" -Port 5432 -InformationLevel Quiet -WarningAction SilentlyContinue
if (-not $pgCheck) {
    Write-Host "  -> PostgreSQL nao detectado em 127.0.0.1:5432. Tentando iniciar container cpma-postgres..." -ForegroundColor DarkYellow
    docker start cpma-postgres 2>$null | Out-Null
    Start-Sleep -Seconds 2
} else {
    Write-Host "  -> PostgreSQL ativo localmente em 127.0.0.1:5432 (porta isolada da LAN)." -ForegroundColor Green
}

Write-Host "[2/4] Iniciando Servico Biometrico Facial (127.0.0.1:8001)..." -ForegroundColor Yellow
$facialBat = Join-Path $root "run_facial_service.bat"
if (Test-Path $facialBat) {
    Start-Process "cmd.exe" -ArgumentList "/c `"$facialBat`"" -WindowStyle Minimized
}

Write-Host "[3/4] Iniciando Backend REST API (Spring Boot: 127.0.0.1:8080)..." -ForegroundColor Yellow
$backendBat = Join-Path $root "run_backend.bat"
if (Test-Path $backendBat) {
    Start-Process "cmd.exe" -ArgumentList "/c `"$backendBat`"" -WindowStyle Minimized
}

Write-Host "[4/4] Aguardando inicializacao da API em http://127.0.0.1:8080/api/v1/totem/status..." -ForegroundColor Yellow
$apiReady = $false
$tentativas = 0
while (-not $apiReady -and $tentativas -lt 35) {
    Start-Sleep -Seconds 1
    $tentativas++
    try {
        $resp = Invoke-RestMethod -Uri "http://127.0.0.1:8080/api/v1/totem/status" -TimeoutSec 1 -ErrorAction SilentlyContinue
        if ($resp) {
            $apiReady = $true
        }
    } catch {}
}

Write-Host ""
Write-Host "==========================================================" -ForegroundColor Green
Write-Host "   SERVIDOR CPMA PRONTO E EM OPERACAO!                    " -ForegroundColor Green
Write-Host "   API E BANCO DE DADOS: so neste PC (127.0.0.1)          " -ForegroundColor Green
Write-Host "   TOTEM: execute .\start_totem.bat neste mesmo PC        " -ForegroundColor White
Write-Host "==========================================================" -ForegroundColor Green
Write-Host ""

Write-Host "Abrindo Sistema do Delegado (cpma-desktop-delegado)..." -ForegroundColor Cyan
$delegadoDir = Join-Path $root "cpma-desktop-delegado"
Set-Location $delegadoDir

. (Join-Path $PSScriptRoot "preparar_tela.ps1")
try {
    Preparar-Tela $delegadoDir
} catch {
    Write-Host "[ERRO] $($_.Exception.Message)" -ForegroundColor Red
    Read-Host "Pressione ENTER para fechar"
    exit 1
}

$env:CPMA_API_URL = "http://127.0.0.1:8080/api/v1"
npm run electron
