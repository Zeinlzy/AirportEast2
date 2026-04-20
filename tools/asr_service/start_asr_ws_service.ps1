param(
  [string]$PythonExe = "python",
  [string]$WsHost = "127.0.0.1",
  [string]$Port = "9002",
  [string]$Device = "cpu",
  [string]$Lang = "zh",
  [string]$UseVad = "false",
  [string]$UsePunc = "true",
  [string]$UsePartialPunc = "false",
  [string]$BatchSizeS = "60",
  [string]$OmpNumThreads = "8",
  [string]$PartialIntervalMs = "360",
  [string]$PartialWindowSec = "6",
  [string]$MinPartialAudioMs = "420",
  [string]$MaxBufferSec = "20"
)

$env:ASR_WS_HOST = $WsHost
$env:ASR_WS_PORT = $Port
$env:FUNASR_DEVICE = $Device
$env:FUNASR_LANG = $Lang
$env:FUNASR_USE_VAD = $UseVad
$env:FUNASR_USE_PUNC = $UsePunc
$env:FUNASR_USE_PARTIAL_PUNC = $UsePartialPunc
$env:FUNASR_BATCH_SIZE_S = $BatchSizeS
$env:OMP_NUM_THREADS = $OmpNumThreads
$env:ASR_PARTIAL_INTERVAL_MS = $PartialIntervalMs
$env:ASR_PARTIAL_WINDOW_SEC = $PartialWindowSec
$env:ASR_MIN_PARTIAL_AUDIO_MS = $MinPartialAudioMs
$env:ASR_MAX_BUFFER_SEC = $MaxBufferSec

$scriptPath = Join-Path $PSScriptRoot "vocotype_asr_ws_server.py"

if (!(Test-Path $scriptPath)) {
  Write-Error "Script not found: $scriptPath"
  exit 1
}

Write-Host "Starting ASR WS service with:"
Write-Host "  ws://$WsHost`:$Port/asr/ws"
Write-Host "  engine=vocotype-funasr, device=$Device, lang=$Lang, useVad=$UseVad, usePunc=$UsePunc"
Write-Host "  partialIntervalMs=$PartialIntervalMs, partialWindowSec=$PartialWindowSec, minPartialAudioMs=$MinPartialAudioMs"
& $PythonExe $scriptPath
