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

# PS 5.1 的 Start-Process 用大小写不敏感字典复制环境；当 http_proxy/HTTP_PROXY
# 同时存在时会报「已添加项，字典关键字重复」而拒绝启动子进程。统一去掉小写别名。
foreach ($k in @('http_proxy','https_proxy')) {
  if ([Environment]::GetEnvironmentVariable($k, 'Process')) {
    [Environment]::SetEnvironmentVariable($k, $null, 'Process')
  }
}

# 抑制 Invoke-WebRequest 的进度条刷屏（PS5.1 用 $ProgressPreference）
$ProgressPreference = 'SilentlyContinue'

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

# 用 .NET TcpClient 探测，避免 Test-NetConnection 刷进度条且慢（每次约 1s）
function Up($p) {
  $c = New-Object System.Net.Sockets.TcpClient
  try {
    $iar = $c.BeginConnect('127.0.0.1', $p, $null, $null)
    $ok = $iar.AsyncWaitHandle.WaitOne(300, $false)
    if ($ok) { $c.EndConnect($iar) }
    return $ok
  } catch { return $false }
  finally { $c.Close() }
}

# 轮询间隔可配置：XG_POLL_MS 环境变量（默认 200ms）。
# 用于对比不同间隔的冷启动耗时：1000 / 100 / 10ms。
$pollMs = 200
if ($env:XG_POLL_MS) { $pollMs = [Math]::Max(1, [int]$env:XG_POLL_MS) }

# HTTP 就绪探测：端口通不等于应用就绪（如 design-preview 的 / 会 302 到 /user）。
# 用真实 HTTP 状态码判定，避免固定长睡眠拖慢整体启动。
function HttpUp($url, $accepted = @(200)) {
  try {
    $r = Invoke-WebRequest $url -UseBasicParsing -TimeoutSec 2 -MaximumRedirection 0 -ErrorAction Stop
    return ($accepted -contains [int]$r.StatusCode)
  } catch {
    # 302 等重定向在 MaximumRedirection=0 下会抛异常，取响应状态码判定
    if ($_.Exception.Response) {
      return ($accepted -contains [int]$_.Exception.Response.StatusCode)
    }
    return $false
  }
}

# 等待某 URL 就绪，$maxMs 超时；返回实际等待毫秒数。
function Wait-Http($url, $accepted, $maxMs, $label) {
  $sw = [System.Diagnostics.Stopwatch]::StartNew()
  while ($sw.ElapsedMilliseconds -lt $maxMs) {
    if (HttpUp $url $accepted) {
      $sw.Stop()
      Write-Host ("  [ready] " + $label + "  " + $sw.ElapsedMilliseconds + "ms")
      return $true
    }
    Start-Sleep -Milliseconds $pollMs
  }
  $sw.Stop()
  Write-Host ("  [timeout] " + $label + "  " + $maxMs + "ms") -ForegroundColor Yellow
  return $false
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

# ---------- 等待就绪（HTTP 探测 + 0.2s 轮询，替代固定 15 秒睡眠） ----------
# design-preview 的 / 会 302 到 /user，直接探 /user（期望 200）。
$total = [System.Diagnostics.Stopwatch]::StartNew()
Write-Host ("等待服务就绪（HTTP 探测，间隔 " + $pollMs + "ms）：")
Wait-Http 'http://127.0.0.1:9002/minio/health/live' @(200) 30000 'MinIO 9002'      | Out-Null
Wait-Http 'http://127.0.0.1:8090/api/v1/shops'          @(200) 30000 '后端 8090'      | Out-Null
# 各前端都配了 base：admin→/admin、merchant→/merchant、design-preview→/user，
# 必须探各自的 base 路径；探根路径会得 404 导致误判超时。
Wait-Http 'http://127.0.0.1:8081/admin'                 @(200,302) 30000 '运营后台 8081' | Out-Null
Wait-Http 'http://127.0.0.1:5173/'                      @(200) 30000 '用户端 5173'    | Out-Null
Wait-Http 'http://127.0.0.1:8082/user'                  @(200) 30000 '设计预览 8082'  | Out-Null
Wait-Http 'http://127.0.0.1:8086/merchant'              @(200,302) 30000 '商家端 8086' | Out-Null
Wait-Http 'http://127.0.0.1:9000/'                      @(200) 30000 '网关 9000'      | Out-Null
$total.Stop()

Write-Host ("总就绪耗时 " + $total.ElapsedMilliseconds + "ms（原固定睡眠 15000ms）")

# 先把结果存入变量再拼接：PS5.1 无法在字符串拼接表达式里直接解析 HttpUp 'url' @(200)
$r = HttpUp 'http://127.0.0.1:9002/minio/health/live' @(200); Write-Host ("minio9002=" + $r)
$r = HttpUp 'http://127.0.0.1:8090/api/v1/shops' @(200);          Write-Host ("be8090=" + $r)
$r = HttpUp 'http://127.0.0.1:8081/admin' @(200,302);              Write-Host ("admin8081=" + $r)
$r = HttpUp 'http://127.0.0.1:5173/' @(200);                       Write-Host ("fe5173=" + $r)
$r = HttpUp 'http://127.0.0.1:8082/user' @(200);                   Write-Host ("user8082=" + $r)
$r = HttpUp 'http://127.0.0.1:8086/merchant' @(200,302);           Write-Host ("merchant8086=" + $r)
$r = HttpUp 'http://127.0.0.1:9000/' @(200);                       Write-Host ("gw9000=" + $r)
