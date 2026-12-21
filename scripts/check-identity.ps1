#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Static invariants for the Local+ fork. This script never builds the app.
Exit 0 all invariants hold, 1 one or more checks fail.
#>
param([string]$Root = (Split-Path -Parent $PSScriptRoot))

$ErrorActionPreference = 'Stop'
$Root = [System.IO.Path]::GetFullPath($Root)
$failures = New-Object System.Collections.Generic.List[string]

function Text([string]$relative) {
    $path = Join-Path $Root $relative
    if (-not (Test-Path -LiteralPath $path)) { return '' }
    return (Get-Content -LiteralPath $path -Raw -Encoding UTF8)
}
function Check([bool]$condition, [string]$message) {
    if ($condition) { Write-Host "OK: $message" }
    else { Write-Host "FAIL: $message"; $script:failures.Add($message) | Out-Null }
}
function Contains([string]$relative, [string]$needle) {
    return (Text $relative).Contains($needle, [StringComparison]::Ordinal)
}

Push-Location $Root
try {
    $gradle = Text 'app/localplus.gradle'
    $appGradle = Text 'app/build.gradle.kts'
    Check ($gradle -match 'applicationId\s*=\s*["'']io\.legato\.localplus["'']') 'applicationId is io.legato.localplus'
    Check ($gradle -match 'namespace\s*=\s*"io\.legado\.app"' -or $appGradle -match 'namespace\s*=\s*"io\.legado\.app"') 'source namespace remains io.legado.app'
    Check ($appGradle -notmatch 'google\.services') 'google-services plugin is removed from app'
    Check ($appGradle -match 'apply\(from\s*=\s*"localplus\.gradle"\)') 'app applies the Local+ Gradle overlay'
    Check (-not (Test-Path -LiteralPath 'app/google-services.json')) 'upstream google-services.json is removed'
    Check (-not (Test-Path -LiteralPath '.github/workflows/legado.jks')) 'upstream release JKS is removed'
    Check (Test-Path -LiteralPath 'keystore/debug.keystore') 'fixed debug keystore exists'

    foreach ($field in @('APP_IDENTITY','GIT_SHA','GIT_BRANCH','BUILD_TIME_UTC','BUILD_HOST_HASH','VARIANT')) {
        Check ($gradle.Contains($field)) "BuildConfig field $field is injected"
    }
    Check ($gradle.Contains('legado-md3-local-plus_')) 'APK naming uses the Local+ identity'

    $manifest = Text 'app/src/main/AndroidManifest.xml'
    foreach ($scheme in @('legadolp','legado','yuedu')) {
        Check ($manifest -match "android:scheme=`"$scheme`"") "deep link scheme $scheme is registered"
    }

    foreach ($locale in @('values','values-zh-rCN','values-zh-rTW','values-zh-rHK')) {
        $strings = Text "app/src/main/res/$locale/strings.xml"
        Check ($strings -match '<string name="app_name">Legado MD3 Local\+</string>') "$locale app_name is Legado MD3 Local+"
    }

    Check ((Text 'app/src/main/java/io/legado/app/domain/model/settings/OtherSettings.kt') -match 'webPort:\s*Int\s*=\s*18222') 'OtherSettings default web port is 18222'
    Check ((Text 'app/src/main/java/io/legado/app/domain/model/settings/OtherSettings.kt') -match 'firebaseEnable:\s*Boolean\s*=\s*false') 'Firebase defaults off'
    Check ((Text 'app/src/main/java/io/legado/app/domain/model/settings/OtherSettings.kt') -match 'autoCheckUpdateOnStart:\s*Boolean\s*=\s*false') 'upstream auto-update defaults off'
    Check ((Text 'app/src/main/java/io/legado/app/service/WebService.kt') -match 'getPrefInt\(PreferKey\.webPort,\s*18222\)') 'WebService fallback port is 18222'
    Check ((Text 'app/src/main/java/io/legado/app/ui/config/otherConfig/OtherConfigContract.kt') -match 'webPort:\s*Int\s*=\s*18222') 'OtherConfig UI default port is 18222'
    Check ((Text 'app/src/main/java/io/legado/app/domain/model/settings/BackupSettings.kt') -match 'webDavDir:\s*String\s*=\s*"legado-local-plus"') 'WebDAV default directory is isolated'
    Check ((Text 'app/src/main/java/io/legado/app/ui/config/backupConfig/BackupConfigScreen.kt') -match 'defaultValue\s*=\s*"legado-local-plus"') 'WebDAV UI default is isolated'

    $appConst = Text 'app/src/main/java/io/legado/app/constant/AppConst.kt'
    $identitySource = Text 'app/src/main/java/io/legado/app/localplus/LocalPlusIdentity.kt'
    foreach ($channel in @('download','book_source_check','read_aloud','web')) {
        $constant = switch ($channel) {
            'download' { 'CHANNEL_DOWNLOAD' }
            'book_source_check' { 'CHANNEL_BOOK_SOURCE_CHECK' }
            'read_aloud' { 'CHANNEL_READ_ALOUD' }
            'web' { 'CHANNEL_WEB' }
        }
        Check ($appConst.Contains("LocalPlusIdentity.$constant") -and $identitySource.Contains('localplus_channel_')) "notification channel $channel is isolated"
    }

    $firebase = Text 'app/src/main/java/io/legado/app/utils/FirebaseManager.kt'
    Check ($firebase -notmatch 'com\.google\.firebase') 'FirebaseManager has no Firebase SDK calls'
    Check ($firebase -match 'isEnabled:\s*Boolean\s*=\s*false') 'Firebase runtime policy is hard-disabled'
    Check ((Text 'app/src/main/java/io/legado/app/help/update/AppUpdateGitHub.kt') -match 'UpdatePolicy\.ensureDisabled') 'upstream update network path is guarded'

    foreach ($file in @(
        'baselineProfile/src/main/java/io/legado/baselineprofile/StartupBenchmarks.kt',
        'baselineProfile/src/main/java/io/legado/baselineprofile/BaselineProfileGenerator.kt',
        'tools/capture_reader_c3_baseline.py'
    )) {
        Check (-not ((Text $file) -match 'io\.legato\.kazusa')) "$file has no stale upstream package"
    }

    $routers = @(
        'app/src/main/java/io/legado/app/help/JsExtensions.kt',
        'app/src/main/java/io/legado/app/ui/widget/dialog/BottomWebViewDialog.kt',
        'app/src/main/java/io/legado/app/ui/browser/WebViewRouteScreen.kt',
        'app/src/main/java/io/legado/app/ui/rss/read/RssReadWebController.kt',
        'app/src/main/java/io/legado/app/ui/book/info/BookInfoScreen.kt',
        'app/src/main/java/io/legado/app/ui/book/readaloud/cloudtts/CloudTtsViewModel.kt',
        'app/src/main/java/io/legado/app/ui/book/read/ReadBookViewModel.kt'
    )
    foreach ($router in $routers) { Check ((Text $router).Contains('legadolp')) "$router accepts legadolp" }

    Check ((Text 'AGENTS.md').Contains('AGENTS.localplus.md')) 'upstream AGENTS.md points to Local+ overlay'
    $readme = Text 'README.md'
    Check ($readme -match '(?m)^# Legado MD3 Local\+' -and $readme.Contains('upstream-readme-below')) 'Local+ README is merged into README.md'

    foreach ($workflow in @('autoupdatefork.yml','auto-release.yml','docs.yml','web.yml','build-apk-for-user.yml','release.yml','verify.yml')) {
        $yaml = Text ".github/workflows/$workflow"
        Check ($yaml.Contains("github.repository == 'HapeLee/legado-with-MD3'")) "$workflow is guarded against the private fork"
    }

    $denyFile = Join-Path $Root '.localprivacy/deny-list.txt'
    if (Test-Path -LiteralPath $denyFile) {
        foreach ($term in (Get-Content -LiteralPath $denyFile -Encoding UTF8 | Where-Object { $_.Length -ge 3 -and -not $_.StartsWith('#') })) {
            Check (-not 'io.legato.localplus'.Contains($term, [StringComparison]::OrdinalIgnoreCase)) 'applicationId contains no local deny term'
        }
    }

    if ($failures.Count -gt 0) {
        Write-Host "check-identity: FAIL ($($failures.Count))"
        exit 1
    }
    Write-Host 'check-identity: clean'
    exit 0
} finally { Pop-Location }
