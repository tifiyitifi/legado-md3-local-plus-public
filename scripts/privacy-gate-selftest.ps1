#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Self-contained privacy-gate tests. Creates a temporary git repository and never
touches the real clone or its index. Exit 0 pass, 1 fixture failure, 2 setup error.
#>
param([string]$GatePath = (Join-Path $PSScriptRoot 'privacy-gate.ps1'))

$ErrorActionPreference = 'Stop'
$tmp = Join-Path ([System.IO.Path]::GetTempPath()) ('legado-privacy-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmp | Out-Null

function Invoke-Gate {
    param([string[]]$GateArgs)
    & pwsh -NoProfile -File (Join-Path $tmp 'scripts/privacy-gate.ps1') @GateArgs *> $null
    return $LASTEXITCODE
}

function Assert-Exit {
    param([int]$Actual, [int]$Expected, [string]$Name)
    if ($Actual -ne $Expected) { throw "$Name failed: expected $Expected, got $Actual" }
    Write-Host "PASS: $Name"
}

Push-Location $tmp
try {
    New-Item -ItemType Directory -Path 'scripts' | Out-Null
    New-Item -ItemType Directory -Path '.localprivacy' | Out-Null
    New-Item -ItemType Directory -Path 'keystore' | Out-Null
    Copy-Item -LiteralPath $GatePath -Destination 'scripts/privacy-gate.ps1'
    Set-Content -LiteralPath '.localprivacy/deny-list.txt' -Value @(
        'selftest-private-term',
        'tifiyitifi',
        ('\' + 'private-checkout' + '\')
    ) -Encoding UTF8
    Set-Content -LiteralPath 'scripts/privacy-gate-allow-list.txt' -Value (
        'README.md|https://github.com/tifiyitifi/legado-md3-local-plus-public'
    ) -Encoding UTF8
    git init -q
    git config user.name 'Privacy Selftest'
    git config user.email 'selftest@example.invalid'

    Set-Content -LiteralPath 'clean.txt' -Value @(
        'public code',
        'applicationId = "io.legato.localplus"',
        'path = "D:\work\sample.apk"'
    ) -Encoding ASCII
    git add clean.txt
    Assert-Exit (Invoke-Gate @()) 0 'clean staged content'

    $bad = @(
        'applicationId = "io.legato.' + 'kazusa"',
        ('token = "gh' + 'p_' + ('A' * 36) + '"'),
        ('path = "D:' + '\private\sample.apk"'),
        ('phone = "1' + '3800000000"'),
        ('-----BEGIN ' + 'PRIVATE KEY-----')
    ) -join "`n"
    Set-Content -LiteralPath 'bad.txt' -Value $bad -Encoding ASCII
    git add bad.txt
    Assert-Exit (Invoke-Gate @()) 1 'private staged content'

    git reset -q
    Remove-Item -LiteralPath 'bad.txt' -Force
    $mixed = @(
        'storePassword = "android"',
        'keyPassword = "RealSecret123"',
        'applicationId = "io.legato.localplus"',
        ('applicationId = "io.legado.' + 'kazusa"'),
        'BUILD_HOST_HASH = "0123456789abcdef"',
        'BUILD_HOST_HASH = "workstation-name"'
    ) -join "`n"
    Set-Content -LiteralPath 'mixed.txt' -Value $mixed -Encoding ASCII
    git add mixed.txt
    Assert-Exit (Invoke-Gate @()) 1 'mixed allowed and forbidden values'

    git reset -q
    Remove-Item -LiteralPath 'mixed.txt' -Force
    New-Item -ItemType File -Path 'release.jks' | Out-Null
    git add release.jks
    Assert-Exit (Invoke-Gate @()) 1 'release keystore filename'

    git reset -q
    Remove-Item -LiteralPath 'release.jks' -Force
    New-Item -ItemType File -Path 'keystore/debug.keystore' | Out-Null
    git add keystore/debug.keystore
    Assert-Exit (Invoke-Gate @()) 0 'debug keystore allowlist'

    git reset -q
    Remove-Item -LiteralPath 'keystore/debug.keystore' -Force

    $cjkName = [string][char]0x67D0 + [string][char]0x4E66 + [string][char]0x540D + '.txt'
    Set-Content -LiteralPath $cjkName -Value 'hello' -Encoding UTF8
    git add -- $cjkName
    Assert-Exit (Invoke-Gate @()) 1 'localized filename'
    git reset -q
    Remove-Item -LiteralPath $cjkName -Force

    New-Item -ItemType File -Path 'IMG_20240101_120000.jpg' | Out-Null
    git add 'IMG_20240101_120000.jpg'
    Assert-Exit (Invoke-Gate @()) 1 'camera filename'
    git reset -q
    Remove-Item -LiteralPath 'IMG_20240101_120000.jpg' -Force

    New-Item -ItemType File -Path '.localprivacy/secret.txt' | Out-Null
    git add -f '.localprivacy/secret.txt'
    Assert-Exit (Invoke-Gate @()) 1 'local data file'
    git reset -q
    Remove-Item -LiteralPath '.localprivacy/secret.txt' -Force

    Set-Content -LiteralPath 'README.md' -Value (
        'https://github.com/tifiyitifi/legado-md3-local-plus-public/releases'
    ) -Encoding ASCII
    git add 'README.md'
    Assert-Exit (Invoke-Gate @()) 0 'allow-listed public URL'
    git reset -q
    Set-Content -LiteralPath 'other.md' -Value (
        'https://github.com/tifiyitifi/legado-md3-local-plus-public/releases'
    ) -Encoding ASCII
    git add 'other.md'
    Assert-Exit (Invoke-Gate @()) 1 'public URL outside allow list'
    git reset -q
    Remove-Item -LiteralPath 'README.md', 'other.md' -Force

    $privateSegment = 'private' + '-checkout'
    Set-Content -LiteralPath 'segment.txt' -Value ('path = "\\' + $privateSegment + '\\x"') -Encoding ASCII
    git add 'segment.txt'
    Assert-Exit (Invoke-Gate @()) 1 'private path segment'
    git reset -q
    Set-Content -LiteralPath 'segment.txt' -Value 'workFolder = "safe"' -Encoding ASCII
    git add 'segment.txt'
    Assert-Exit (Invoke-Gate @()) 0 'path segment does not match longer word'
    git reset -q
    Remove-Item -LiteralPath 'segment.txt' -Force

    Set-Content -LiteralPath '.git/COMMIT_EDITMSG' -Value 'commit selftest-private-term' -Encoding ASCII
    Assert-Exit (Invoke-Gate @('-Message', '.git/COMMIT_EDITMSG')) 1 'commit message deny term'

    git add clean.txt
    git commit -q -m 'clean baseline'
    Set-Content -LiteralPath 'pushed.txt' -Value ('selftest-private-term') -Encoding ASCII
    git add pushed.txt
    git commit -q --no-verify -m 'bad pushed commit'
    Assert-Exit (Invoke-Gate @('-Pushed', '-Range', 'HEAD~1..HEAD')) 1 'pushed range backstop'

    Set-Content -LiteralPath 'leak.txt' -Value 'selftest-private-term' -Encoding ASCII
    git add 'leak.txt'
    git commit -q --no-verify -m 'add leak'
    Remove-Item -LiteralPath 'leak.txt' -Force
    git add -A
    git commit -q --no-verify -m 'remove leak'
    Assert-Exit (Invoke-Gate @('-Pushed', '-Range', 'HEAD~2..HEAD')) 1 'add-then-remove history'

    Write-Host 'privacy-gate PowerShell self-test: PASS'
    exit 0
} catch {
    Write-Host "privacy-gate PowerShell self-test: FAIL: $($_.Exception.Message)"
    exit 1
} finally {
    Pop-Location
    Remove-Item -LiteralPath $tmp -Recurse -Force -ErrorAction SilentlyContinue
}
