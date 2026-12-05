# Builds a signed qbThrone release locally and prepares the GitHub release assets.
# No GitHub Actions are used.
param(
    [ValidateSet("stable", "preview")]
    [string]$Channel = "stable"
)

$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root

if (-not $env:ANDROID_HOME) {
    $env:ANDROID_HOME = "C:\AndroidSdkTv"
}
if (-not $env:ANDROID_SDK_ROOT) {
    $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
}

Write-Host "Building qbThrone release for the $Channel channel..."
cmd /c ".\gradlew.bat :app:assembleOssRelease --no-daemon --console=plain 2>&1"
if ($LASTEXITCODE -ne 0) {
    throw "Gradle release build failed with exit code $LASTEXITCODE"
}

$dist = Join-Path $root "dist"
if (Test-Path $dist) {
    Remove-Item $dist -Recurse -Force
}

python buildScript/release_assets.py app/build/outputs/apk/oss/release dist $Channel
if ($LASTEXITCODE -ne 0) {
    throw "release_assets.py failed with exit code $LASTEXITCODE"
}

Write-Host ""
Write-Host "Release assets are in ${dist}:"
Get-ChildItem $dist | Select-Object Name, Length
