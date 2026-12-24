$ErrorActionPreference = "Continue"

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "   INICIANDO CPMA - TOTEM DE AUTOATENDIMENTO              " -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

$root = Split-Path -Parent $PSScriptRoot
# O servidor fica neste mesmo PC. Para um servidor em outra maquina, defina CPMA_SERVER_IP antes de iniciar.
$serverIp = "127.0.0.1"
if ($env:CPMA_SERVER_IP) { $serverIp = $env:CPMA_SERVER_IP.Trim() }

Write-Host "Aguardando o servidor em ${serverIp}:8080..." -ForegroundColor Yellow
$pronto = $false
for ($i = 0; $i -lt 35 -and -not $pronto; $i++) {
    try {
        # so vale se quem respondeu e o servidor do CPMA, e nao outro programa na porta (B52)
        $resp = Invoke-RestMethod -Uri "http://${serverIp}:8080/api/v1/totem/status" -TimeoutSec 1 -ErrorAction Stop
        $pronto = $resp.service -eq "cpma-backend"
        if (-not $pronto) { Start-Sleep -Seconds 1 }
    } catch {
        Start-Sleep -Seconds 1
    }
}
if (-not $pronto) {
    Write-Host "O servidor do CPMA ainda nao respondeu em ${serverIp}:8080. Inicie o start_admin.bat; o totem conecta sozinho quando ele subir." -ForegroundColor Yellow
}
# O endereco abaixo vence o que estiver salvo na tela de configuracao do totem (B52).

Set-Content -Path (Join-Path $root "cpma-server-ip.txt") -Value $serverIp -Force
Write-Host ""
Write-Host "==========================================================" -ForegroundColor Green
Write-Host "   TOTEM APONTANDO PARA O SERVIDOR: ${serverIp}:8080        " -ForegroundColor Green
Write-Host "   (Configuracao e saida pedem o PIN do operador)        " -ForegroundColor Green
Write-Host "==========================================================" -ForegroundColor Green
Write-Host ""

$totemDir = Join-Path $root "cpma-desktop-totem"
Set-Location $totemDir

. (Join-Path $PSScriptRoot "preparar_tela.ps1")
try {
    Preparar-Tela $totemDir
} catch {
    Write-Host "[ERRO] $($_.Exception.Message)" -ForegroundColor Red
    Read-Host "Pressione ENTER para fechar"
    exit 1
}

$env:CPMA_SERVER_IP = $serverIp
$env:CPMA_SERVER_PORT = "8080"
$env:CPMA_API_URL = "http://${serverIp}:8080/api/v1"
$env:CPMA_KIOSK = "true"
npm run electron
