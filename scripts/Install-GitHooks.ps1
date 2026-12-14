# SCEE-mc: point core.hooksPath at tracked githooks/
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    git config core.hooksPath githooks
    Write-Host "core.hooksPath = githooks"
    $bash = (Get-Command bash -ErrorAction SilentlyContinue)
    if ($bash) {
        & bash "$root/githooks/self-test.sh"
    } else {
        Write-Host "Hinweis: bash nicht gefunden — githooks/self-test.sh manuell ausführen."
    }
} finally {
    Pop-Location
}