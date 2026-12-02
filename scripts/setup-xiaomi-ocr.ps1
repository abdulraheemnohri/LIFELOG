[CmdletBinding()]
param(
    [switch]$RunModel
)

$ErrorActionPreference = "Stop"
$model = "longwayxu/xiaomi-ocr-0:bf16"

if (-not (Get-Command ollama -ErrorAction SilentlyContinue)) {
    throw "Ollama was not found. Install Ollama for Windows from https://ollama.com/download, reopen PowerShell, then run this script again."
}

Write-Host "Pulling optional Xiaomi-OCR-0 BF16 model: $model"
Write-Host "The model download is approximately 1.8 GB and requires additional runtime memory."
ollama pull $model
if ($LASTEXITCODE -ne 0) {
    throw "Ollama could not download the model. Check your connection and available disk space."
}

Write-Host "Model download completed."
if ($RunModel) {
    Write-Host "Starting an interactive local model session..."
    ollama run $model
} else {
    Write-Host "To start it later, run: ollama run $model"
    Write-Host "This only installs the model in Ollama. It does not connect it to the LIFELOG Android app."
}
