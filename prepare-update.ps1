param(
    [Parameter(Mandatory = $true)]
    [string]$Apk,
    [string]$OutputDirectory = "",
    [switch]$AllowBeta
)

# Подготовка вложений для будущего GitHub Release «Барометра».
# Скрипт ничего не публикует: он только копирует подписанный APK под именем
# barometer-update.apk и создаёт version.json с версией, размером и SHA-256.
# Оба файла затем прикладываются к GitHub Release, который становится latest.

$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
$repo = "DmitriyLastuhin/barometer"
$apkUrl = "https://github.com/$repo/releases/latest/download/barometer-update.apk"
$assetName = "barometer-update.apk"
$tools = "D:\VibeCoding\.tools"

if (-not (Test-Path -LiteralPath $Apk)) {
    throw "APK не найден: $Apk"
}
$Apk = (Resolve-Path -LiteralPath $Apk).Path
if (-not $OutputDirectory) {
    $OutputDirectory = Join-Path $root "dist\update"
}

$sdk = $env:ANDROID_HOME
if (-not $sdk) {
    $localProperties = Join-Path $root "source\local.properties"
    if (Test-Path -LiteralPath $localProperties) {
        $sdkLine = Get-Content -LiteralPath $localProperties |
                Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($sdkLine) {
            $sdk = ($sdkLine.Substring("sdk.dir=".Length).Trim() -replace '\\:', ':')
        }
    }
}
if (-not $sdk) { $sdk = Join-Path $tools "sdk" }
$aapt2 = Join-Path $sdk "build-tools\36.0.0\aapt2.exe"
$apksigner = Join-Path $sdk "build-tools\36.0.0\apksigner.bat"
if (-not (Test-Path -LiteralPath $aapt2)) { throw "Не найден aapt2: $aapt2" }
if (-not (Test-Path -LiteralPath $apksigner)) { throw "Не найден apksigner: $apksigner" }
if (-not $env:JAVA_HOME) {
    $jdk = Join-Path $tools "jdk\jdk-17.0.21.1+2"
    if (Test-Path -LiteralPath (Join-Path $jdk "bin\java.exe")) {
        $env:JAVA_HOME = $jdk
        $env:PATH = "$jdk\bin;$env:PATH"
    }
}

$badging = (& $aapt2 dump badging $Apk 2>&1 | Out-String)
if ($LASTEXITCODE -ne 0) { throw "aapt2 не смог прочитать APK: $Apk" }
$code = [regex]::Match($badging, "versionCode='(\d+)'").Groups[1].Value
$name = [regex]::Match($badging, "versionName='([^']+)'").Groups[1].Value
if (-not $code -or -not $name) { throw "Не удалось прочитать версию APK" }
if (-not $AllowBeta -and $name -match 'бета|beta') {
    throw "Бета-версия $name не готовится для публичного обновления. Для локальной проверки добавьте -AllowBeta."
}

$verification = (& $apksigner verify --print-certs $Apk 2>&1 | Out-String)
if ($LASTEXITCODE -ne 0) { throw "Проверка подписи APK не пройдена: $verification" }
$normalized = ($verification -replace '[\s:]', '').ToLowerInvariant()
$expectedFingerprint = 'd3dc06a893037ce87752e1d85da1a69bf313370b75e1cdf3de965ccc6a6965e5'
if (-not $normalized.Contains($expectedFingerprint)) {
    throw "APK не подписан сертификатом пользователя CN=DmitriLastuhin. Подпись: $verification"
}

$size = (Get-Item -LiteralPath $Apk).Length
$sha = (Get-FileHash -LiteralPath $Apk -Algorithm SHA256).Hash.ToLowerInvariant()
New-Item -ItemType Directory -Path $OutputDirectory -Force | Out-Null
$assetApk = Join-Path $OutputDirectory $assetName
$manifestPath = Join-Path $OutputDirectory "version.json"
Copy-Item -LiteralPath $Apk -Destination $assetApk -Force
$copiedHash = (Get-FileHash -LiteralPath $assetApk -Algorithm SHA256).Hash.ToLowerInvariant()
if ($copiedHash -ne $sha) { throw "SHA-256 копии APK не совпал с исходным файлом" }

$manifest = [ordered]@{
    sha256 = $sha
    versionCode = [int]$code
    versionName = $name
    size = [long]$size
    apk = $apkUrl
} | ConvertTo-Json
[System.IO.File]::WriteAllText($manifestPath, $manifest,
        (New-Object System.Text.UTF8Encoding($false)))

Write-Output "Подготовлено для GitHub Release:"
Write-Output "  APK: $assetApk"
Write-Output "  Манифест: $manifestPath"
Write-Output "  versionCode=$code versionName=$name"
Write-Output "  Размер: $size байт"
Write-Output "  SHA-256: $sha"
Write-Output "Ничего не опубликовано. Приложите оба файла к GitHub Release и сделайте его latest."
