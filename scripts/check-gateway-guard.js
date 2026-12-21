/*
 * 网关保护回归：健康检查可用、严格接口超过阈值返回 429。
 * 脚本会临时启动 9100 端口网关（strict 上限 3），结束后自动关闭。
 *
 * 用法：node scripts/check-gateway-guard.js
 */
const { spawn } = require('child_process')
const http = require('http')
const path = require('path')

const PORT = 9100
const ROOT = path.resolve(__dirname, '..')
const sleep = ms => new Promise(r => setTimeout(r, ms))
let passed = 0, failed = 0
const check = (name, ok, extra = '') => {
  if (ok) { passed++; console.log(`PASS ${name}`) }
  else { failed++; console.log(`FAIL ${name}${extra ? ' → ' + extra : ''}`) }
}

function request(method, path, body) {
  return new Promise((res, rej) => {
    const payload = body ? JSON.stringify(body) : null
    const r = http.request({
      host: '127.0.0.1', port: PORT, path, method,
      headers: payload ? { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(payload) } : {}
    }, x => {
      let b = ''; x.on('data', c => b += c)
      x.on('end', () => res({ status: x.statusCode, body: b }))
    })
    r.on('error', rej)
    if (payload) r.write(payload)
    r.end()
  })
}

async function main() {
  const child = spawn(process.execPath, ['server.js'], {
    cwd: path.join(ROOT, 'gateway'),
    env: { ...process.env, PORT: String(PORT), RATE_LIMIT_STRICT_MAX: '3' },
    stdio: 'ignore'
  })
  try {
    let health = null
    for (let i = 0; i < 20; i++) {
      try { health = await request('GET', '/health'); if (health.status === 200) break } catch (e) {}
      await sleep(300)
    }
    check('健康检查返回 200', health?.status === 200, String(health?.status))
    check('健康检查含路由信息', (health?.body || '').includes('"/api"'), health?.body?.slice(0, 120))

    const codes = []
    for (let i = 0; i < 4; i++) {
      const r = await request('POST', '/api/v1/auth/login', { account: 'demo', password: 'wrong' })
      codes.push(r.status)
    }
    check('前 3 次请求被代理', codes.slice(0, 3).every(c => c === 200), JSON.stringify(codes))
    check('第 4 次请求被限流', codes[3] === 429, JSON.stringify(codes))
  } finally {
    child.kill()
    await sleep(300)
    child.kill()
  }
  console.log(`结果：${passed}/${passed + failed} 通过`)
  process.exit(failed ? 1 : 0)
}

main().catch(e => { console.error('FATAL', e.message); process.exit(1) })
