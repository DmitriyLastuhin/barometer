# Сборка локальной беты «Барометра» по общему стандарту версий.
# Номера берутся из source\version.properties; после успешной сборки,
# подписи и сохранения APK sign-release.ps1 сдвигает счётчики вперёд.
param(
    [switch]$NoInstall
)

$ErrorActionPreference = 'Stop'
$Root = $PSScriptRoot
$tools = 'D:\VibeCoding\.tools'
$serial = 'R5CX80SGQXR'
$git = 'C:\Program Files\Git\cmd\git.exe'
if (-not (Test-Path -LiteralPath $git)) {
    $git = (Get-Command git -ErrorAction Stop).Source
}
$adb = Join-Path $tools 'sdk\platform-tools\adb.exe'

Import-Module (Join-Path $tools 'app-standard\Versioning.psm1') -Force

$branch = (& $git -C $Root rev-parse --abbrev-ref HEAD 2>$null | Select-Object -First 1).Trim()
if ($LASTEXITCODE -ne 0) {
    throw "Не удалось определить ветку Git в $Root."
}
if ($branch -ne 'beta') {
    throw "Бета собирается только из ветки beta. Сейчас выбрана: $branch."
}

$versionPath = Join-Path $Root 'source\version.properties'
$versionBefore = Read-AppVersion -Path $versionPath
$betaNumber = [int]$versionBefore.betaNumber + 1
$expectedCode = [int](Get-AppVersionCode -Version $versionBefore -Channel beta)
$expectedName = Get-AppVersionName -Version $versionBefore -Channel beta

& (Join-Path $Root 'sign-release.ps1') -Channel beta
if (-not (Test-Path -LiteralPath (Join-Path $Root "betas\barometer-beta-$betaNumber.apk"))) {
    throw "После сборки не найден APK беты $betaNumber."
}

$betaFile = Join-Path $Root "betas\barometer-beta-$betaNumber.apk"
$hash = (Get-FileHash -LiteralPath $betaFile -Algorithm SHA256).Hash.ToLowerInvariant()
$installNote = 'установка пропущена (-NoInstall)'
if (-not $NoInstall) {
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $state = (& $adb -s $serial get-state 2>$null | Select-Object -First 1)
        $stateExit = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previous
    }
    if ($stateExit -ne 0 -or ([string]$state).Trim() -ne 'device') {
        $installNote = "телефон $serial не подключён — установка пропущена"
        Write-Warning $installNote
    } else {
        & $adb -s $serial install -r $betaFile
        if ($LASTEXITCODE -ne 0) {
            throw "adb не установил APK на $serial (код $LASTEXITCODE)."
        }
        $installNote = 'установлена на телефон'
    }
}

Write-Host "Готово: $expectedName, versionCode $expectedCode."
Write-Host "APK: $betaFile"
Write-Host "SHA-256: $hash"
Write-Host "Телефон: $installNote."
Write-Host 'GitHub Release не создавался.'
