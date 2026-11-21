#requires -Version 5.1
<#
.SYNOPSIS
  Start the whole dev stack: MinIO + backend + web frontends + gateway.

.DESCRIPTION
  Paths are resolved at runtime from $PSScriptRoot, so the script works even when
  the project directory contains non-ASCII characters (PowerShell 5.1 reads
  UTF-8 .ps1 files as ANSI and would otherwise corrupt hard-coded Chinese paths).

  Before running, credentials come from .env.local at the repo root (gitignored) or
  from env vars already set in the session:
    XG_OSS_ACCESS_KEY / XG_OSS_SECRET_KEY / MINIO_ROOT_PASSWORD / XG_DB_PASSWORD
#>

$root = $PSScriptRoot

# Load .env.local once so child scripts and java inherit it via the process env.
$envFile = Join-Path $root '.env.local'
if (Test-Path $envFile) {
  Get-Content $envFile -Encoding UTF8 | Where-Object { $_ -match '^\s*[^#\s].*=' } | ForEach-Object {
    $k, $v = $_ -split '=', 2
    $k = $k.Trim(); $v = $v.Trim().Trim('"').Trim("'")
    if (-not [Environment]::GetEnvironmentVariable($k, 'Process')) {
      [Environment]::SetEnvironmentVariable($k, $v, 'Process')
    }
  }
}
if (-not $env:XG_OSS_SECRET_KEY) {
  throw "Missing XG_OSS_SECRET_KEY. Put it in .env.local at the repo root (see .env.local.example)."
}

function Up($p) {
  (Test-NetConnection 127.0.0.1 -Port $p -WarningAction SilentlyContinue).TcpTestSucceeded
}

# ---------- MinIO (object storage, port 9002) ----------
if (-not (Up 9002)) {
  & powershell -ExecutionPolicy Bypass -File (Join-Path $root 'scripts\start-minio.ps1')
}

# ---------- Backend (8090) ----------
if (-not (Up 8090)) {
  $p = Get-NetTCPConnection -LocalPort 8090 -State Listen -ErrorAction SilentlyContinue
  if ($p) { Stop-Process -Id $p.OwningProcess -Force -ErrorAction SilentlyContinue }
  Start-Sleep 2

  $wd  = Join-Path $root 'backend\target'
  $jar = Join-Path $wd 'xingguang-delivery.jar'
  # 图片直链前缀：本机默认 127.0.0.1；局域网/手机访问时在 .env.local 配 XG_OSS_PUBLIC_BASE_URL
  $publicBase = if ($env:XG_OSS_PUBLIC_BASE_URL) { $env:XG_OSS_PUBLIC_BASE_URL } else { 'http://127.0.0.1:9002' }
  Start-Process 'java' `
    -ArgumentList '-jar', $jar, '--server.port=8090',
                  '--xingguang.oss.endpoint=http://127.0.0.1:9002',
                  "--xingguang.oss.public-base-url=$publicBase" `
    -WorkingDirectory $wd -WindowStyle Hidden `
    -RedirectStandardOutput (Join-Path $wd 'run-out.log') `
    -RedirectStandardError (Join-Path $wd 'run-err.log')
}

# ---------- Web frontends ----------
$pairs = @(
  @('admin-web', 8081),
  @('frontend', 5173),
  @('design-preview', 8082),
  @('merchant-web', 8086)
)
foreach ($pr in $pairs) {
  $dir = Join-Path $root $pr[0]
  if (-not (Up $pr[1])) {
    Start-Process 'node' `
      -ArgumentList 'node_modules/vite/bin/vite.js', '--port', $pr[1], '--host', '127.0.0.1' `
      -WorkingDirectory $dir -WindowStyle Hidden `
      -RedirectStandardOutput (Join-Path $dir 'vite.log') `
      -RedirectStandardError (Join-Path $dir 'vite-err.log')
  }
}

# ---------- Gateway (9000) ----------
if (-not (Up 9000)) {
  $gw = Join-Path $root 'gateway'
  Start-Process 'node' -ArgumentList 'server.js' -WorkingDirectory $gw -WindowStyle Hidden `
    -RedirectStandardOutput (Join-Path $gw 'gw.log') `
    -RedirectStandardError (Join-Path $gw 'gw-err.log')
}

Start-Sleep 15

Write-Host ("minio9002=" + (Up 9002))
Write-Host ("be8090=" + (Up 8090))
Write-Host ("admin8081=" + (Up 8081))
Write-Host ("fe5173=" + (Up 5173))
Write-Host ("user8082=" + (Up 8082))
Write-Host ("merchant8086=" + (Up 8086))
Write-Host ("gw9000=" + (Up 9000))
