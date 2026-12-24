# Downloads the pinned Sherpa-ONNX v2.0.4 Android AAR into android/app/libs/.
$ErrorActionPreference = "Stop"

$destDir = Join-Path $PSScriptRoot "..\android\app\libs"
$destFile = Join-Path $destDir "sherpa-onnx-2.0.4.aar"
$url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar"

New-Item -ItemType Directory -Force -Path $destDir | Out-Null
Write-Host "Downloading sherpa-onnx-2.0.4.aar..."
Invoke-WebRequest -Uri $url -OutFile $destFile -UseBasicParsing
Write-Host "Saved to $destFile"
