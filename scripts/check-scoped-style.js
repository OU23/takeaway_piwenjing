/*
 * 公共组件样式作用域验证（Node.js + CDP，零依赖）
 *
 * 用途：改了公共组件（如 DishRow）的门店专属样式后，证明
 *   「目标门店生效 + 对照门店保持原样」，而不是靠"代码路径一致"推断。
 *
 * 用法：
 *   node scripts/check-scoped-style.js                    # 默认：目标104(星光牛肉面)、对照101
 *   node scripts/check-scoped-style.js 104 101            # 指定门店
 *   node scripts/check-scoped-style.js 104 101 --wide     # 桌面宽度
 *
 * 原理：无头 Edge 通过 CDP 打开两个门店页，读取 DOM 类名计数与计算样式，
 *   断言目标店有作用域标记、对照店没有。退出码 0=通过，1=失败。
 *
 * 可信度自检（2026-11-23 实测，证明脚本不是"永远通过"）：
 *   node scripts/check-scoped-style.js 104 105  → 4 项全过，退出码 0（换参数生效）
 *   node scripts/check-scoped-style.js 105 106  → 正确报 2 项失败，退出码 1（失败路径有效）
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const args = process.argv.slice(2)
const TARGET = args[0] || '104'
const CONTROL = args[1] || '101'
const WIDE = args.includes('--wide')
const GATEWAY = process.env.XG_GATEWAY || 'http://127.0.0.1:9000'
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PORT = 9360
const PROFILE = path.join(os.tmpdir(), 'xg-scope-check-' + process.pid)
const SCOPE_CLASS = process.env.XG_SCOPE_CLASS || 'dish--refined'
const sleep = ms => new Promise(r => setTimeout(r, ms))

function req(p, method = 'GET') {
  return new Promise((res, rej) => {
    const r = http.request({ host: '127.0.0.1', port: PORT, path: p, method }, x => {
      let b = ''
      x.on('data', c => b += c)
      x.on('end', () => { try { res(JSON.parse(b)) } catch (e) { res(b) } })
    })
    r.on('error', rej); r.end()
  })
}

async function inspect(shopId, wsUrl, sendFn, jsFn) {
  // 新开标签页
  const t = await req('/json/new?' + encodeURIComponent(`${GATEWAY}/#/shop/${shopId}`), 'PUT')
  const ws = new WebSocket(t.webSocketDebuggerUrl)
  await new Promise(r => ws.onopen = r)
  let n = 0; const pending = new Map()
  ws.onmessage = e => {
    const m = JSON.parse(e.data)
    if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id) }
  }
  const send = (method, params = {}) => new Promise(r => {
    const i = ++n; pending.set(i, r)
    ws.send(JSON.stringify({ id: i, method, params }))
  })
  const js = async expr => {
    const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true })
    return r.result && r.result.result ? r.result.result.value : undefined
  }
  await send('Runtime.enable'); await send('Page.enable')
  await sleep(4500)
  const result = await js(`(() => {
    const scoped = document.querySelectorAll('.${SCOPE_CLASS}')
    const price = document.querySelector('.dish .price')
    return {
      shopId: '${shopId}',
      scopedCount: scoped.length,
      dishCount: document.querySelectorAll('.dish').length,
      priceFont: price ? getComputedStyle(price).fontSize : null,
      name: document.querySelector('.shop-name')?.textContent?.trim() ||
            document.body.innerText.split('\\n')[0] || ''
    }
  })()`)
  ws.close()
  return result
}

async function main() {
  try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  const size = WIDE ? '1280,800' : '430,900'
  const edge = spawn(EDGE, [
    '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${PROFILE}`,
    '--no-first-run', `--window-size=${size}`, 'about:blank'
  ], { stdio: 'ignore' })
  let target, control
  try {
    let info
    for (let i = 0; i < 40; i++) {
      try { info = await req('/json/version'); if (info.webSocketDebuggerUrl) break } catch (e) {}
      await sleep(500)
    }
    if (!info || !info.webSocketDebuggerUrl) throw new Error('无法启动无头浏览器（CDP 未就绪）')

    target = await inspect(TARGET)
    control = await inspect(CONTROL)
  } finally {
    const killAll = () => { try { edge.kill() } catch (e) {} }
    killAll(); await sleep(800); killAll(); await sleep(300)
    // Edge 子进程可能仍占用 profile 文件，删除失败不影响验证结果
    try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  }

  console.log('目标门店 :', JSON.stringify(target))
  console.log('对照门店 :', JSON.stringify(control))

  const checks = [
    ['目标门店有作用域标记', target.scopedCount > 0],
    ['对照门店无作用域标记', control.scopedCount === 0],
    ['门店页确有菜品卡片', target.dishCount > 0 && control.dishCount > 0],
    ['价格字号确有差异（样式生效）', target.priceFont !== control.priceFont]
  ]
  let failed = 0
  for (const [label, pass] of checks) {
    console.log(`  ${pass ? '✓' : '✗'} ${label}`)
    if (!pass) failed++
  }
  console.log(failed === 0
    ? `\n作用域验证通过：门店 ${TARGET} 生效，门店 ${CONTROL} 保持原样。`
    : `\n作用域验证失败：${failed} 项未通过。`)
  process.exit(failed === 0 ? 0 : 1)
}

main().catch(e => { console.error('FATAL', e.message); process.exit(1) })
