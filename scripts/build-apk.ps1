#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Build signed Local+ release APKs (core/comic x arm64-v8a/armeabi-v7a/universal),
verify each APK, and stage a release directory with checksums and a manifest.

Behavior follows the upstream official release flow:
  - 18PlusList.txt is cleared inside the APK (source file is restored afterwards)
  - versionName/versionCode come from localplus-version.properties when present

Signing is read from RELEASE_* environment variables or an untracked
release.properties file. Nothing is published; output stays under dist/.
#>
param(
    [ValidateSet('release', 'noR8')]
    [string]$Mode = 'release',
    [ValidateSet('core', 'comic', 'all')]
    [string]$Product = 'all',
    [ValidateSet('all', 'arm64-v8a', 'armeabi-v7a', 'universal')]
    [string]$Abi = 'all',
    [string]$Version,
    [string]$OutDir,
    [string]$SigningProperties,
    [string]$ExpectedCertSha256,
    [switch]$Keep18PlusList,
    [switch]$Offline,
    [switch]$VerifyOnly,
    [switch]$DryRun,
    [int]$MaxWorkers = 0,
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$SdkRoot = $env:ANDROID_HOME,
    [string]$GradleHome = $env:GRADLE_USER_HOME,
    [string]$Root = (Split-Path -Parent $PSScriptRoot)
)

$ErrorActionPreference = 'Stop'
$Root = [System.IO.Path]::GetFullPath($Root)
$debugFingerprint = '55476A8D79A2F13FED7CA5A472AA32FECD874634244120649752D3EB6818133C'
$buildTools = '37.0.0'
$allProducts = @('core', 'comic')
$allAbis = @('arm64-v8a', 'armeabi-v7a', 'universal')

function Fail([string]$message) {
    throw $message
}

function Read-Properties([string]$Path) {
    $map = @{}
    if (-not (Test-Path -LiteralPath $Path)) { return $map }
    foreach ($line in Get-Content -LiteralPath $Path -Encoding UTF8) {
        $text = $line.Trim()
        if (-not $text -or $text.StartsWith('#') -or $text.StartsWith('!')) { continue }
        $index = $text.IndexOf('=')
        if ($index -lt 1) { continue }
        $map[$text.Substring(0, $index).Trim()] = $text.Substring($index + 1).Trim()
    }
    return $map
}

function Resolve-PathFrom([string]$Base, [string]$Path) {
    if ([System.IO.Path]::IsPathRooted($Path)) { return [System.IO.Path]::GetFullPath($Path) }
    return [System.IO.Path]::GetFullPath((Join-Path $Base $Path))
}

function Get-SigningConfig {
    $propertiesPath = $null
    if ($SigningProperties) {
        $propertiesPath = Resolve-PathFrom $Root $SigningProperties
        if (-not (Test-Path -LiteralPath $propertiesPath)) { Fail "signing properties not found: $propertiesPath" }
    } elseif (Test-Path -LiteralPath (Join-Path $Root 'release.properties')) {
        $propertiesPath = Join-Path $Root 'release.properties'
    }

    $values = @{}
    if ($propertiesPath) {
        $fileValues = Read-Properties $propertiesPath
        foreach ($key in $fileValues.Keys) { $values[$key] = $fileValues[$key] }
    }
    foreach ($key in @('RELEASE_STORE_FILE', 'RELEASE_STORE_PASSWORD', 'RELEASE_KEY_ALIAS', 'RELEASE_KEY_PASSWORD')) {
        $envValue = [Environment]::GetEnvironmentVariable($key)
        if ($envValue) { $values[$key] = $envValue }
    }

    $missing = @('RELEASE_STORE_FILE', 'RELEASE_STORE_PASSWORD', 'RELEASE_KEY_ALIAS', 'RELEASE_KEY_PASSWORD') |
        Where-Object { -not $values[$_] }
    if ($missing.Count -gt 0) {
        Fail ("release signing is required; missing {0}. Set RELEASE_* environment variables or create an untracked release.properties." -f ($missing -join ', '))
    }

    $baseDir = if ($propertiesPath) { Split-Path -Parent $propertiesPath } else { $Root }
    $storeFile = Resolve-PathFrom $baseDir $values['RELEASE_STORE_FILE']
    if (-not (Test-Path -LiteralPath $storeFile)) { Fail "release keystore not found: $storeFile" }

    $expected = if ($ExpectedCertSha256) { $ExpectedCertSha256 } else { $values['EXPECTED_CERT_SHA256'] }
    if ($expected) { $expected = $expected.Replace(':', '').ToUpperInvariant() }

    return [pscustomobject]@{
        StoreFile     = $storeFile
        StorePassword = $values['RELEASE_STORE_PASSWORD']
        KeyAlias      = $values['RELEASE_KEY_ALIAS']
        KeyPassword   = $values['RELEASE_KEY_PASSWORD']
        ExpectedCert  = $expected
        Properties    = $propertiesPath
    }
}

function Get-ApkBadging([string]$ApkPath, [string]$Aapt) {
    $output = (& $Aapt dump badging $ApkPath 2>&1) -join "`n"
    if ($LASTEXITCODE -ne 0) { Fail "aapt could not read $ApkPath" }
    return $output
}

function Get-ApkCert([string]$ApkPath, [string]$ApkSigner) {
    $output = (& $ApkSigner verify --print-certs $ApkPath 2>&1) -join "`n"
    if ($LASTEXITCODE -ne 0) { Fail "APK signature verification failed: $ApkPath" }
    if ($output -notmatch 'SHA-256 digest:\s*([0-9A-Fa-f:]+)') { Fail "no certificate digest in $ApkPath" }
    return $Matches[1].Replace(':', '').ToUpperInvariant()
}

function Get-ApkLibAbis([string]$ApkPath) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [System.IO.Compression.ZipFile]::OpenRead($ApkPath)
    try {
        $abis = @()
        foreach ($entry in $zip.Entries) {
            if ($entry.FullName -match '^lib/([^/]+)/') { $abis += $Matches[1] }
        }
        return @($abis | Sort-Object -Unique)
    } finally {
        $zip.Dispose()
    }
}

function Get-ApkAssetText([string]$ApkPath, [string]$EntryName) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [System.IO.Compression.ZipFile]::OpenRead($ApkPath)
    try {
        $entry = $zip.GetEntry($EntryName)
        if (-not $entry) { return $null }
        $reader = New-Object System.IO.StreamReader($entry.Open())
        try { return $reader.ReadToEnd() } finally { $reader.Dispose() }
    } finally {
        $zip.Dispose()
    }
}

if (-not $JavaHome) { Fail 'JAVA_HOME/JDK 21 is required' }
if (-not $SdkRoot) { $SdkRoot = $env:ANDROID_SDK_ROOT }
if (-not $SdkRoot) {
    $local = Join-Path $Root 'local.properties'
    if (Test-Path -LiteralPath $local) {
        $line = Get-Content -LiteralPath $local | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($line) { $SdkRoot = $line.Substring(8).Replace('\\:', ':').Replace('\\\\', '\') }
    }
}
if (-not $SdkRoot) { Fail 'Android SDK path is required' }
if (-not $GradleHome) {
    $GradleHome = Join-Path (Split-Path -Parent $Root) '.gradle-home'
}
if ([System.IO.Path]::GetPathRoot($Root) -ne [System.IO.Path]::GetPathRoot($GradleHome)) {
    Fail 'GRADLE_USER_HOME and the project must be on the same drive (KSP requirement)'
}

$aapt = Join-Path $SdkRoot "build-tools/$buildTools/aapt.exe"
$apksigner = Join-Path $SdkRoot "build-tools/$buildTools/apksigner.bat"
$keytool = Join-Path $JavaHome 'bin/keytool.exe'
foreach ($tool in @($aapt, $apksigner, $keytool)) {
    if (-not (Test-Path -LiteralPath $tool)) { Fail "required tool not found: $tool" }
}

$products = if ($Product -eq 'all') { $allProducts } else { @($Product) }
$abis = if ($Abi -eq 'all') { $allAbis } else { @($Abi) }
$buildTypeSuffix = if ($Mode -eq 'noR8') { '-noR8' } else { '' }
$buildTypeTask = if ($Mode -eq 'release') { 'Release' } else { 'NoR8' }
$taskList = @($products | ForEach-Object {
    ':app:assembleApp' + $_.Substring(0, 1).ToUpper() + $_.Substring(1) + $buildTypeTask
})

# Version comes from the committed stamp. Without one, fall back to the private
# commit count exactly like localplus.gradle does.
$upstreamProperties = Read-Properties (Join-Path $Root 'app/version.properties')
$upstreamMajor = [int]$upstreamProperties['VERSION_MAJOR']
$upstreamMinor = [int]$upstreamProperties['VERSION_MINOR']
$upstreamPatch = [int]$upstreamProperties['VERSION_PATCH']
$upstreamVersion = "$upstreamMajor.$upstreamMinor.$upstreamPatch"
$expectedLocalMinor = $upstreamMinor + 1
$stampPath = Join-Path $Root 'localplus-version.properties'
$stamp = Read-Properties $stampPath
$releaseN = $null
if ($stamp['VERSION_NAME']) {
    $baseVersion = $stamp['VERSION_NAME']
    $expectedCode = [int]$stamp['VERSION_CODE']
    if ($stamp['RELEASE_N']) { $releaseN = [int]$stamp['RELEASE_N'] }
} else {
    if ($Mode -in @('release', 'noR8')) {
        Fail "release builds require localplus-version.properties (run scripts/write-version-stamp.ps1)"
    }
    $commitCount = [int]((& git -C $Root rev-list --count HEAD).Trim())
    $baseVersion = "$upstreamMajor.$expectedLocalMinor.0-dev.$commitCount-upstream-$upstreamVersion"
    $expectedCode = 10000 + $commitCount
    $releaseN = $commitCount
}
if ($Version -and $Version -ne $baseVersion) {
    if ($VerifyOnly) {
        $baseVersion = $Version
        if ($Version -match '-dev\.([0-9]+)-upstream-\d+\.\d+\.\d+$') {
            $releaseN = [int]$Matches[1]
            $expectedCode = 10000 + $releaseN
        } elseif ($stamp['RELEASE_N']) {
            $releaseN = [int]$stamp['RELEASE_N']
            $expectedCode = [int]$stamp['VERSION_CODE']
        } else {
            Fail "-Version $Version cannot be verified without a release stamp"
        }
    } else {
        Fail "-Version $Version does not match the source version $baseVersion"
    }
}
$variantVersion = $baseVersion + $buildTypeSuffix
if ($baseVersion -match '^(\d+)\.(\d+)\.(\d+)-upstream-(\d+\.\d+\.\d+)$') {
    if ([int]$Matches[1] -ne $upstreamMajor -or [int]$Matches[2] -ne $expectedLocalMinor) {
        Fail "versionName local version must be $upstreamMajor.$expectedLocalMinor.<patch> for upstream $upstreamVersion"
    }
    if ($Matches[4] -ne $upstreamVersion) {
        Fail "versionName upstream $($Matches[4]) does not match app/version.properties $upstreamVersion"
    }
    if ($null -eq $releaseN) { $releaseN = $expectedCode - 10000 }
    if ($releaseN -lt 1) { Fail "release stamp has no positive RELEASE_N" }
    if ($expectedCode -ne 10000 + $releaseN) {
        Fail "versionCode $expectedCode does not match RELEASE_N=$releaseN in $baseVersion"
    }
} elseif ($baseVersion -match '^(\d+)\.(\d+)\.(\d+)-dev\.([0-9]+)-upstream-(\d+\.\d+\.\d+)$') {
    if ([int]$Matches[1] -ne $upstreamMajor -or [int]$Matches[2] -ne $expectedLocalMinor) {
        Fail "versionName local version must be $upstreamMajor.$expectedLocalMinor.<patch> for upstream $upstreamVersion"
    }
    if ($Matches[5] -ne $upstreamVersion) {
        Fail "versionName upstream $($Matches[5]) does not match app/version.properties $upstreamVersion"
    }
    $releaseN = [int]$Matches[4]
    if ($expectedCode -ne 10000 + $releaseN) { Fail "versionCode $expectedCode does not match $baseVersion" }
} else {
    Fail "unexpected version name: $baseVersion"
}

$signing = $null
$signingError = $null
try {
    $signing = Get-SigningConfig
} catch {
    if (-not $DryRun -and -not $VerifyOnly) { throw }
    $signingError = $_.Exception.Message
}
if ($signing -and $signing.ExpectedCert -and $signing.ExpectedCert -eq $debugFingerprint) {
    Fail 'the expected release certificate is the debug certificate'
}

$env:JAVA_HOME = $JavaHome
$env:ANDROID_HOME = $SdkRoot
$env:ANDROID_SDK_ROOT = $SdkRoot
$env:GRADLE_USER_HOME = $GradleHome
$env:PATH = "$JavaHome\bin;$env:PATH"
$env:BUILD_TIME_UTC = [DateTime]::UtcNow.ToString('o')
$sha = [System.Security.Cryptography.SHA256]::Create()
try {
    $hostBytes = [System.Text.Encoding]::UTF8.GetBytes("$env:COMPUTERNAME|legado-md3-local-plus")
    $env:BUILD_HOST_HASH = ([BitConverter]::ToString($sha.ComputeHash($hostBytes)) -replace '-', '').Substring(0, 16).ToLowerInvariant()
} finally { $sha.Dispose() }
$env:GIT_BRANCH = (& git -C $Root rev-parse --abbrev-ref HEAD).Trim()

if ($signing) {
    $env:ORG_GRADLE_PROJECT_RELEASE_STORE_FILE = $signing.StoreFile
    $env:ORG_GRADLE_PROJECT_RELEASE_STORE_PASSWORD = $signing.StorePassword
    $env:ORG_GRADLE_PROJECT_RELEASE_KEY_ALIAS = $signing.KeyAlias
    $env:ORG_GRADLE_PROJECT_RELEASE_KEY_PASSWORD = $signing.KeyPassword
}

if ($DryRun) {
    Write-Host "mode=$Mode product=$($products -join ',') abi=$($abis -join ',')"
    Write-Host "version=$variantVersion versionCode=$expectedCode"
    if ($signing) {
        Write-Host "signingProperties=$($signing.Properties) keystore=$($signing.StoreFile) alias=$($signing.KeyAlias)"
    } else {
        Write-Host "signing=MISSING: $signingError"
    }
    Write-Host "clear18PlusList=$(-not $Keep18PlusList)"
    Write-Host "tasks=$($taskList -join ' ')"
    exit 0
}

if (-not $signing -and -not $VerifyOnly) { Fail $signingError }
Push-Location $Root
$listPath = Join-Path $Root 'app/src/main/assets/18PlusList.txt'
$listOriginal = $null
try {
    if ($VerifyOnly) {
        Write-Host 'VerifyOnly: using existing APKs in app/build/outputs; no Gradle build'
    } else {
        & $keytool -list -keystore $signing.StoreFile -storepass $signing.StorePassword -alias $signing.KeyAlias 2>&1 | Out-Null
        if ($LASTEXITCODE -ne 0) { Fail 'release keystore could not be opened with the supplied password/alias' }

        $uiForks = Join-Path $Root 'build/ui-forks/maven'
        if (-not (Test-Path -LiteralPath $uiForks)) {
            Write-Host 'Preparing pinned UI forks...'
            & python scripts/prepare-ui-forks.py
            if ($LASTEXITCODE -ne 0) { Fail 'prepare-ui-forks.py failed' }
        }

        foreach ($item in $products) {
            $outputDir = Join-Path $Root "app/build/outputs/apk/app$($item.Substring(0,1).ToUpper())$($item.Substring(1))/$Mode"
            if (Test-Path -LiteralPath $outputDir) { Remove-Item -LiteralPath $outputDir -Recurse -Force }
        }

        if (-not $Keep18PlusList) {
            if (-not (Test-Path -LiteralPath $listPath)) { Fail 'app/src/main/assets/18PlusList.txt is missing' }
            $listOriginal = [System.IO.File]::ReadAllBytes($listPath)
            [System.IO.File]::WriteAllText($listPath, "`n", (New-Object System.Text.UTF8Encoding($false)))
            Write-Host 'Cleared 18PlusList.txt for the release build (upstream official behavior).'
        }

        Write-Host "Building $($taskList -join ' ') (enableAbiSplits=true)..."
        $gradleArguments = @($taskList) + @('-PenableAbiSplits=true', '--no-configuration-cache', '--console=plain')
        if ($MaxWorkers -gt 0) { $gradleArguments += "--max-workers=$MaxWorkers" }
        if ($Offline) { $gradleArguments += '--offline' }
        & .\gradlew.bat @gradleArguments
        if ($LASTEXITCODE -ne 0) { Fail 'Gradle build failed' }
    }
} finally {
    if ($null -ne $listOriginal) {
        [System.IO.File]::WriteAllBytes($listPath, $listOriginal)
        Write-Host 'Restored 18PlusList.txt.'
    }
    Pop-Location
}

$stagedRoot = if ($OutDir) { Resolve-PathFrom $Root $OutDir } else { Join-Path $Root "dist/v$variantVersion" }
if (Test-Path -LiteralPath $stagedRoot) { Remove-Item -LiteralPath $stagedRoot -Recurse -Force }
New-Item -ItemType Directory -Path $stagedRoot -Force | Out-Null

$records = New-Object System.Collections.Generic.List[object]
$checksums = New-Object System.Collections.Generic.List[string]
$certs = New-Object System.Collections.Generic.List[string]
$label = $null
$package = $null

foreach ($item in $products) {
    $productCap = $item.Substring(0, 1).ToUpper() + $item.Substring(1)
    $outputDir = Join-Path $Root "app/build/outputs/apk/app$productCap/$Mode"
    if (-not (Test-Path -LiteralPath $outputDir)) { Fail "build output directory not found: $outputDir" }

    $found = @{}
    foreach ($file in Get-ChildItem -LiteralPath $outputDir -Filter '*.apk' -File) {
        if ($file.Name -match '_((?:arm64-v8a|armeabi-v7a|universal))_') { $found[$Matches[1]] = $file }
    }

    foreach ($targetAbi in $abis) {
        $file = $found[$targetAbi]
        if (-not $file) { Fail "missing $targetAbi APK for $item in $outputDir" }
        $expectedName = "legado-md3-local-plus_${variantVersion}_${item}_${targetAbi}_${Mode}.apk"
        if ($file.Name -ne $expectedName) { Fail "unexpected APK name $($file.Name), expected $expectedName" }

        $badging = Get-ApkBadging $file.FullName $aapt
        if ($badging -notmatch "package: name='([^']+)'") { Fail "no package in $($file.Name)" }
        $apkPackage = $Matches[1]
        if ($badging -notmatch "versionCode='([^']+)'") { Fail "no versionCode in $($file.Name)" }
        $apkCode = [int]$Matches[1]
        if ($badging -notmatch "versionName='([^']*)'") { Fail "no versionName in $($file.Name)" }
        $apkName = $Matches[1]
        $apkLabel = ''
        if ($badging -match "application-label:'([^']*)'") { $apkLabel = $Matches[1] }
        $minSdk = if ($badging -match "sdkVersion:'([^']+)'") { $Matches[1] } else { '' }
        $targetSdk = if ($badging -match "targetSdkVersion:'([^']+)'") { $Matches[1] } else { '' }

        if ($apkPackage -ne 'io.legato.localplus') { Fail "$($file.Name) package is $apkPackage" }
        if ($apkName -ne $variantVersion) { Fail "$($file.Name) versionName is $apkName, expected $variantVersion" }
        if ($apkCode -ne $expectedCode) { Fail "$($file.Name) versionCode is $apkCode, expected $expectedCode" }
        if ($apkLabel -ne 'Legado MD3 Local+') { Fail "$($file.Name) label is '$apkLabel'" }
        if ($null -eq $package) { $package = $apkPackage; $label = $apkLabel }
        if ($apkPackage -ne $package -or $apkLabel -ne $label) { Fail 'APKs disagree on package/label' }

        $cert = Get-ApkCert $file.FullName $apksigner
        $certs.Add($cert) | Out-Null
        if ($cert -eq $debugFingerprint) { Fail "$($file.Name) is signed with the debug certificate" }
        if ($signing.ExpectedCert -and $cert -ne $signing.ExpectedCert) {
            Fail "$($file.Name) certificate $cert does not match the expected $($signing.ExpectedCert)"
        }

        $libAbis = @(Get-ApkLibAbis $file.FullName)
        if ($targetAbi -eq 'universal') {
            foreach ($required in @('arm64-v8a', 'armeabi-v7a')) {
                if ($libAbis -notcontains $required) { Fail "universal APK $($file.Name) is missing lib/$required" }
            }
        } elseif ($libAbis.Count -ne 1 -or $libAbis[0] -ne $targetAbi) {
            Fail "$($file.Name) contains lib ABIs [$($libAbis -join ',')], expected only $targetAbi"
        }

        $listText = Get-ApkAssetText $file.FullName 'assets/18PlusList.txt'
        $listBlank = ($null -ne $listText) -and [string]::IsNullOrWhiteSpace($listText)
        if ($Keep18PlusList) {
            if ($null -eq $listText) { Fail "$($file.Name) has no assets/18PlusList.txt" }
        } elseif (-not $listBlank) {
            Fail "$($file.Name) still contains an 18PlusList blacklist; release builds must clear it"
        }
        $listState = if ($listBlank) { 'empty' } else { 'kept' }

        $destinationDir = Join-Path $stagedRoot "$item/$targetAbi"
        New-Item -ItemType Directory -Path $destinationDir -Force | Out-Null
        $destination = Join-Path $destinationDir $file.Name
        Copy-Item -LiteralPath $file.FullName -Destination $destination -Force
        $hash = (Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash.ToLowerInvariant()
        $checksums.Add("$hash  $item/$targetAbi/$($file.Name)") | Out-Null

        $records.Add([pscustomobject]@{
            product       = $item
            abi           = $targetAbi
            file          = "$item/$targetAbi/$($file.Name)"
            bytes         = (Get-Item -LiteralPath $destination).Length
            sha256        = $hash
            package       = $apkPackage
            versionName   = $apkName
            versionCode   = $apkCode
            label         = $apkLabel
            minSdk        = $minSdk
            targetSdk     = $targetSdk
            certSha256    = $cert
            libAbis       = $libAbis
            list18Plus    = $listState
        }) | Out-Null

        Write-Host "verified $item/$targetAbi $($file.Name) sha256=$hash"
    }
}

$uniqueCerts = @($certs | Sort-Object -Unique)
if ($uniqueCerts.Count -ne 1) { Fail "APKs are signed with different certificates: $($uniqueCerts -join ', ')" }

$manifest = [pscustomobject]@{
    schema      = 1
    identity    = 'legado-md3-local-plus'
    package     = $package
    label       = $label
    versionName = $variantVersion
    versionCode = $expectedCode
    buildType   = $Mode
    certSha256  = $uniqueCerts[0]
    cleared18PlusList = -not $Keep18PlusList
    generatedAtUtc = [DateTime]::UtcNow.ToString('o')
    gitSha      = (& git -C $Root rev-parse HEAD).Trim()
    apks        = $records
}
Set-Content -LiteralPath (Join-Path $stagedRoot 'SHA256SUMS.txt') -Value ($checksums -join "`n") -Encoding ASCII
[System.IO.File]::WriteAllText(
    (Join-Path $stagedRoot 'release-manifest.json'),
    ($manifest | ConvertTo-Json -Depth 6) + "`n",
    (New-Object System.Text.UTF8Encoding($false))
)

Write-Host ''
Write-Host "Release directory: $stagedRoot"
Write-Host "version=$variantVersion versionCode=$expectedCode certSha256=$($uniqueCerts[0])"
Write-Host "APKs: $($records.Count)"
exit 0
