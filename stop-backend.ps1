# Arrête les services lancés par start-backend.ps1 (ids enregistrés dans logs\pids.txt).
$pidFile = Join-Path $PSScriptRoot "logs\pids.txt"
if (-not (Test-Path $pidFile)) { Write-Host "Aucun service lance par start-backend.ps1"; exit }
Get-Content $pidFile | Where-Object { $_ -match '^\d+$' } | ForEach-Object {
    $p = Get-Process -Id $_ -ErrorAction SilentlyContinue
    if ($p -and $p.ProcessName -eq "java") { Stop-Process -Id $_ -Force; Write-Host "arrete : $_" }
}
Remove-Item $pidFile
Write-Host "Backend arrete."
