#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Fail-closed remote visibility check for pre-push.

Only the private origin and the public release remote are accepted. The upstream
repository and unknown remote names are always refused. The visibility is read
from GitHub so the pre-push hook can apply the matching ref policy.
#>
param(
    [string]$Remote = 'origin',
    [string]$Repository,
    [switch]$Quiet,
    [switch]$VisibilityOnly
)

$ErrorActionPreference = 'Stop'

function Fail([string]$message) {
    if (-not $Quiet) { Write-Host "remote-visibility: BLOCK: $message" }
    exit 1
}

if ($Remote -notin @('origin', 'public')) {
    Fail "remote '$Remote' is not a release remote"
}

if (-not $Repository) {
    $url = (& git remote get-url --push $Remote 2>$null)
    if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($url)) { Fail "$Remote push URL is missing or disabled" }
    if ($url -eq 'DISABLED') { Fail "$Remote push URL is disabled" }

    $repo = $null
    if ($url -match '^https://github\.com/([^/]+)/([^/]+?)(?:\.git)?/?$') {
        $repo = "$($Matches[1])/$($Matches[2])"
    } elseif ($url -match '^git@github\.com:([^/]+)/([^/]+?)(?:\.git)?$') {
        $repo = "$($Matches[1])/$($Matches[2])"
    } elseif ($url -match '^ssh://git@github\.com/([^/]+)/([^/]+?)(?:\.git)?/?$') {
        $repo = "$($Matches[1])/$($Matches[2])"
    }
    if (-not $repo) { Fail "$Remote is not a recognized GitHub URL" }
} else { $repo = $Repository }

if ($repo -eq 'HapeLee/legado-with-MD3') { Fail 'upstream is read-only' }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { Fail 'GitHub CLI is required to verify visibility' }

$private = (& gh api "repos/$repo" --jq '.private' 2>$null)
if ($LASTEXITCODE -ne 0) { Fail 'repository visibility could not be verified' }
$isPrivate = (($private | Select-Object -Last 1).Trim() -eq 'true')
$visibility = if ($isPrivate) { 'private' } else { 'public' }

if ($VisibilityOnly) {
    Write-Output $visibility
    exit 0
}
if (-not $Quiet) { Write-Host "remote-visibility: $Remote is $visibility" }
exit 0
