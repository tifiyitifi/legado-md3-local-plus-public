#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Local+ privacy gate.

Modes:
  (default)   staged diff and file names; falls back to tracked working diff
  -All        audit all tracked text files; path hits are warnings unless -Strict
  -Message    check a commit/merge message file
  -Pushed     check commits about to leave the machine
  -Range      range used with -Pushed
  -Strict     every path, data-file and private hit is a failure

Exit codes: 0 clean, 1 violation, 2 self-test/checker failure.
ASCII on purpose for Windows PowerShell 5.1 compatibility.
#>
param(
    [switch]$All,
    [switch]$Strict,
    [string]$Message,
    [switch]$Pushed,
    [string]$Range,
    [string]$Root = (Split-Path -Parent $PSScriptRoot)
)

$ErrorActionPreference = 'Stop'
try {
    [Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false)
} catch {
}

$Root = [System.IO.Path]::GetFullPath($Root)
$script:Failures = New-Object System.Collections.Generic.List[string]
$script:Warnings = New-Object System.Collections.Generic.List[string]
$script:DenyWords = @()
$script:DenySegments = @()
$script:AllowEntries = @()
$script:MachinePrefixes = @()

$script:SelfFiles = @(
    'scripts/privacy-gate.ps1',
    'scripts/privacy-gate.sh',
    'scripts/privacy-gate-selftest.ps1',
    'scripts/privacy-gate-selftest.sh',
    'scripts/privacy-gate-allow-list.txt',
    '.gitleaks.toml'
)

$script:StandInRoots = @(
    'C:\work', 'C:\tmp', 'C:\temp',
    'D:\work', 'D:\tmp', 'D:\videos',
    'E:\work', 'E:\vault'
)

$script:DataPattern = '(?i)(^|/)(\.localprivacy|\.ai_tmp|\.opencode|\.commandcode|\.workbuddy|\.debug-runs|userdata|dist|build|release)(/|$)|(^|/)(local\.properties|release\.properties|portable\.flag)$|\.(sqlite|db|wal|shm|journal)$'
$script:TextFilePattern = '\.(md|txt|json|ya?ml|ps1|psm1|sh|bat|cmd|py|gradle|kts|properties|xml|java|kt|toml|csv|html|css)$'
$script:GeneratedPattern = '(^|/)(build|dist|\.gradle|\.kotlin|generated)/|(^|/)baseline-prof\.txt$|(^|/)lint-baseline\.xml$|(^|/)package-lock\.json$|^app/src/main/assets/web/|^modules/web/'
$script:CameraPattern = '(?i)(^|[/\\])(IMG|DSC|DSCN|PXL|VID|MVIMG|Screenshot|mmexport)[_-]?[0-9]{3,}'
$script:CjkFilePattern = '[\u3400-\u4dbf\u4e00-\u9fff]{2,}[^\\/\s]*\.(txt|epub|mobi|azw3|pdf|cbz|cbr|mp4|mkv|avi|jpg|jpeg|png|webp)'
$script:CjkChapterPattern = '[\u3400-\u4dbf\u4e00-\u9fff]{2,}\s*\u7b2c\s*[0-9]+\s*[\u7ae0\u96c6\u5377\u8bdd]'
$script:PathRules = @('local machine path', 'local drive path', 'UNC path', 'home path', 'home path tilde')

function Add-Finding {
    param([string]$Rule, [string]$Origin, [switch]$Warning)
    $item = "$Origin : $Rule"
    if ($Warning) { $script:Warnings.Add($item) | Out-Null }
    else { $script:Failures.Add($item) | Out-Null }
}

function Get-AllowEntries {
    $entries = @()
    foreach ($relative in @('scripts/privacy-gate-allow-list.txt', '.localprivacy/allow-list.txt')) {
        $file = Join-Path $Root $relative
        if (-not (Test-Path -LiteralPath $file)) { continue }
        foreach ($line in Get-Content -LiteralPath $file -Encoding UTF8) {
            $text = $line.Trim()
            if (-not $text -or $text.StartsWith('#')) { continue }
            $index = $text.IndexOf('|')
            if ($index -lt 1) { continue }
            $path = $text.Substring(0, $index).Trim()
            $literal = $text.Substring($index + 1).Trim()
            if ($path -and $literal) {
                $entries += [pscustomobject]@{ Path = $path; Literal = $literal }
            }
        }
    }
    return $entries
}

function Remove-AllowedText {
    param([string]$Path, [string]$Text)
    foreach ($entry in $script:AllowEntries) {
        if ($Path -like $entry.Path) {
            $Text = $Text.Replace($entry.Literal, '')
        }
    }
    return $Text
}

function Get-DenyTerms {
    $file = Join-Path $Root '.localprivacy/deny-list.txt'
    if (-not (Test-Path -LiteralPath $file)) { return @() }
    $terms = @()
    foreach ($line in Get-Content -LiteralPath $file -Encoding UTF8) {
        $text = $line.Trim()
        if ($text.Length -eq 0 -or $text.StartsWith('#')) { continue }
        if ($text.Length -ge 3) { $terms += $text }
    }
    return $terms
}

function Get-MachinePrefixes {
    $prefixes = @()
    foreach ($candidate in @($env:USERPROFILE, $env:HOME)) {
        if (-not $candidate) { continue }
        $full = [System.IO.Path]::GetFullPath($candidate).TrimEnd([char[]]'\/')
        $leaf = Split-Path -Leaf $full
        if ($leaf -in @('%USERNAME%', 'USERNAME', 'u', 'user', 'me', 'someone', 'A', 'Some Name', '<user>')) { continue }
        if ($full.Length -ge 4) { $prefixes += $full }
    }
    $rootFull = [System.IO.Path]::GetFullPath($Root).TrimEnd([char[]]'\/')
    if ($rootFull.Length -ge 4) { $prefixes += $rootFull }
    return $prefixes
}

function Test-StandInPath {
    param([string]$Path)
    $norm = $Path.Replace('/', '\')
    foreach ($root in $script:StandInRoots) {
        if ($norm.Length -ge $root.Length -and
            $norm.Substring(0, $root.Length).Equals($root, [StringComparison]::OrdinalIgnoreCase) -and
            ($norm.Length -eq $root.Length -or $norm[$root.Length] -eq '\')) {
            return $true
        }
    }
    return $false
}

function Get-Rules {
    param([string]$Text, [string]$Path = 'line')

    $rules = New-Object System.Collections.Generic.List[string]
    if ([string]::IsNullOrWhiteSpace($Text)) { return $rules }
    $Text = Remove-AllowedText -Path $Path -Text $Text

    foreach ($prefix in $script:MachinePrefixes) {
        if ($prefix -and $Text.IndexOf($prefix, [StringComparison]::OrdinalIgnoreCase) -ge 0) {
            $rules.Add('local machine path') | Out-Null
            break
        }
    }

    foreach ($match in [regex]::Matches($Text, '(?<![A-Za-z0-9_])[A-Za-z]:[\\/][^\s"''`<>|]*')) {
        if (-not (Test-StandInPath $match.Value)) {
            $rules.Add('local drive path') | Out-Null
        }
    }

    if ($Text -match '\\\\[A-Za-z0-9._$-]{2,}[\\/][A-Za-z0-9._$-]+') {
        $rules.Add('UNC path') | Out-Null
    }
    if ($Text -match '(^|[\s"''`(])/(home|Users)/') {
        $rules.Add('home path') | Out-Null
    }
    if ($Text -match '(^|[\s"''`(])~/') {
        $rules.Add('home path tilde') | Out-Null
    }

    $patterns = [ordered]@{
        'GitHub token' = '(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})'
        'AWS access key' = '(?:AKIA|ASIA)[0-9A-Z]{16}'
        'Google API key' = 'AIza[0-9A-Za-z_-]{30,}'
        'Slack token' = 'xox[baprs]-[A-Za-z0-9-]{10,}'
        'GitLab token' = 'glpat-[A-Za-z0-9_-]{20,}'
        'API secret key' = 'sk-[A-Za-z0-9_-]{16,}'
        'JWT' = 'eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}'
        'private key' = '-{5}BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-{5}'
        'credential URL' = '[A-Za-z][A-Za-z0-9+.-]*://[^/\s:@]+:[^/\s@]+@'
        'phone number' = '(?<![0-9])1[3-9][0-9]{9}(?![0-9])'
        'adb device serial' = '(?m)^[A-Za-z0-9]{8,20}[ \t]+device[ \t]*$'
    }
    foreach ($entry in $patterns.GetEnumerator()) {
        if ($Text -match $entry.Value) { $rules.Add($entry.Key) | Out-Null }
    }

    foreach ($match in [regex]::Matches($Text, '(?i)(?:storePassword|keyPassword)\s*=\s*["'']([^"'']{4,})["'']')) {
        if ($match.Groups[1].Value -ne 'android') { $rules.Add('signing password') | Out-Null }
    }

    foreach ($match in [regex]::Matches($Text, '(?i)applicationId\s*=\s*["'']([^"'']+)["'']')) {
        if ($match.Groups[1].Value -ne 'io.legato.localplus') {
            $rules.Add('unexpected applicationId') | Out-Null
        }
    }
    foreach ($match in [regex]::Matches($Text, '(?i)applicationIdSuffix\s*=\s*["'']([^"'']+)["'']')) {
        if ($match.Groups[1].Value -ne '.debug') {
            $rules.Add('unexpected applicationIdSuffix') | Out-Null
        }
    }

    foreach ($match in [regex]::Matches($Text, '(?i)BUILD_HOST_HASH\s*=\s*["'']([^"'']+)["'']')) {
        if ($match.Groups[1].Value -notmatch '^(?:unset|local|ci-[A-Za-z0-9._-]+|[0-9a-f]{8,64})$') {
            $rules.Add('raw build host value') | Out-Null
        }
    }

    foreach ($term in $script:DenyWords) {
        if ($term -and $Text.IndexOf($term, [StringComparison]::OrdinalIgnoreCase) -ge 0) {
            $rules.Add('local deny term') | Out-Null
        }
    }
    foreach ($segment in $script:DenySegments) {
        $pattern = '(?i)(^|[\\/"''])' + [regex]::Escape($segment) + '([\\/"'']|$)'
        if ($Text -match $pattern) { $rules.Add('local deny path term') | Out-Null }
    }

    return $rules
}

function Get-FilenameRules {
    param([string]$Name)
    $rules = New-Object System.Collections.Generic.List[string]
    foreach ($rule in @(Get-Rules -Text $Name -Path $Name)) { $rules.Add($rule) | Out-Null }
    if ($Name -match $script:DataPattern) { $rules.Add('local data file') | Out-Null }
    if ($Name -match $script:CameraPattern) { $rules.Add('camera filename') | Out-Null }
    if ($Name -match $script:CjkFilePattern) { $rules.Add('localized filename') | Out-Null }
    if ($Name -match $script:CjkChapterPattern) { $rules.Add('real title and chapter') | Out-Null }
    if ($Name -match '(?i)\.(?:jks|keystore|p12|pfx)$' -and
        $Name.Replace('\', '/') -ne 'keystore/debug.keystore') {
        $rules.Add('release/signing keystore') | Out-Null
    }
    return $rules
}

function Test-ProsePath {
    param([string]$Path)
    $normalized = $Path.Replace('\', '/')
    return ($normalized -match '^(CHANGELOG\.md|AGENTS[^/]*\.md|README[^/]*\.md|docs/|.*\.(md|txt)$)')
}

function Test-TextBlock {
    param(
        [string]$Text,
        [string]$Origin,
        [string]$Path = 'line',
        [switch]$AddedOnly,
        [switch]$TrackPaths,
        [switch]$WholeFile,
        [switch]$LegacyPathWarning
    )

    if ($WholeFile) {
        $rules = New-Object System.Collections.Generic.List[string]
        foreach ($rule in @(Get-Rules -Text $Text -Path $Path)) { $rules.Add($rule) | Out-Null }
        if (Test-ProsePath $Path) {
            if ($Text -match $script:CameraPattern) { $rules.Add('camera filename') | Out-Null }
            if ($Text -match $script:CjkFilePattern) { $rules.Add('localized filename') | Out-Null }
            if ($Text -match $script:CjkChapterPattern) { $rules.Add('real title and chapter') | Out-Null }
        }
        foreach ($rule in $rules) {
            $isPathRule = $script:PathRules -contains $rule
            $isAuditRule = $rule -in @('camera filename', 'localized filename', 'real title and chapter')
            Add-Finding $rule $Origin -Warning:($LegacyPathWarning -and ($isPathRule -or $isAuditRule))
        }
        return
    }

    $lineNo = 0
    $currentPath = $Path
    foreach ($line in ($Text -split "`r?`n")) {
        $lineNo++
        if ($TrackPaths -and $line -match '^\+\+\+ b/(.+)$') {
            $currentPath = $Matches[1]
            continue
        }
        if ($AddedOnly) {
            if ($line.StartsWith('+++') -or $line.StartsWith('---')) { continue }
            if (-not $line.StartsWith('+')) { continue }
            $body = $line.Substring(1)
        } else {
            $body = $line
        }

        $rules = New-Object System.Collections.Generic.List[string]
        foreach ($rule in @(Get-Rules -Text $body -Path $currentPath)) { $rules.Add($rule) | Out-Null }

        if (Test-ProsePath $currentPath) {
            if ($body -match $script:CameraPattern) { $rules.Add('camera filename') | Out-Null }
            if ($body -match $script:CjkFilePattern) { $rules.Add('localized filename') | Out-Null }
            if ($body -match $script:CjkChapterPattern) { $rules.Add('real title and chapter') | Out-Null }
        }

        foreach ($rule in $rules) {
            $isPathRule = $script:PathRules -contains $rule
            Add-Finding $rule "$Origin`:$lineNo" -Warning:($LegacyPathWarning -and $isPathRule)
        }
    }
}

function Test-FileName {
    param([string]$Name, [string]$Origin, [switch]$Warning)
    foreach ($rule in @(Get-FilenameRules $Name)) {
        Add-Finding $rule "$Origin : filename" -Warning:$Warning
    }
}

function Invoke-Git {
    param([string[]]$GitArgs)
    return (& git -c core.quotepath=false @GitArgs 2>$null)
}

function Invoke-SelfTest {
    $savedWords = $script:DenyWords
    $savedSegments = $script:DenySegments
    $savedAllow = $script:AllowEntries
    $savedPrefixes = $script:MachinePrefixes
    try {
        $script:DenyWords = @('selftest-private-term')
        $script:DenySegments = @('private-checkout')
        $script:AllowEntries = @()
        $script:MachinePrefixes = @()

        $cases = @(
            @{ text = 'plain public code'; bad = $false },
            @{ text = 'D:\work\sample.apk'; bad = $false },
            @{ text = ('D:' + '\private\sample.apk'); bad = $true },
            @{ text = ('\\' + 'server\share\x'); bad = $true },
            @{ text = ('\\' + 'r\n'); bad = $false },
            @{ text = ('gh' + 'p_' + ('A' * 36)); bad = $true },
            @{ text = ('-----BEGIN ' + 'PRIVATE KEY-----'); bad = $true },
            @{ text = ('http://' + 'user:pass@host/x'); bad = $true },
            @{ text = ('1' + '3800000000'); bad = $true },
            @{ text = 'applicationId = "io.legado.' + 'kazusa"'; bad = $true },
            @{ text = 'applicationId = "io.legato.localplus"'; bad = $false },
            @{ text = 'BUILD_HOST_HASH = "0123456789abcdef"'; bad = $false },
            @{ text = 'BUILD_HOST_HASH = "workstation-name"'; bad = $true },
            @{ text = 'path = "\\private-checkout\\x"'; bad = $true },
            @{ text = 'workFolder = "safe"'; bad = $false }
        )
        foreach ($case in $cases) {
            $rules = @(Get-Rules -Text $case.text -Path 'line')
            $bad = $rules.Count -gt 0
            if ($bad -ne $case.bad) {
                Write-Host "privacy-gate: SELF-TEST FAILED: $($case.text)"
                exit 2
            }
        }

        $fileCases = @(
            @{ name = '.localprivacy/deny-list.txt'; bad = $true },
            @{ name = 'IMG_20240101_120000.jpg'; bad = $true },
            @{ name = ('release' + '.jks'); bad = $true },
            @{ name = 'keystore/debug.keystore'; bad = $false }
        )
        foreach ($case in $fileCases) {
            $rules = @(Get-FilenameRules $case.name)
            $bad = $rules.Count -gt 0
            if ($bad -ne $case.bad) {
                Write-Host "privacy-gate: SELF-TEST FAILED: filename $($case.name)"
                exit 2
            }
        }

        $cjkName = [string][char]0x67D0 + [string][char]0x4E66 + [string][char]0x540D + '.txt'
        if (@(Get-FilenameRules $cjkName).Count -eq 0) {
            Write-Host 'privacy-gate: SELF-TEST FAILED: localized filename'
            exit 2
        }

        $script:AllowEntries = @([pscustomobject]@{
            Path = 'README.md'
            Literal = 'https://github.com/tifiyitifi/legado-md3-local-plus-public'
        })
        $script:DenyWords = @('tifiyitifi')
        $allowed = @(Get-Rules -Text 'https://github.com/tifiyitifi/legado-md3-local-plus-public/releases' -Path 'README.md')
        $notAllowed = @(Get-Rules -Text 'https://github.com/tifiyitifi/legado-md3-local-plus-public/releases' -Path 'other.md')
        if ($allowed.Count -ne 0 -or $notAllowed.Count -eq 0) {
            Write-Host 'privacy-gate: SELF-TEST FAILED: allow list'
            exit 2
        }
    } finally {
        $script:DenyWords = $savedWords
        $script:DenySegments = $savedSegments
        $script:AllowEntries = $savedAllow
        $script:MachinePrefixes = $savedPrefixes
    }
}

Invoke-SelfTest

$script:AllowEntries = @(Get-AllowEntries)
foreach ($term in @(Get-DenyTerms)) {
    if ($term -match '^[\\/](.+?)[\\/]$') {
        $script:DenySegments += $Matches[1]
    } else {
        $script:DenyWords += $term
    }
}
$script:MachinePrefixes = @(Get-MachinePrefixes)

Push-Location $Root
try {
    if ((Invoke-Git @('rev-parse', '--is-inside-work-tree')) -ne 'true') {
        Write-Host 'privacy-gate: not a git work tree'
        exit 2
    }

    $excludeArgs = @($script:SelfFiles | ForEach-Object { ":(exclude)$_" })

    if ($All) {
        $files = @(Invoke-Git @('ls-files'))
        foreach ($file in $files) {
            if ($script:SelfFiles -contains $file) { continue }
            Test-FileName $file $file -Warning:(-not $Strict)
            if ($file -notmatch $script:TextFilePattern) { continue }
            if ($file -match $script:GeneratedPattern) { continue }
            $full = Join-Path $Root $file
            if (-not (Test-Path -LiteralPath $full)) { continue }
            try {
                $content = Get-Content -LiteralPath $full -Raw -Encoding UTF8
            } catch {
                $script:Warnings.Add("unreadable text file: $file") | Out-Null
                continue
            }
            Test-TextBlock $content $file -Path $file -WholeFile -LegacyPathWarning:(-not $Strict)
        }
    } elseif ($Message) {
        $messageFile = $Message
        if (-not (Test-Path -LiteralPath $messageFile)) {
            $gitPath = Invoke-Git @('rev-parse', '--git-path', 'COMMIT_EDITMSG')
            if ($gitPath) { $messageFile = Join-Path $Root $gitPath }
        }
        if (Test-Path -LiteralPath $messageFile) {
            Test-TextBlock (Get-Content -LiteralPath $messageFile -Raw -Encoding UTF8) 'message' -Path 'message'
        }
    } elseif ($Pushed) {
        $r = $Range
        if (-not $r) {
            $base = Invoke-Git @('merge-base', 'HEAD', 'upstream/main')
            if (-not $base) { $base = Invoke-Git @('merge-base', 'HEAD', 'origin/main') }
            if (-not $base) {
                $base = (Invoke-Git @('rev-list', '--max-parents=0', 'HEAD') | Select-Object -Last 1)
            }
            $r = "$base..HEAD"
        }
        $diff = (Invoke-Git (@('log', '-p', '-U0', '--format=', '--root', $r, '--', '.') + $excludeArgs)) -join "`n"
        Test-TextBlock $diff "pushed:$r" -AddedOnly -TrackPaths
        $names = @(Invoke-Git (@('log', '--name-only', '--format=', '--diff-filter=ACMR', $r, '--', '.') + $excludeArgs) |
            Where-Object { $_ -and -not $_.StartsWith(' ') })
        foreach ($name in $names) { Test-FileName $name "pushed:$r" }
        Test-TextBlock ((Invoke-Git @('log', '--format=%B', $r)) -join "`n") "pushed-message:$r" -Path 'message'
        foreach ($line in @(Invoke-Git @('log', '--numstat', '--format=', $r))) {
            if ($line -match '^-\t-\t(.+)$') {
                $script:Warnings.Add("binary file not scanned: $($Matches[1])") | Out-Null
            }
        }
    } else {
        $diff = (Invoke-Git (@('diff', '--cached', '--unified=0', '--', '.') + $excludeArgs)) -join "`n"
        $names = @(Invoke-Git (@('diff', '--cached', '--name-only', '--diff-filter=ACMR', '--', '.') + $excludeArgs))
        if ([string]::IsNullOrWhiteSpace($diff) -and $names.Count -eq 0) {
            $diff = (Invoke-Git (@('diff', '--unified=0', '--', '.') + $excludeArgs)) -join "`n"
            $names = @(Invoke-Git (@('diff', '--name-only', '--diff-filter=ACMR', '--', '.') + $excludeArgs))
        }
        Test-TextBlock $diff 'staged' -AddedOnly -TrackPaths
        foreach ($name in $names) { Test-FileName $name 'staged' }
        foreach ($line in @(Invoke-Git @('diff', '--cached', '--numstat', '--', '.'))) {
            if ($line -match '^-\t-\t(.+)$') {
                $script:Warnings.Add("binary file not scanned: $($Matches[1])") | Out-Null
            }
        }
    }

    foreach ($warning in $script:Warnings) { Write-Host "WARN: $warning" }
    if ($script:Failures.Count -gt 0) {
        Write-Host "privacy-gate: FAIL ($($script:Failures.Count))"
        foreach ($failure in $script:Failures) { Write-Host "  $failure" }
        exit 1
    }
    Write-Host 'privacy-gate: clean'
    exit 0
} finally {
    Pop-Location
}
