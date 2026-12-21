import http from 'node:http'
import httpProxy from 'http-proxy'

/**
 * 数创星光外卖 · 统一入口网关
 * 单端口（默认 9000）按路径前缀分发：
 *   /api      -> 后端 API        (8090)
 *   /admin    -> 运营后台        (8081, vite base=/admin)
 *   /merchant -> 商家端 H5       (8086, vite base=/merchant)
 *   /user     -> 用户端 H5       (8082, vite base=/user)
 *   /         -> 消费者 H5       (5173, vite base=/)
 * 同时提供健康检查与按 IP 的粗粒度限流。
 */

const proxy = httpProxy.createProxyServer({ ws: true, changeOrigin: true })

const ROUTES = [
  { prefix: '/api', target: 'http://127.0.0.1:8090' },
  { prefix: '/admin', target: 'http://127.0.0.1:8081' },
  { prefix: '/merchant', target: 'http://127.0.0.1:8086' },
  { prefix: '/user', target: 'http://127.0.0.1:8082' },
  { prefix: '/', target: 'http://127.0.0.1:5173' }
]

const PORT = Number(process.env.PORT) || 9000
const WINDOW_MS = Number(process.env.RATE_LIMIT_WINDOW_MS) || 60_000
const MAX_REQUESTS = Number(process.env.RATE_LIMIT_MAX) || 300
const STRICT_MAX = Number(process.env.RATE_LIMIT_STRICT_MAX) || 30
const STRICT_PATHS = /^\/api\/v1\/(auth\/(login|register|sms\/code|recover\/lookup)|exam\/submit)$/

const counters = new Map()

function pick(url) {
  const u = (url || '/').split('?')[0]
  return ROUTES.find(r => r.prefix === '/'
    ? true
    : (u === r.prefix || u.startsWith(r.prefix + '/'))) || ROUTES[ROUTES.length - 1]
}

function clientIp(req) {
  return req.socket.remoteAddress || 'unknown'
}

function rateLimit(req, res, pathname) {
  const strict = STRICT_PATHS.test(pathname)
  const max = strict ? STRICT_MAX : MAX_REQUESTS
  const key = clientIp(req) + '|' + (strict ? 'strict' : 'normal')
  const now = Date.now()
  let entry = counters.get(key)
  if (!entry || now >= entry.resetAt) {
    entry = { count: 0, resetAt: now + WINDOW_MS }
    counters.set(key, entry)
  }
  entry.count++

  res.setHeader('X-RateLimit-Limit', String(max))
  res.setHeader('X-RateLimit-Remaining', String(Math.max(0, max - entry.count)))
  res.setHeader('X-RateLimit-Reset', String(Math.ceil(entry.resetAt / 1000)))

  if (entry.count > max) {
    res.writeHead(429, {
      'Content-Type': 'application/json; charset=utf-8',
      'Retry-After': String(Math.ceil((entry.resetAt - now) / 1000))
    })
    res.end(JSON.stringify({ code: 429, message: '请求过于频繁，请稍后再试' }))
    return true
  }
  return false
}

const server = http.createServer((req, res) => {
  const pathname = (req.url || '/').split('?')[0]
  if (pathname === '/health' || pathname === '/healthz') {
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' })
    res.end(JSON.stringify({
      status: 'ok',
      uptimeSeconds: Math.floor(process.uptime()),
      routes: ROUTES.map(r => ({ prefix: r.prefix, target: r.target }))
    }))
    return
  }
  if (rateLimit(req, res, pathname)) return

  const route = pick(req.url)
  proxy.web(req, res, { target: route.target }, (err) => {
    res.writeHead(502, { 'Content-Type': 'text/plain; charset=utf-8' })
    res.end('网关错误：无法连接到 ' + route.target + '\n' + (err && err.message))
  })
})

server.on('upgrade', (req, socket, head) => {
  const route = pick(req.url)
  proxy.ws(req, socket, head, { target: route.target }, () => socket.destroy())
})

setInterval(() => {
  const now = Date.now()
  for (const [key, entry] of counters) {
    if (now >= entry.resetAt) counters.delete(key)
  }
}, 5 * 60_000).unref()

server.listen(PORT, '0.0.0.0', () => {
  console.log('[gateway] 统一入口已启动: http://0.0.0.0:' + PORT)
  console.log('[gateway] 健康检查: http://0.0.0.0:' + PORT + '/health')
  ROUTES.forEach(r => console.log('  ' + r.prefix.padEnd(10) + ' -> ' + r.target))
})
