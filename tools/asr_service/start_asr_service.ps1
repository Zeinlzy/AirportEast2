param(
  [string]$PythonExe = "python",
  [string]$Device = "cpu",
  [string]$Lang = "zh",
  [string]$UseVad = "false",
  [string]$UsePunc = "true",
  [string]$BatchSizeS = "60",
  [string]$OmpNumThreads = "8",
  [string]$Port = "9001"
)

$env:FUNASR_DEVICE = $Device
$env:FUNASR_LANG = $Lang
$env:FUNASR_USE_VAD = $UseVad
$env:FUNASR_USE_PUNC = $UsePunc
$env:FUNASR_BATCH_SIZE_S = $BatchSizeS
$env:OMP_NUM_THREADS = $OmpNumThreads
$env:ASR_PORT = $Port

$scriptPath = Join-Path $PSScriptRoot "vocotype_asr_server.py"

if (!(Test-Path $scriptPath)) {
  Write-Error "Script not found: $scriptPath"
  exit 1
}

Write-Host "Starting ASR HTTP service with:"
Write-Host "  engine=vocotype-funasr, device=$Device, lang=$Lang, useVad=$UseVad, usePunc=$UsePunc, port=$Port"
& $PythonExe $scriptPath
