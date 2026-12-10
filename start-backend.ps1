# Lance tout le backend RévisIA dans l'ordre, en arrière-plan (aucune fenêtre).
# Journaux : logs\<service>.log  |  Arrêt : .\stop-backend.ps1
# Usage (depuis la racine du projet) :
#   powershell -ExecutionPolicy Bypass -File .\start-backend.ps1 -DbPassword "mot_de_passe_postgres"
# Options : -DbUrl "jdbc:postgresql://localhost:5432/revisa" si PostgreSQL n'est pas sur le port 5433.
param(
    [Parameter(Mandatory = $true)][string]$DbPassword,
    [string]$DbUrl = "jdbc:postgresql://localhost:5433/revisa",
    [string]$DbUser = "postgres"
)
$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
$backend = Join-Path $root "backend"

# 1. Compilation (une seule fois : si un jar manque)
$services = "discovery-service", "config-service", "auth-service", "ai-service", "quiz-service", "gateway-service"
$missing = $services | Where-Object { -not (Test-Path (Join-Path $backend "$_\target\$_-1.0.0.jar")) }
if ($missing) {
    Write-Host "Compilation du backend (la premiere fois, Maven telecharge les dependances)..." -ForegroundColor Cyan
    Push-Location $backend
    & .\mvnw.cmd -q clean package -DskipTests
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "Echec de la compilation Maven" }
    Pop-Location
}

# Variables lues par auth-service et quiz-service (via config-service)
$env:DB_PASSWORD = $DbPassword
$env:DB_URL = $DbUrl
$env:DB_USERNAME = $DbUser

function Wait-Port([int]$port, [string]$name) {
    Write-Host "  attente de $name (port $port)..." -NoNewline
    for ($i = 0; $i -lt 90; $i++) {
        $c = New-Object Net.Sockets.TcpClient
        try { $c.Connect("127.0.0.1", $port); $c.Close(); Write-Host " OK" -ForegroundColor Green; return }
        catch { Start-Sleep -Seconds 2 } finally { $c.Dispose() }
    }
    throw "$name ne demarre pas : voir logs\$name.log"
}

# 2. Démarrage dans l'ordre, sans fenêtre : chaque java hérite des variables DB_* ci-dessus
$logs = Join-Path $root "logs"
New-Item -ItemType Directory -Force $logs | Out-Null
$pidFile = Join-Path $logs "pids.txt"
Set-Content $pidFile ""
$ports = @{ "discovery-service" = 8761; "config-service" = 8888; "auth-service" = 8081; "ai-service" = 8083; "quiz-service" = 8082; "gateway-service" = 8080 }
foreach ($s in $services) {
    Write-Host "Demarrage de $s" -ForegroundColor Cyan
    $jar = Join-Path $backend "$s\target\$s-1.0.0.jar"
    $p = Start-Process java -ArgumentList "-jar", "`"$jar`"" -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput (Join-Path $logs "$s.log") -RedirectStandardError (Join-Path $logs "$s.err.log")
    Add-Content $pidFile $p.Id
    Wait-Port $ports[$s] $s
}

# 3. La gateway répond 503 tant qu'elle n'a pas encore vu les services dans Eureka
function Get-Status([string]$url) {
    try { Invoke-WebRequest $url -UseBasicParsing | Out-Null; return 200 }
    catch { if ($_.Exception.Response) { return [int]$_.Exception.Response.StatusCode } else { return 0 } }
}
Write-Host "  attente du routage de la gateway..." -NoNewline
for ($i = 0; $i -lt 60; $i++) {
    # 401 = la requête arrive bien au service (non connecté) ; 503 = la gateway ne le voit pas encore
    $codes = "http://localhost:8080/auth/login", "http://localhost:8080/quizzes/published" | ForEach-Object { Get-Status $_ }
    if (-not ($codes | Where-Object { $_ -eq 0 -or $_ -eq 503 })) { break }
    Start-Sleep -Seconds 2
}
Write-Host " OK" -ForegroundColor Green

Write-Host ""
Write-Host "Backend pret. Eureka : http://localhost:8761  |  API : http://localhost:8080" -ForegroundColor Green
Write-Host "Arret : powershell -ExecutionPolicy Bypass -File .\stop-backend.ps1"
Write-Host "Ensuite : ollama serve (modele mistral), puis dans frontend : npm install ; npm start"
