/*
 * Redis 状态回归：验证码写入 Redis、一次性消费、同 IP 滑动窗口限频。
 * 前置：后端以 XG_REDIS_ENABLED=true、XG_REGISTER_IP_LOCAL_BYPASS=false 启动。
 *
 * 用法：node scripts/check-redis-state.js
 */
const http = require('http')
const net = require('net')

const API = { host: '127.0.0.1', port: 8090 }
const REDIS = { host: '127.0.0.1', port: 6379 }
let passed = 0, failed = 0
const check = (name, ok, extra = '') => {
  if (ok) { passed++; console.log(`PASS ${name}`) }
  else { failed++; console.log(`FAIL ${name}${extra ? ' → ' + extra : ''}`) }
}

function api(path, body, headers = {}) {
  return new Promise((res, rej) => {
    const payload = body ? JSON.stringify(body) : null
    const r = http.request({
      ...API, path: '/api/v1' + path, method: body ? 'POST' : 'GET',
      headers: {
        ...(payload ? { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(payload) } : {}),
        ...headers
      }
    }, x => {
      let b = ''; x.on('data', c => b += c)
      x.on('end', () => { try { res(JSON.parse(b)) } catch (e) { res(b) } })
    })
    r.on('error', rej)
    if (payload) r.write(payload)
    r.end()
  })
}

function redisCommand(...args) {
  return new Promise((res, rej) => {
    const socket = net.createConnection(REDIS)
    let buf = ''
    socket.on('connect', () => {
      let cmd = `*${args.length}\r\n`
      args.forEach(a => { cmd += `$${Buffer.byteLength(a)}\r\n${a}\r\n` })
      socket.write(cmd)
    })
    socket.on('data', d => { buf += d.toString(); socket.end() })
    socket.on('close', () => res(buf.trim()))
    socket.on('error', rej)
  })
}

function suffix(n = 8) {
  return Date.now().toString().slice(-n)
}

async function main() {
  // 1. 验证码写入 Redis
  const phone1 = '139' + suffix(8)
  const send = await api('/auth/sms/code', { phone: phone1 })
  check('发送验证码成功', send?.code === 0, JSON.stringify(send).slice(0, 120))
  const key = 'xg:state:sms:code:' + phone1
  const raw = await redisCommand('GET', key)
  check('验证码写入 Redis', raw.includes('8888|'), raw)

  // 2. 注册消费验证码
  const user1 = 'redis' + suffix(8)
  const reg = await api('/auth/register', {
    username: user1, email: `${user1}@test.com`, phone: phone1,
    code: '8888', password: 'Test1234'
  })
  check('注册成功', reg?.code === 0, JSON.stringify(reg).slice(0, 120))
  const exists = await redisCommand('EXISTS', key)
  check('验证码一次性消费', exists === ':0', exists)

  // 3. 同 IP 滑动窗口：前 5 次成功，第 6 次拒绝
  const ip = '10.88.88.' + (Math.floor(Math.random() * 200) + 20)
  const base = suffix(6)
  let okCount = 0
  let rejected = null
  for (let i = 1; i <= 6; i++) {
    const phone = '136' + base + String(i).padStart(2, '0')
    const username = 'iplim' + base + i
    await api('/auth/sms/code', { phone })
    const r = await api('/auth/register', {
      username, email: `${username}@test.com`, phone,
      code: '8888', password: 'Test1234'
    }, { 'X-Forwarded-For': ip })
    if (r?.code === 0) okCount++
    else rejected = r
  }
  check('同 IP 前 5 次注册成功', okCount === 5, String(okCount))
  check('同 IP 第 6 次被拒', rejected?.code === 10001 && /注册过于频繁/.test(rejected?.message || ''),
    JSON.stringify(rejected))

  console.log(`结果：${passed}/${passed + failed} 通过`)
  process.exit(failed ? 1 : 0)
}

main().catch(e => { console.error('FATAL', e.message); process.exit(1) })
