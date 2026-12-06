# Runs gradlew.bat with a wall-clock limit and stops the job (not only the shell).
param(
    [Parameter(Mandatory = $true, Position = 0)]
    [string[]]$GradleArgs,
    [int]$TimeoutSeconds = 600,
    [string]$ProjectDirectory = (Get-Location).Path
)

$ErrorActionPreference = "Stop"
Push-Location $ProjectDirectory
try {
    $job = Start-Job -ArgumentList $ProjectDirectory, $GradleArgs {
        param($wd, $args)
        Set-Location $wd
        & .\gradlew.bat @args
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }
    if (-not (Wait-Job $job -Timeout $TimeoutSeconds)) {
        Stop-Job $job -ErrorAction SilentlyContinue
        Remove-Job $job -Force -ErrorAction SilentlyContinue
        Write-Error "Gradle exceeded ${TimeoutSeconds}s in $ProjectDirectory"
    }
    $output = Receive-Job $job -Wait
    $output | Write-Output
    Remove-Job $job -Force -ErrorAction SilentlyContinue
    if ($job.State -eq 'Failed') { exit 1 }
} finally {
    Pop-Location
}