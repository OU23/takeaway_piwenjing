/*
 * 公共组件作用域 + 前端异常态一键验证（Node.js + CDP，零依赖）
 *
 * 用途：改公共组件（如 DishRow）的门店专属样式后，证明「目标店生效 + 对照店原样」；
 *       可选验证「加载失败 → 错误态 → 重试恢复」，全部要求真实跑通而非代码推断。
 * 规范见 docs/开发提示词-数创星光外卖.md「前端异常态与作用域验证规范」。
 *
 * 用法：
 *   node scripts/check-scoped-style.js                      # 默认 目标104(星光牛肉面) / 对照101
 *   node scripts/check-scoped-style.js 104 101              # 指定门店参数组合
 *   node scripts/check-scoped-style.js 104 101 --wide       # 桌面宽度
 *   node scripts/check-scoped-style.js 104 101 --check-error # 加验异常态（阻断品质接口→错误态→恢复）
 *
 * 参数校验（失败即退出码 1，附可定位原因）：
 *   - 门店参数必须是 1~10 位数字；缺失或非法 → PARAM_ERROR
 *   - 两店不能相同 → PARAM_ERROR
 *   - 门店页无菜品卡片 → SHOP_NOT_FOUND
 *
 * 判定标准（作用域 5 项断言全真才通过）：
 *   1 目标店有作用域类  2 对照店无  3 两店都有菜品  4 价格字号不同  5 作用域类未泄漏到 body
 *   退出码 0=通过，1=失败（含参数错误）。失败逐条打印 实际值 / 期望值 / 上下文。
 *
 * 可信度自检（2026-11-24 两组实测，证明非恒真通过）：
 *   【正常组】104 105 → 5 项全过/退出码 0；104 101 --check-error → 11 项全过/退出码 0
 *   【失败组】10x 101 → PARAM_ERROR/1；104(缺参数) → PARAM_ERROR/1；104 104 → PARAM_ERROR/1；
 *             999999 101 → SHOP_NOT_FOUND/1；105 106 → 2项失败/1（附实际值定位）
 * 注：--check-error 固定用认证店 101 验异常态，非认证店(104)品质专区本就不显示会假失败。
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const raw = process.argv.slice(2)
const WIDE = raw.includes('--wide')
const CHECK_ERROR = raw.includes('--check-error')
// 门店参数 = 排除选项后的前两个位置参数
const positional = raw.filter(a => !a.startsWith('--'))
const GATEWAY = process.env.XG_GATEWAY || 'http://127.0.0.1:9000'
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PORT = 9360
const PROFILE = path.join(os.tmpdir(), 'xg-scope-check-' + process.pid)
const SCOPE_CLASS = process.env.XG_SCOPE_CLASS || 'dish--refined'
const sleep = ms => new Promise(r => setTimeout(r, ms))

/** 结构化失败：原因可定位 */
function fail(code, message, detail) {
  console.error(`\n[${code}] ${message}`)
  if (detail) console.error(`  定位信息: ${detail}`)
  process.exit(1)
}

// ---------- 参数校验：错误/缺失参数必须失败，不再静默兜底 ----------
// 无位置参数时允许默认（便捷用法）；一旦传了参数就必须完整且合法
if (positional.length === 1) {
  fail('PARAM_ERROR', '门店参数不完整：提供了目标店但缺少对照店',
    `收到 ${positional.length} 个参数 [${positional.join(', ')}]，需要 0 个（用默认 104/101）或 2 个`)
}
const TARGET = positional[0] || '104'
const CONTROL = positional[1] || '101'
if (!/^\d{1,10}$/.test(TARGET) || !/^\d{1,10}$/.test(CONTROL)) {
  fail('PARAM_ERROR', '门店参数必须是 1~10 位数字',
    `目标店="${TARGET}" 对照店="${CONTROL}"`)
}
if (TARGET === CONTROL) {
  fail('PARAM_ERROR', '目标店与对照店不能相同（无法形成边界对比）',
    `两店均为 ${TARGET}`)
}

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

/** 打开一个标签页并注入 CDP 会话，返回 {send, js, ws, close} */
async function openPage(url) {
  const t = await req('/json/new?' + encodeURIComponent(url), 'PUT')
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
    if (r.result && r.result.exceptionDetails) {
      return { __evalError: r.result.exceptionDetails.text }
    }
    return r.result && r.result.result ? r.result.result.value : undefined
  }
  await send('Runtime.enable'); await send('Page.enable'); await send('Network.enable')
  return { send, js, ws, close: () => { try { ws.close() } catch (e) {} } }
}

/** 读取门店页的作用域边界数据 */
async function inspect(shopId) {
  const p = await openPage(`${GATEWAY}/#/shop/${shopId}`)
  await sleep(4500)
  const r = await p.js(`(() => {
    const scoped = document.querySelectorAll('.${SCOPE_CLASS}')
    const price = document.querySelector('.dish .price')
    return {
      shopId: '${shopId}',
      scopedCount: scoped.length,
      dishCount: document.querySelectorAll('.dish').length,
      priceFont: price ? getComputedStyle(price).fontSize : null,
      // 作用域边界：作用域类不应泄漏到 body / 非菜品元素
      leakedToBody: document.body.classList.contains('${SCOPE_CLASS}'),
      scopedOutsideDish: [...scoped].filter(el => !el.classList.contains('dish')).length,
      name: document.querySelector('.shop-name')?.textContent?.trim() ||
            document.body.innerText.split('\\n')[0] || ''
    }
  })()`)
  p.close()
  if (r && r.__evalError) fail('EVAL_ERROR', '门店页脚本求值失败', `${shopId}: ${r.__evalError}`)
  return r
}

/** 异常态三段式：基线 → 阻断 → 恢复（仅 --check-error 时执行） */
async function checkErrorState(shopId) {
  const p = await openPage(`${GATEWAY}/#/shop/${shopId}`)
  await sleep(4500)
  const base = await p.js(`({ hasGrade: !!document.querySelector('.quality-grade'), hasError: !!document.querySelector('.quality-empty') })`)

  // 阻断品质接口（网络层阻断在 reload 后仍有效）
  await p.send('Network.setBlockedURLs', { urls: ['*shops/*/quality*'] })
  await p.js(`location.reload()`)
  await sleep(5000)
  const blocked = await p.js(`({
    hasError: !!document.querySelector('.quality-empty'),
    hasRetry: [...document.querySelectorAll('button')].some(b => b.textContent.includes('重试')),
    hasFakeForm: !!document.querySelector('.quality-trace__result'),
    mainOk: document.body.innerText.includes('招牌') || document.querySelectorAll('.dish').length > 0
  })`)

  // 解除阻断 → 点重试 → 看恢复
  await p.send('Network.setBlockedURLs', { urls: [] })
  const clicked = await p.js(`(()=>{const b=[...document.querySelectorAll('button')].find(x=>x.textContent.includes('重试'));if(b)b.click();return !!b})()`)
  await sleep(4500)
  const recovered = await p.js(`({ hasGrade: !!document.querySelector('.quality-grade'), hasError: !!document.querySelector('.quality-empty') })`)
  p.close()
  return { base, blocked, clicked, recovered }
}

async function main() {
  try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  const size = WIDE ? '1280,800' : '430,900'
  const edge = spawn(EDGE, [
    '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${PROFILE}`,
    '--no-first-run', `--window-size=${size}`, 'about:blank'
  ], { stdio: 'ignore' })

  let target, control, errorState = null
  try {
    let info
    for (let i = 0; i < 40; i++) {
      try { info = await req('/json/version'); if (info.webSocketDebuggerUrl) break } catch (e) {}
      await sleep(500)
    }
    if (!info || !info.webSocketDebuggerUrl) fail('CDP_UNAVAILABLE', '无法启动无头浏览器', `网关=${GATEWAY}`)

    target = await inspect(TARGET)
    control = await inspect(CONTROL)
    // 异常态检查固定用认证门店（默认 101 是 A 级认证店），
  // 目标店若为非认证店(如104)其品质专区本就不显示，用它验异常态会得到假失败
  if (CHECK_ERROR) errorState = await checkErrorState('101')
  } finally {
    const killAll = () => { try { edge.kill() } catch (e) {} }
    killAll(); await sleep(800); killAll(); await sleep(300)
    try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  }

  // 门店不存在：页面无菜品卡片 → 明确失败，不给模糊结论
  if (target.dishCount === 0) {
    fail('SHOP_NOT_FOUND', `目标门店 ${TARGET} 页面没有菜品卡片`,
      `识别到的店名="${target.name}"，请确认门店 ID 正确且服务已启动`)
  }
  if (control.dishCount === 0) {
    fail('SHOP_NOT_FOUND', `对照门店 ${CONTROL} 页面没有菜品卡片`,
      `识别到的店名="${control.name}"，请确认门店 ID 正确且服务已启动`)
  }

  console.log('目标门店 :', JSON.stringify(target))
  console.log('对照门店 :', JSON.stringify(control))

  // ---------- 作用域 5 项断言，失败带实际值/期望值/上下文 ----------
  const checks = [
    ['目标门店有作用域标记', target.scopedCount > 0,
      `门店${TARGET}(${target.name}) scopedCount=${target.scopedCount}, 期望 >0`],
    ['对照门店无作用域标记', control.scopedCount === 0,
      `门店${CONTROL}(${control.name}) scopedCount=${control.scopedCount}, 期望 =0`],
    ['两店均有菜品卡片', target.dishCount > 0 && control.dishCount > 0,
      `目标=${target.dishCount}, 对照=${control.dishCount}, 期望均 >0`],
    ['价格字号确有差异（样式生效）', target.priceFont !== control.priceFont,
      `目标=${target.priceFont}, 对照=${control.priceFont}, 期望不同`],
    ['作用域未泄漏到 body/非菜品元素', !target.leakedToBody && target.scopedOutsideDish === 0,
      `body含类=${target.leakedToBody}, 非菜品元素含类=${target.scopedOutsideDish}, 期望 false/0`]
  ]

  // ---------- 异常态断言（可选） ----------
  if (errorState) {
    console.log('异常态   :', JSON.stringify(errorState))
    checks.push(
      ['基线有品质数据', errorState.base.hasGrade && !errorState.base.hasError,
        JSON.stringify(errorState.base)],
      ['阻断后显示错误态', errorState.blocked.hasError,
        JSON.stringify(errorState.blocked)],
      ['错误态有重试入口', errorState.blocked.hasRetry,
        `hasRetry=${errorState.blocked.hasRetry}`],
      ['错误态不残留误导性数据', !errorState.blocked.hasFakeForm,
        `hasFakeForm=${errorState.blocked.hasFakeForm}, 期望 false`],
      ['主链路未被品质失败拖垮', errorState.blocked.mainOk,
        `mainOk=${errorState.blocked.mainOk}, 期望 true`],
      ['重试后数据恢复', errorState.recovered.hasGrade && !errorState.recovered.hasError,
        JSON.stringify(errorState.recovered)]
    )
  }

  let failed = 0
  for (const [label, pass, detail] of checks) {
    console.log(`  ${pass ? '✓' : '✗'} ${label}`)
    if (!pass) { console.log(`      ${detail}`); failed++ }
  }
  console.log(failed === 0
    ? `\n验证通过（${checks.length} 项）：门店 ${TARGET} 生效，门店 ${CONTROL} 保持原样${CHECK_ERROR ? '，异常态三段式通过' : ''}。`
    : `\n验证失败：${failed}/${checks.length} 项未通过（见上方定位信息）。`)
  process.exit(failed === 0 ? 0 : 1)
}

main().catch(e => { console.error('FATAL', e.message); process.exit(1) })
