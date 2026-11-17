$up = (Test-NetConnection 127.0.0.1 -Port 8090 -WarningAction SilentlyContinue).TcpTestSucceeded
Write-Host ("be8090_before=" + $up)

# Credentials are NOT hard-coded here: use session env vars, else load .env.local (gitignored).
$envFile = Join-Path $PSScriptRoot '.env.local'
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
  Set-Location 'D:/外卖/backend'
  if (-not $env:XG_OSS_ACCESS_KEY) { $env:XG_OSS_ACCESS_KEY = 'xingguang-oss-admin' }
  $env:SERVER__PORT = $null
  Start-Process 'java' -ArgumentList '-jar','target/xingguang-delivery.jar','--server.port=8090','--xingguang.oss.endpoint=http://127.0.0.1:9002','--xingguang.oss.public-base-url=http://127.0.0.1:9002' -WorkingDirectory 'D:/外卖/backend' -WindowStyle Hidden -RedirectStandardOutput 'D:/外卖/backend/target/run-out.log' -RedirectStandardError 'D:/外卖/backend/target/run-err.log'
  for ($n = 0; $n -lt 50; $n++) {
    if ((Test-NetConnection 127.0.0.1 -Port 8090 -WarningAction SilentlyContinue).TcpTestSucceeded) { break }
    Start-Sleep 1
  }
}
Write-Host ("be8090_after=" + (Test-NetConnection 127.0.0.1 -Port 8090 -WarningAction SilentlyContinue).TcpTestSucceeded)
