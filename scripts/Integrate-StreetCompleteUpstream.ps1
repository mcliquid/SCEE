# Integrate new StreetComplete upstream commits without replaying old squash conflicts.
# Do not run: git merge streetcomplete/master on SCEE-mc directly after squash publishes.
param(
    [switch]$FullMerge,
    [switch]$SealOnly
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

$headFile = Join-Path $root "res\metadata\streetcomplete-integration-head.txt"
$integrationBranch = "upstream-integration"
$upstreamRef = "streetcomplete/master"

git config --local rerere.enabled true | Out-Null
git config --local rerere.autoupdate true | Out-Null

git fetch streetcomplete master

function Get-RecordedHead {
    if (-not (Test-Path $headFile)) {
        throw "Missing $headFile — set to the streetcomplete/master SHA already in your tree (e.g. after last squash)."
    }
    $line = Get-Content $headFile | Where-Object { $_ -match '\S' -and $_ -notmatch '^\s*#' } | Select-Object -First 1
  if (-not $line) { throw "No SHA in $headFile" }
    return $line.Trim()
}

function Set-RecordedHead([string]$sha) {
    $text = @(
        "# Last streetcomplete/master commit whose changes are already in the SCEE-mc tree"
        "# (via squash and/or cherry-pick). Next integration: only commits after this SHA."
        "# Update with scripts/Integrate-StreetCompleteUpstream.ps1 after each successful run."
        $sha
        ""
    ) -join "`n"
    Set-Content -Path $headFile -Value $text -NoNewline -Encoding utf8
}

function Test-GitRef([string]$ref) {
    git show-ref --verify --quiet $ref 2>$null
    return $LASTEXITCODE -eq 0
}

function Ensure-IntegrationBranch {
    $current = git branch --show-current
    $sceeTip = git rev-parse SCEE-mc
    $branchRef = "refs/heads/$integrationBranch"
    if (-not (Test-GitRef $branchRef)) {
        git branch $integrationBranch $sceeTip
        if ($LASTEXITCODE -ne 0) { throw "Failed to create branch $integrationBranch." }
        Write-Host "Created branch $integrationBranch at SCEE-mc ($sceeTip)."
    } else {
        Write-Host "Using existing branch $integrationBranch."
    }
    if ($current -ne $integrationBranch) {
        git checkout $integrationBranch
    }
    git merge -s ours SCEE-mc -m "Align integration branch with SCEE-mc tree."
    git merge -s ours $upstreamRef -m "Record upstream integration (tree unchanged)."
    if ($current -ne $integrationBranch) {
        git checkout $current
    }
}

$recorded = Get-RecordedHead
$upstreamTip = git rev-parse $upstreamRef

if ($SealOnly) {
    Ensure-IntegrationBranch
    Set-RecordedHead $upstreamTip
    Write-Host "Sealed $integrationBranch; recorded head $upstreamTip"
    exit 0
}

$range = git rev-list --reverse "${recorded}..${upstreamRef}" 2>$null
if (-not $range) {
    Write-Host "No new upstream commits after $recorded."
    Ensure-IntegrationBranch
    exit 0
}

Write-Host "New upstream commits:"
git log --oneline "${recorded}..${upstreamRef}"

if ($FullMerge) {
    Ensure-IntegrationBranch
    git checkout $integrationBranch
    Write-Host "Full merge $upstreamRef (expect fork conflicts only once per file while rerere learns)..."
    git merge $upstreamRef -m "Merge upstream changes"
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Resolve conflicts, then: git commit; scripts/Integrate-StreetCompleteUpstream.ps1 -SealOnly; merge/squash to SCEE-mc as usual."
        exit 1
    }
    Set-RecordedHead $upstreamTip
    git checkout SCEE-mc
    Write-Host "Done. Test $integrationBranch, then squash-publish to SCEE-mc."
    exit 0
}

# Default: cherry-pick only new commits onto SCEE-mc (typical: 0 conflicts).
if ((git branch --show-current) -ne "SCEE-mc") {
    git checkout SCEE-mc
}
foreach ($sha in $range) {
    git cherry-pick -n $sha
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Cherry-pick failed at $sha. Resolve, then: git cherry-pick --continue"
        Write-Host "Or use: scripts/Integrate-StreetCompleteUpstream.ps1 -FullMerge"
        exit 1
    }
    $subject = (git log -1 --format=%s $sha).Trim()
    $neutral = ($subject -replace '(?i)streetcomplete', '' -replace '\s*\([^)]*#[0-9]+[^)]*\)\s*', '' -replace '#[0-9]+', '').Trim()
    $neutral = ($neutral -replace '\s+', ' ').TrimEnd('.', ' ')
    if ($neutral.Length -lt 8) {
        $neutral = "Apply upstream integration patch."
    }
    git commit -m "$neutral."
    if ($LASTEXITCODE -ne 0) {
        throw "Commit rejected by commit-msg hook. Message was: $neutral."
    }
}
Set-RecordedHead $upstreamTip
Ensure-IntegrationBranch
Write-Host "Recorded upstream head $upstreamTip. Commit cherry-picks on SCEE-mc when ready."