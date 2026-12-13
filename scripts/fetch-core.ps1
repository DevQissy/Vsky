param(
    [string]$Version = "v26.12.11"
)

$ErrorActionPreference = "Stop"
$libsDir = Join-Path $PSScriptRoot "..\app\libs"
New-Item -ItemType Directory -Force -Path $libsDir | Out-Null

$aarPath = Join-Path $libsDir "libv2ray.aar"
$url = "https://github.com/2dust/AndroidLibXrayLite/releases/download/$Version/libv2ray.aar"

if (Test-Path $aarPath) {
    Write-Host "libv2ray.aar already exists at $aarPath"
    exit 0
}

Write-Host "Downloading AndroidLibXrayLite $Version from $url ..."
Invoke-WebRequest -Uri $url -OutFile $aarPath
Write-Host "Downloaded libv2ray.aar ($([math]::Round((Get-Item $aarPath).Length / 1MB, 1)) MB)"
