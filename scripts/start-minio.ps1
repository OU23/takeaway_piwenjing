#requires -Version 5.1
<#
.SYNOPSIS
  Start local MinIO (object storage for product images).

.DESCRIPTION
  API      : http://127.0.0.1:9002
  Console  : http://127.0.0.1:9003
  Bucket   : xingguang-oss (anonymous read)
  Data dir : <project>\minio-data

  Root credentials are for local development only; override with env vars:
    $env:MINIO_ROOT_USER / $env:MINIO_ROOT_PASSWORD

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts/start-minio.ps1
#>
param(
  [int]$ApiPort = 9002,
  [int]$ConsolePort = 9003,
  [string]$DataDir = '',
  [string]$Exe = ''
)

$ErrorActionPreference = 'Stop'

# scripts/ 的上一级即项目根目录；用运行时路径，避免脚本内的中文路径字面量被错误解码
$root = Split-Path -Parent $PSScriptRoot
if (-not $DataDir) { $DataDir = Join-Path $root 'minio-data' }
if (-not $Exe) { $Exe = Join-Path $root 'tools\minio\minio.exe' }

if (-not (Test-Path $Exe)) {
  throw "minio.exe not found: $Exe (download from https://dl.minio.org.cn/server/minio/release/windows-amd64/minio.exe)"
}
if (-not (Test-Path $DataDir)) {
  New-Item -ItemType Directory -Force -Path $DataDir | Out-Null
}

$running = (Test-NetConnection 127.0.0.1 -Port $ApiPort -WarningAction SilentlyContinue).TcpTestSucceeded
if ($running) {
  Write-Host "MinIO already running: http://127.0.0.1:$ApiPort" -ForegroundColor Yellow
  return
}

# Credentials are NOT hard-coded here: use session env vars, else load .env.local (gitignored).
$envFile = Join-Path (Split-Path $PSScriptRoot -Parent) '.env.local'
if (Test-Path $envFile) {
  Get-Content $envFile -Encoding UTF8 | Where-Object { $_ -match '^\s*[^#\s].*=' } | ForEach-Object {
    $k, $v = $_ -split '=', 2
    $k = $k.Trim(); $v = $v.Trim().Trim('"').Trim("'")
    if (-not [Environment]::GetEnvironmentVariable($k, 'Process')) {
      [Environment]::SetEnvironmentVariable($k, $v, 'Process')
    }
  }
}
if (-not $env:MINIO_ROOT_USER) { $env:MINIO_ROOT_USER = 'minioadmin' }
if (-not $env:MINIO_ROOT_PASSWORD) {
  throw "Missing MINIO_ROOT_PASSWORD. Put 'MINIO_ROOT_PASSWORD=<your-password>' in .env.local at the repo root, or set the env var first."
}

# PowerShell 5.1 的 Start-Process 在环境变量里同时存在大小写不同的重复键
# （如 http_proxy 与 HTTP_PROXY）时会抛「字典中已添加关键字」异常。
# 启动前收敛：同一小写名只保留一个（标准大写形式），删除其余重复项。
$seenEnv = @{}
foreach ($k in @([Environment]::GetEnvironmentVariables('Process').Keys)) {
  $lower = $k.ToLowerInvariant()
  if ($seenEnv.ContainsKey($lower)) {
    [Environment]::SetEnvironmentVariable($k, $null, 'Process')
  } else {
    $seenEnv[$lower] = $k
  }
}

$logDir = Split-Path $Exe
Start-Process $Exe `
  -ArgumentList 'server', $DataDir, '--address', ":$ApiPort", '--console-address', ":$ConsolePort" `
  -WorkingDirectory $logDir -WindowStyle Hidden `
  -RedirectStandardOutput (Join-Path $logDir 'minio-out.log') `
  -RedirectStandardError (Join-Path $logDir 'minio-err.log')

for ($i = 0; $i -lt 30; $i++) {
  if ((Test-NetConnection 127.0.0.1 -Port $ApiPort -WarningAction SilentlyContinue).TcpTestSucceeded) { break }
  Start-Sleep 1
}

$ok = (Test-NetConnection 127.0.0.1 -Port $ApiPort -WarningAction SilentlyContinue).TcpTestSucceeded
if ($ok) {
  Write-Host "MinIO API    : http://127.0.0.1:$ApiPort  (OK)" -ForegroundColor Green
} else {
  Write-Host "MinIO failed to start on port $ApiPort" -ForegroundColor Red
}
Write-Host "MinIO console: http://127.0.0.1:$ConsolePort"
Write-Host "Data dir     : $DataDir"
Write-Host "Do not expose ports $ApiPort/$ConsolePort to the public internet." -ForegroundColor DarkGray
