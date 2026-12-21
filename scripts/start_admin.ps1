$ErrorActionPreference = "Continue"

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "   INICIANDO CPMA - PC DO DELEGADO (SERVIDOR + PAINEL)    " -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

$root = Split-Path -Parent $PSScriptRoot

# Painel, servidor e totem no mesmo PC: a API escuta so em 127.0.0.1 e nao abre porta na rede.
Set-Content -Path (Join-Path $root "cpma-server-ip.txt") -Value "127.0.0.1" -Force

function Parar-Com-Erro([string]$mensagem) {
    # B49: nada de "PRONTO" quando um passo falhou. Mostra o motivo e espera a pessoa ler.
    Write-Host ""
    Write-Host "[ERRO] $mensagem" -ForegroundColor Red
    Read-Host "Pressione ENTER para fechar"
    exit 1
}

function Porta-Ocupada([int]$porta) {
    return [bool](Get-NetTCPConnection -LocalPort $porta -State Listen -ErrorAction SilentlyContinue)
}

function Dono-Da-Porta([int]$porta) {
    $conexao = Get-NetTCPConnection -LocalPort $porta -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $conexao) { return "desconhecido" }
    $processo = Get-Process -Id $conexao.OwningProcess -ErrorAction SilentlyContinue
    if ($processo) { return "$($processo.ProcessName) (PID $($processo.Id))" }
    return "PID $($conexao.OwningProcess)"
}

# Quem responde e o CPMA? Confere o nome do servico, e nao so a porta (B50, B52).
function Backend-Do-Cpma {
    try {
        $resp = Invoke-RestMethod -Uri "http://127.0.0.1:8080/api/v1/totem/status" -TimeoutSec 2 -ErrorAction Stop
        return $resp.service -eq "cpma-backend"
    } catch { return $false }
}

function Facial-Do-Cpma {
    try {
        $resp = Invoke-RestMethod -Uri "http://127.0.0.1:8001/health" -TimeoutSec 2 -ErrorAction Stop
        return $resp.service -eq "cpma-facial-service"
    } catch { return $false }
}

Write-Host "[1/4] Verificando Banco de Dados PostgreSQL Local (127.0.0.1:5432)..." -ForegroundColor Yellow
$pgCheck = Test-NetConnection -ComputerName "127.0.0.1" -Port 5432 -InformationLevel Quiet -WarningAction SilentlyContinue
if (-not $pgCheck) {
    Write-Host "  -> PostgreSQL nao detectado em 127.0.0.1:5432. Tentando iniciar container cpma-postgres..." -ForegroundColor DarkYellow
    docker start cpma-postgres 2>$null | Out-Null
    if ($LASTEXITCODE -ne 0) {
        Parar-Com-Erro "Nao foi possivel iniciar o container cpma-postgres. Abra o Docker Desktop, espere ele ficar pronto e tente de novo."
    }
    for ($i = 0; $i -lt 30 -and -not $pgCheck; $i++) {
        Start-Sleep -Seconds 1
        $pgCheck = Test-NetConnection -ComputerName "127.0.0.1" -Port 5432 -InformationLevel Quiet -WarningAction SilentlyContinue
    }
    if (-not $pgCheck) {
        Parar-Com-Erro "O banco nao respondeu em 127.0.0.1:5432 depois de 30 segundos."
    }
}
Write-Host "  -> PostgreSQL ativo localmente em 127.0.0.1:5432 (porta isolada da LAN)." -ForegroundColor Green

Write-Host "[2/4] Iniciando Servico Biometrico Facial (127.0.0.1:8001)..." -ForegroundColor Yellow
if (Facial-Do-Cpma) {
    Write-Host "  -> O servico facial do CPMA ja esta rodando; sera reaproveitado." -ForegroundColor Green
} elseif (Porta-Ocupada 8001) {
    Parar-Com-Erro "A porta 8001 esta em uso por outro programa: $(Dono-Da-Porta 8001). Feche esse programa e tente de novo. Nada foi encerrado."
} else {
    $facialBat = Join-Path $root "run_facial_service.bat"
    Start-Process "cmd.exe" -ArgumentList "/c `"$facialBat`"" -WindowStyle Minimized
}

Write-Host "[3/4] Iniciando Backend REST API (Spring Boot: 127.0.0.1:8080)..." -ForegroundColor Yellow
$backend = $null
if (Backend-Do-Cpma) {
    Write-Host "  -> O servidor do CPMA ja esta rodando; sera reaproveitado." -ForegroundColor Green
} elseif (Porta-Ocupada 8080) {
    Parar-Com-Erro "A porta 8080 esta em uso por outro programa: $(Dono-Da-Porta 8080). Feche esse programa e tente de novo. Nada foi encerrado."
} else {
    $backendBat = Join-Path $root "run_backend.bat"
    $backend = Start-Process "cmd.exe" -ArgumentList "/c `"$backendBat`"" -WindowStyle Minimized -PassThru
}

# A primeira compilacao do Maven pode levar minutos: espera ate 3 minutos, e para antes se a janela do servidor fechar.
Write-Host "[4/4] Aguardando a API em http://127.0.0.1:8080/api/v1/totem/status (ate 3 minutos)..." -ForegroundColor Yellow
$apiReady = Backend-Do-Cpma
for ($i = 0; $i -lt 180 -and -not $apiReady; $i++) {
    if ($backend -and $backend.HasExited) {
        Parar-Com-Erro "O servidor encerrou ao iniciar. Abra run_backend.bat para ver o erro (Maven ausente, banco fora do ar ou falha de compilacao)."
    }
    Start-Sleep -Seconds 1
    $apiReady = Backend-Do-Cpma
}
if (-not $apiReady) {
    Parar-Com-Erro "O servidor nao respondeu em 3 minutos. Veja a janela 'CPMA - Servidor Backend' minimizada na barra de tarefas."
}
if (-not (Facial-Do-Cpma)) {
    Write-Host "  -> Aviso: o servico facial ainda nao respondeu. O painel abre, mas a identificacao por foto pode falhar ate ele subir." -ForegroundColor DarkYellow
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
