#requires -Version 5.1
<#
.SYNOPSIS
  Restart the Spring Boot backend only (port 8090).

.DESCRIPTION
  Paths are resolved at runtime from $PSScriptRoot so the script works when the
  project directory contains non-ASCII characters (PowerShell 5.1 reads UTF-8
  .ps1 files as ANSI and would otherwise corrupt hard-coded Chinese paths).

  Credentials are NOT hard-coded: load .env.local at the repo root (gitignored),
  or set the env vars in the session first.
#>

$root = $PSScriptRoot
$up = (Test-NetConnection 127.0.0.1 -Port 8090 -WarningAction SilentlyContinue).TcpTestSucceeded
Write-Host ("be8090_before=" + $up)

# Load .env.local once so the java child process inherits the credentials.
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
  throw "Missing XG_OSS_SECRET_KEY. Put 'XG_OSS_SECRET_KEY=<your-key>' in .env.local at the repo root, or set the env var first."
}

if (-not $up) {
  $p = Get-NetTCPConnection -LocalPort 8090 -State Listen -ErrorAction SilentlyContinue
  if ($p) { Stop-Process -Id $p.OwningProcess -Force -ErrorAction SilentlyContinue }
  Start-Sleep 2

$wd  = Join-Path $root 'backend\target'
$jar = Join-Path $wd 'xingguang-delivery.jar'
if (-not $env:XG_OSS_ACCESS_KEY) { $env:XG_OSS_ACCESS_KEY = 'xingguang-oss-admin' }
$env:SERVER__PORT = $null

# PowerShell 5.1 Start-Process 遇到大小写不同的重复环境变量（http_proxy/HTTP_PROXY）
# 会抛「字典中已添加关键字」异常；启动前收敛为标准大写形式。
$seenEnv = @{}
foreach ($k in @([Environment]::GetEnvironmentVariables('Process').Keys)) {
  $lower = $k.ToLowerInvariant()
  if ($seenEnv.ContainsKey($lower)) {
    [Environment]::SetEnvironmentVariable($k, $null, 'Process')
  } else {
    $seenEnv[$lower] = $k
  }
}

# 图片直链前缀：本机默认 127.0.0.1；局域网/手机访问时在 .env.local 配 XG_OSS_PUBLIC_BASE_URL
$publicBase = if ($env:XG_OSS_PUBLIC_BASE_URL) { $env:XG_OSS_PUBLIC_BASE_URL } else { 'http://127.0.0.1:9002' }
Start-Process 'java' `
    -ArgumentList '-jar', $jar, '--server.port=8090',
                  '--xingguang.oss.endpoint=http://127.0.0.1:9002',
                  "--xingguang.oss.public-base-url=$publicBase" `
    -WorkingDirectory $wd -WindowStyle Hidden `
    -RedirectStandardOutput (Join-Path $wd 'run-out.log') `
    -RedirectStandardError (Join-Path $wd 'run-err.log')

  for ($n = 0; $n -lt 50; $n++) {
    if ((Test-NetConnection 127.0.0.1 -Port 8090 -WarningAction SilentlyContinue).TcpTestSucceeded) { break }
    Start-Sleep 1
  }
}
Write-Host ("be8090_after=" + (Test-NetConnection 127.0.0.1 -Port 8090 -WarningAction SilentlyContinue).TcpTestSucceeded)
