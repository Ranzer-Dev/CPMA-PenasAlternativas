# Compila a tela a cada abertura: sem isso, um "git pull" deixa a versao anterior rodando sem aviso.
function Preparar-Tela([string]$pasta) {
    $nome = Split-Path -Leaf $pasta
    Push-Location $pasta
    try {
        $trava = Join-Path $pasta "package-lock.json"
        $instalado = Join-Path $pasta "node_modules/.package-lock.json"
        if (-not (Test-Path $instalado) -or (Get-Item $trava).LastWriteTimeUtc -gt (Get-Item $instalado -Force).LastWriteTimeUtc) {
            Write-Host "Instalando dependencias do $nome..." -ForegroundColor Yellow
            npm install | Out-Host
            if ($LASTEXITCODE -ne 0) { throw "Falha ao instalar as dependencias do $nome. Verifique a internet e tente de novo." }
            # O npm nem sempre regrava este arquivo; a data nova evita reinstalar na proxima abertura.
            if (Test-Path $instalado) { (Get-Item $instalado -Force).LastWriteTimeUtc = [DateTime]::UtcNow }
        }
        Write-Host "Compilando interface do $nome..." -ForegroundColor Yellow
        npm run build | Out-Host
        if ($LASTEXITCODE -ne 0) { throw "Falha ao compilar o $nome. A tela nao foi aberta para nao mostrar uma versao antiga." }
    } finally {
        Pop-Location
    }
}
