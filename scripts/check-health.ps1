#requires -Version 5.1
<#
.SYNOPSIS
  启动后健康检查：端口、后端 API、MinIO、网关四端入口。

.DESCRIPTION
  只做只读探测，不启动/停止任何服务。全部通过退出码 0，否则退出码 1。
  用法：
    powershell -ExecutionPolicy Bypass -File scripts/check-health.ps1
    powershell -ExecutionPolicy Bypass -File scripts/check-health.ps1 -SkipFrontend

.EXAMPLE
  # 典型输出
  # [PASS] MySQL 3306            127.0.0.1:3306
  # [PASS] 后端 8090             127.0.0.1:8090
  # [PASS] 后端 /api/v1/home     code=0 shops=12
#>
param(
  [int]$ApiPort = 8090,
  [int]$GatewayPort = 9000,
  [int]$MinioPort = 9002,
  [int]$MysqlPort = 3306,
  [switch]$SkipFrontend
)

$ErrorActionPreference = 'Continue'
$script:failed = 0

function Report($name, $ok, $detail) {
  if ($ok) {
    Write-Host ('[PASS] ' + $name.PadRight(22) + $detail) -ForegroundColor Green
  } else {
    $script:failed++
    Write-Host ('[FAIL] ' + $name.PadRight(22) + $detail) -ForegroundColor Red
  }
}

function Check-Port($name, $port) {
  $ok = (Test-NetConnection 127.0.0.1 -Port $port -WarningAction SilentlyContinue).TcpTestSucceeded
  Report $name $ok ("127.0.0.1:" + $port)
}

function Check-Http($name, $url, $expect = 200) {
  try {
    $r = Invoke-WebRequest $url -UseBasicParsing -TimeoutSec 8
    Report $name ($r.StatusCode -eq $expect) ("HTTP " + $r.StatusCode + "  " + $url)
  } catch {
    Report $name $false ($url + "  " + $_.Exception.Message)
  }
}

Write-Host '== 数创星光外卖 · 启动健康检查 ==' -ForegroundColor Cyan
Write-Host ''

# 1. 基础依赖
Check-Port 'MySQL' $MysqlPort
Check-Port '后端 API' $ApiPort
Check-Port 'MinIO API' $MinioPort

# 2. 后端业务接口（无 actuator，用真实接口验证 DB 链路）
try {
  $r = Invoke-RestMethod ("http://127.0.0.1:" + $ApiPort + "/api/v1/home") -TimeoutSec 10
  $shops = @($r.data.shops).Count
  Report '后端 /api/v1/home' ($r.code -eq 0) ("code=" + $r.code + " shops=" + $shops)
} catch {
  Report '后端 /api/v1/home' $false $_.Exception.Message
}

# 3. MinIO 存活探针
Check-Http 'MinIO 健康' ("http://127.0.0.1:" + $MinioPort + "/minio/health/live")

# 4. 网关四端入口
Check-Port 'Node 网关' $GatewayPort
if (-not $SkipFrontend) {
  Check-Http '网关 / 消费者H5' ("http://127.0.0.1:" + $GatewayPort + "/")
  Check-Http '网关 /admin' ("http://127.0.0.1:" + $GatewayPort + "/admin/")
  Check-Http '网关 /merchant' ("http://127.0.0.1:" + $GatewayPort + "/merchant/")
  Check-Http '网关 /user' ("http://127.0.0.1:" + $GatewayPort + "/user/")
}

Write-Host ''
if ($script:failed -eq 0) {
  Write-Host '全部检查通过。' -ForegroundColor Green
  exit 0
} else {
  Write-Host ('有 ' + $script:failed + ' 项检查未通过，请对照 docs/启动说明.md 的「常见问题」。') -ForegroundColor Yellow
  exit 1
}
