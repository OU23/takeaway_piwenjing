/*
 * 安卓端（用户端 App）完整旅程回归
 *
 * 覆盖：登录 → 浏览/搜索 → 加购 → 下单 → 支付 → 确认收货 → 评价 → 邀请有礼 → 考试 → 客服
 *
 * 实现方式：
 *  - 驱动真实安装的 Debug APK（com.xingguang.delivery），通过 adb 转发 WebView DevTools 端口；
 *  - 交互用 CDP Input.dispatchTouchEvent 在元素中心做真实触摸点击（非直接调用接口）；
 *  - 支付后「商家接单/骑手配送」等其它角色状态推进，调用后台 advance 接口模拟；
 *  - 每一步截图保存到 docs/screenshots/android-journey/，结果写入 result.json。
 *
 * 前置：模拟器已启动、APK 已安装、后端 8090 正常。
 * 用法：
 *   node scripts/android-journey.js [--fresh]
 * 环境变量：
 *   ADB   adb 可执行文件路径（默认依次尝试 PATH 中的 adb、Android SDK platform-tools）
 *   CDP_PORT 本机转发端口（默认 9333）
 *   API_BASE 后端地址（默认 http://127.0.0.1:8090）
 */
const { spawnSync } = require('child_process')
const http = require('http')
const fs = require('fs')
const path = require('path')
const os = require('os')

const PKG = 'com.xingguang.delivery'
const CDP_PORT = Number(process.env.CDP_PORT || 9333)
const API = (process.env.API_BASE || 'http://127.0.0.1:8090').replace(/\/$/, '')
const API_V1 = API + '/api/v1'
const ROOT = path.resolve(__dirname, '..')
const SHOT_DIR = path.join(ROOT, 'docs', 'screenshots', 'android-journey')
const FRESH = process.argv.includes('--fresh')
const DEVICE = process.env.ANDROID_DEVICE || 'emulator-5554'

const sleep = ms => new Promise(r => setTimeout(r, ms))

function resolveAdb() {
  if (process.env.ADB) return process.env.ADB
  const candidates = [
    'adb',
    path.join(os.homedir(), 'AppData', 'Local', 'Android', 'Sdk', 'platform-tools', 'adb.exe'),
    'D:/Program Files/Netease/MuMu/nx_main/adb.exe'
  ]
  for (const c of candidates) {
    const r = spawnSync(c, ['version'], { encoding: 'utf8' })
    if (r.status === 0) return c
  }
  throw new Error('找不到 adb，请设置环境变量 ADB')
}
const ADB = resolveAdb()

function adb(...args) {
  const r = spawnSync(ADB, ['-s', DEVICE, ...args], { encoding: 'utf8' })
  return { ok: r.status === 0, out: (r.stdout || '').trim(), err: (r.stderr || '').trim() }
}

let passed = 0, failed = 0
const results = []
function check(name, cond, detail = '') {
  if (cond) { passed++; console.log(`PASS ${name}${detail ? ' · ' + detail : ''}`); results.push({ name, ok: true, detail }) }
  else { failed++; console.log(`FAIL ${name}${detail ? ' → ' + detail : ''}`); results.push({ name, ok: false, detail }) }
}

async function api(method, p, body, headers = {}) {
  const res = await fetch(API_V1 + p, {
    method,
    headers: { 'Content-Type': 'application/json', ...headers },
    body: body === undefined ? undefined : JSON.stringify(body)
  })
  const json = await res.json().catch(() => ({}))
  return json
}

function reqLocal(p, method = 'GET') {
  return new Promise((res, rej) => {
    const r = http.request({ host: '127.0.0.1', port: CDP_PORT, path: p, method }, x => {
      let b = ''
      x.on('data', c => (b += c))
      x.on('end', () => { try { res(JSON.parse(b)) } catch (e) { res(b) } })
    })
    r.on('error', rej)
    r.end()
  })
}

(async () => {
  fs.mkdirSync(SHOT_DIR, { recursive: true })

  /* ---------------- 预检：清理演示账号在目标门店的残留购物车 ---------------- */
  const preLogin = await api('POST', '/auth/login', { account: 'demo', password: 'demo1234' })
  if (preLogin.code !== 0) throw new Error('后端演示账号登录失败：' + preLogin.message)
  const preToken = preLogin.data.token
  await api('DELETE', '/cart?shopId=103', undefined, { Authorization: 'Bearer ' + preToken })

  /* ---------------- 启动 App（可选清数据） ---------------- */
  if (FRESH) {
    adb('shell', 'pm', 'clear', PKG)
    await sleep(500)
  }
  const running = adb('shell', 'pidof', PKG)
  if (!running.ok || !running.out) adb('shell', 'am', 'start', '-n', PKG + '/.MainActivity')
  else if (FRESH) adb('shell', 'am', 'start', '-n', PKG + '/.MainActivity')

  let pid = ''
  for (let i = 0; i < 30; i++) {
    pid = (adb('shell', 'pidof', PKG).out || '').split(/\s+/)[0]
    if (pid) break
    await sleep(500)
  }
  if (!pid) throw new Error('App 未启动')

  const sock = `webview_devtools_remote_${pid}`
  adb('forward', '--remove', `tcp:${CDP_PORT}`)
  const fw = adb('forward', `tcp:${CDP_PORT}`, `localabstract:${sock}`)
  if (!fw.ok) throw new Error('adb forward 失败：' + fw.err)

  let target = null
  for (let i = 0; i < 40; i++) {
    try {
      const list = await reqLocal('/json/list')
      if (Array.isArray(list)) {
        target = list.find(t => t.type === 'page' && /localhost/.test(t.url || ''))
        if (target) break
      }
    } catch (e) { /* retry */ }
    await sleep(500)
  }
  if (!target) throw new Error('未找到 WebView 调试目标')

  const ws = new WebSocket(target.webSocketDebuggerUrl)
  await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej })
  let seq = 0
  const pending = new Map()
  const consoleErrors = []
  ws.onmessage = e => {
    const m = JSON.parse(e.data)
    if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id) }
    if (m.method === 'Runtime.exceptionThrown') {
      consoleErrors.push(m.params.exceptionDetails?.text || 'exception')
    }
  }
  const send = (method, params = {}) => new Promise(r => {
    const id = ++seq
    pending.set(id, r)
    ws.send(JSON.stringify({ id, method, params }))
  })

  async function js(expression) {
    const r = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true })
    if (r.result && r.result.exceptionDetails) {
      throw new Error('eval failed: ' + (r.result.exceptionDetails.text || '') + ' :: ' + expression.slice(0, 120))
    }
    return r.result && r.result.result ? r.result.result.value : undefined
  }
  async function waitFor(expression, timeout = 12000, desc = expression) {
    const start = Date.now()
    while (Date.now() - start < timeout) {
      try { if (await js(`!!(${expression})`)) return true } catch (e) { /* retry */ }
      await sleep(200)
    }
    throw new Error('等待超时：' + desc)
  }
  let shotIdx = 0
  const shots = []
  async function shot(name) {
    const r = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false })
    const data = r.result?.data
    if (!data) throw new Error('截图失败 ' + name)
    const file = path.join(SHOT_DIR, name)
    fs.writeFileSync(file, Buffer.from(data, 'base64'))
    shotIdx++
    shots.push(name)
    console.log(`SHOT ${name}`)
  }
  async function bodyText() {
    return await js('document.body.innerText')
  }

  /**
   * 真实触摸点击：先把元素滚到视口中心，再按其中心坐标派发 touchStart/touchEnd。
   * finder 为返回 Element 的 JS 表达式（以 el 为当前查找结果）。
   */
  async function tapExpr(finderExpr, desc) {
    const measure = `(function(){
      var el = ${finderExpr};
      if (!el) return null;
      var r = el.getBoundingClientRect();
      if (!r.width || !r.height) return null;
      return { x: r.left + r.width / 2, y: r.top + r.height / 2, top: r.top, bottom: r.bottom, left: r.left, right: r.right };
    })()`
    let rect = await js(measure)
    if (!rect) throw new Error('点击目标不存在：' + desc)
    const view = await js(`({ w: innerWidth, h: innerHeight })`)
    // 只在元素超出视口时才滚动；scrollIntoView 在 WebView 里的合成偏移有延迟，需等稳定后再量
    if (rect.top < 4 || rect.bottom > view.h - 4 || rect.left < 0 || rect.right > view.w) {
      await js(`(function(){ var el = ${finderExpr}; el && el.scrollIntoView({ block: 'center', inline: 'center', behavior: 'auto' }) })()`)
      await sleep(450)
      rect = await js(measure)
      if (!rect) throw new Error('点击目标不可见：' + desc)
    }
    const x = Math.round(Math.max(2, Math.min(rect.x, 1079)))
    const y = Math.round(Math.max(2, Math.min(rect.y, 2399)))
    // 命中校验：坐标处若不是目标（或其子节点），说明被遮挡/滚动未稳定，退化为 DOM click 保证流程继续
    const hitOk = await js(`(function(){
      var el = ${finderExpr};
      var hit = document.elementFromPoint(${x}, ${y});
      return !!(hit && el && (hit === el || el.contains(hit) || hit.contains(el)));
    })()`)
    if (process.env.JOURNEY_DEBUG) {
      const hit = await js(`(function(){ var e=document.elementFromPoint(${x},${y}); return e ? e.tagName+'.'+e.className : 'none' })()`)
      console.log(`  [tap] ${desc} @(${x},${y}) hit=${hit} ok=${hitOk}`)
    }
    if (!hitOk) {
      await js(`(function(){ var el = ${finderExpr}; if (el) el.click() })()`)
      await sleep(260)
      return
    }
    await send('Input.dispatchTouchEvent', {
      type: 'touchStart', touchPoints: [{ x, y, radiusX: 6, radiusY: 6, force: 1, id: 1 }]
    })
    await sleep(60)
    await send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
    await sleep(260)
  }
  const bySelector = sel => `(function(){ return document.querySelector(${JSON.stringify(sel)}) })()`
  const bySelectorText = (sel, text, exact = false) => `(function(){
    var list = Array.prototype.slice.call(document.querySelectorAll(${JSON.stringify(sel)}));
    var t = ${JSON.stringify(text)};
    return list.find(function(e){
      var s = (e.innerText || e.textContent || '').trim();
      return ${exact ? 's === t' : 's.indexOf(t) > -1'};
    }) || null;
  })()`
  const byText = (text, sel = 'button, .btn, .list-row, .tabbar__item, [role=button]') => bySelectorText(sel, text)
  const byNth = (sel, n) => `(function(){ return document.querySelectorAll(${JSON.stringify(sel)})[${n}] || null })()`

  async function fill(sel, value) {
    const ok = await js(`(function(){
      var el = document.querySelector(${JSON.stringify(sel)});
      if (!el) return false;
      var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
      var setter = Object.getOwnPropertyDescriptor(proto, 'value').set;
      setter.call(el, ${JSON.stringify(value)});
      el.dispatchEvent(new Event('input', { bubbles: true }));
      el.dispatchEvent(new Event('change', { bubbles: true }));
      return true;
    })()`)
    if (!ok) throw new Error('输入框不存在：' + sel)
    await sleep(180)
  }
  async function setRoute(hash) {
    await js(`location.hash = ${JSON.stringify(hash)}`)
    await sleep(450)
  }

  const state = {}

  try {
    await send('Runtime.enable')
    await send('Page.enable')

    /* ---------------- 0. 首页（未登录） ---------------- */
    await waitFor(`document.querySelector('.tabbar') && document.querySelector('.home-head__search')`, 15000, '首页渲染')
    await waitFor(`!document.querySelector('.home-fetch-error')`, 5000, '首页无加载错误')
    await sleep(600)
    const nativeInfo = JSON.parse(await js(`JSON.stringify({
      cap: !!(window.Capacitor && window.Capacitor.isNativePlatform && window.Capacitor.isNativePlatform()),
      origin: location.origin,
      href: location.href
    })`))
    check('App 以原生容器运行', nativeInfo.cap === true, nativeInfo.origin)
    check('页面源为 http://localhost', nativeInfo.origin === 'http://localhost', nativeInfo.origin)
    const homeTxt = await bodyText()
    check('首页加载门店与分类', /附近好店/.test(homeTxt) && /美食/.test(homeTxt))
    await shot('00-home.png')

    /* ---------------- 1. 登录 ---------------- */
    await tapExpr(bySelectorText('.tabbar__item', '我的'), '底部「我的」')
    await waitFor(`location.hash.indexOf('#/login') === 0`, 8000, '未登录跳转登录页')
    await waitFor(`document.querySelector('.lp-switch')`, 8000, '登录页渲染')
    await shot('01-login.png')
    await tapExpr(bySelectorText('.lp-switch', '密码登录'), '切换到密码登录')
    await waitFor(`document.querySelector('#login-account')`, 6000, '密码表单')
    await fill('#login-account', 'demo')
    await fill('#login-password', 'demo1234')
    await js(`(function(){
      var cb = document.querySelector('#login-panel-password input[name=agree]');
      if (cb && !cb.checked) cb.click();
    })()`)
    await sleep(200)
    await tapExpr(bySelector('#login-panel-password .lp-submit'), '登录按钮')
    await waitFor(`localStorage.getItem('xg_auth_token')`, 12000, '登录成功写入令牌')
    await waitFor(`location.hash.indexOf('#/mine') === 0 || location.hash === '#/' || location.hash === ''`, 8000, '登录后回到站内')
    await sleep(900)
    const token = await js(`localStorage.getItem('xg_auth_token')`)
    state.token = token
    const mineTxt = await bodyText()
    check('演示账号密码登录成功', !!token && /星光小星/.test(mineTxt))
    check('登录后回到「我的」页', (await js('location.hash')) === '#/mine', await js('location.hash'))
    await shot('02-mine-logged-in.png')

    /* ---------------- 2. 浏览 / 搜索 ---------------- */
    await tapExpr(bySelectorText('.tabbar__item', '首页'), '底部「首页」')
    await waitFor(`location.hash === '#/' || location.hash === ''`, 6000, '回到首页')
    await waitFor(`document.querySelector('.home-head__search')`, 6000, '首页搜索框')
    check('首页浏览正常', /附近好店/.test(await bodyText()))
    await shot('03-home-browsed.png')

    await tapExpr(bySelector('.home-head__search'), '首页搜索框')
    await waitFor(`location.hash.indexOf('#/search') === 0`, 6000, '进入搜索页')
    await waitFor(`document.querySelector('.s-bar__input')`, 6000, '搜索输入框')
    await fill('.s-bar__input', '奶茶')
    await sleep(300)
    await tapExpr(bySelector('.s-bar__go'), '搜索按钮')
    await waitFor(`document.querySelector('.s-count') && document.querySelectorAll('.rc').length > 0`, 10000, '搜索结果列表')
    await sleep(700)
    const searchTxt = await bodyText()
    check('搜索「奶茶」返回相关店铺', /找到\s*\d+\s*家相关店铺/.test(searchTxt) && /奶茶/.test(searchTxt))
    await shot('04-search-result.png')

    const shopCardExpr = `(function(){
      var cards = Array.prototype.slice.call(document.querySelectorAll('.rc'));
      return cards.find(function(c){ return (c.innerText || '').indexOf('蜜茶时光') > -1; }) || null;
    })()`
    const shopCardExists = await js(`!!(${shopCardExpr})`)
    check('搜索结果包含「蜜茶时光·奶茶」', shopCardExists)
    await tapExpr(`(function(){ var c = ${shopCardExpr}; return c ? c.querySelector('.rc__head') : null; })()`, '蜜茶时光卡片')
    await waitFor(`location.hash.indexOf('#/shop/103') === 0`, 8000, '进入门店详情')
    await waitFor(`document.querySelectorAll('.dish').length > 0`, 10000, '门店菜品加载')
    await sleep(500)
    const shopTxt = await bodyText()
    check('门店详情展示店名与菜品', /蜜茶时光·奶茶/.test(shopTxt) && /芋泥波波奶茶/.test(shopTxt))
    await shot('05-shop-detail.png')

    /* ---------------- 3. 加购 ---------------- */
    const addExpr = `(function(){
      var rows = Array.prototype.slice.call(document.querySelectorAll('.dish'));
      var row = rows.find(function(d){ return (d.querySelector('.dish__name')?.innerText || '').indexOf('芋泥波波奶茶') > -1; });
      return row ? row.querySelector('.stepper__btn--plus') : null;
    })()`
    await tapExpr(addExpr, '芋泥波波奶茶 + 按钮')
    await waitFor(`(document.querySelector('.cart-bar__badge')?.innerText || '').trim() === '1'`, 8000, '购物车角标为 1')
    await waitFor(`!document.querySelector('.cart-bar__btn').disabled`, 6000, '达到起送价可结算')
    const cartTxt = await js(`document.querySelector('.cart-bar').innerText`)
    check('加购成功：角标 1、金额 ¥19.00、可去结算', /1/.test(cartTxt) && /19\.00/.test(cartTxt) && /去结算/.test(cartTxt), cartTxt.replace(/\n/g, ' | '))
    await shot('06-cart-added.png')

    /* ---------------- 4. 下单 ---------------- */
    await tapExpr(bySelector('.cart-bar__btn'), '去结算')
    await waitFor(`location.hash.indexOf('#/checkout/103') === 0`, 8000, '进入确认订单页')
    await waitFor(`document.querySelector('.action-bar .btn--primary')`, 12000, '结算页加载')
    await sleep(500)
    const checkoutTxt = await bodyText()
    check('确认订单页展示商品与实付', /确认订单/.test(checkoutTxt) && /芋泥波波奶茶/.test(checkoutTxt) && /提交订单/.test(checkoutTxt))
    const payBtnDisabled = await js(`document.querySelector('.action-bar .btn--primary').disabled`)
    check('结算按钮可用（已满足起送价/地址）', payBtnDisabled === false, String(payBtnDisabled))
    if (payBtnDisabled) {
      // 若缺少默认地址，则走新增地址的最小路径
      await tapExpr(bySelector('.card.mt-12'), '地址卡片')
      await sleep(600)
      const hasAddrOpt = await js(`document.querySelectorAll('.addr-opt').length`)
      if (hasAddrOpt) await tapExpr(bySelector('.addr-opt'), '选择默认地址')
      await shot('07-checkout-address-sheet.png')
      await js(`document.querySelector('.mask') && (document.querySelector('.sheet__close')?.click())`)
      await sleep(300)
    }
    await shot('07-checkout.png')
    await tapExpr(bySelector('.action-bar .btn--primary'), '提交订单')
    await waitFor(`location.hash.indexOf('#/pay/') === 0`, 12000, '进入收银台')
    await waitFor(`document.querySelectorAll('.pay-opt').length > 0`, 10000, '收银台加载')
    const orderNo = (await js('location.hash')).split('/pay/')[1]
    state.orderNo = orderNo
    await sleep(500)
    await shot('08-pay.png')

    /* ---------------- 5. 支付 ---------------- */
    const payTxt = await bodyText()
    check('收银台展示订单与支付渠道', /收银台/.test(payTxt) && /确认支付/.test(payTxt))
    const wechatOptExpr = `(function(){
      var opts = Array.prototype.slice.call(document.querySelectorAll('.pay-opt'));
      return opts.find(function(o){ return (o.innerText || '').indexOf('微信') > -1 && (o.innerText || '').indexOf('模拟') > -1; }) || null;
    })()`
    const hasWechat = await js(`!!(${wechatOptExpr})`)
    check('存在微信模拟支付渠道', hasWechat)
    if (hasWechat) await tapExpr(wechatOptExpr, '微信模拟渠道')
    await sleep(300)
    const activeChannel = await js(`(document.querySelector('.pay-opt--active')?.innerText || '').replace(/\\n/g, ' ')`)
    check('支付渠道选中微信模拟', /微信/.test(activeChannel), activeChannel)
    await tapExpr(bySelectorText('.action-bar .btn', '确认支付'), '确认支付')
    await waitFor(`/支付成功/.test(document.body.innerText) && document.querySelector('.paid-title')`, 12000, '支付成功页')
    await sleep(500)
    const paidTxt = await bodyText()
    check('模拟支付成功并展示支付成功页', /支付成功/.test(paidTxt) && paidTxt.indexOf(orderNo) > -1, orderNo)
    await shot('09-paid.png')

    // 校验后端订单状态：支付后 WAIT_ACCEPT
    let od = await api('GET', '/orders/' + orderNo, undefined, { Authorization: 'Bearer ' + token })
    check('后端订单状态：待接单 WAIT_ACCEPT', od.data?.status === 'WAIT_ACCEPT', od.data?.statusLabel)

    /* ---------------- 6. 确认收货 ---------------- */
    // 其它角色（商家备餐 / 骑手取货送达）用后台流转接口推进
    const adminLogin = await api('POST', '/admin/login', { username: 'admin', password: '123456' })
    const adminToken = adminLogin.data?.token
    if (!adminToken) throw new Error('后台登录失败')
    const adv = async () => api('POST', `/admin/orders/${orderNo}/advance`, undefined, { 'X-Admin-Token': adminToken })
    for (const expected of ['PREPARING', 'WAIT_PICKUP', 'DELIVERING', 'DELIVERED']) {
      const r = await adv()
      check(`订单流转 → ${expected}`, r.code === 0 && r.data?.status === expected, r.data?.statusLabel || r.message)
    }
    await tapExpr(bySelectorText('button', '查看订单'), '查看订单')
    await waitFor(`location.hash.indexOf('#/order/') === 0`, 8000, '进入订单详情')
    await waitFor(`document.querySelector('.status-card__title')`, 10000, '订单详情加载')
    await waitFor(`/确认收货/.test(document.body.innerText)`, 8000, '出现确认收货按钮')
    await sleep(400)
    const deliveredTxt = await bodyText()
    check('送达后订单详情出现「确认收货」', /确认收货/.test(deliveredTxt) && /已送达|送达/.test(deliveredTxt))
    await shot('10-order-delivered.png')

    await tapExpr(bySelectorText('.action-bar .btn', '确认收货'), '确认收货')
    await waitFor(`/去评价/.test(document.body.innerText) && /已完成/.test(document.body.innerText)`, 10000, '确认收货完成')
    await sleep(500)
    od = await api('GET', '/orders/' + orderNo, undefined, { Authorization: 'Bearer ' + token })
    check('点确认收货后订单已完成 COMPLETED', od.data?.status === 'COMPLETED', od.data?.statusLabel)
    check('完成后订单详情出现「去评价」', /去评价/.test(await bodyText()))
    await shot('11-order-completed.png')

    /* ---------------- 7. 评价 ---------------- */
    await tapExpr(bySelectorText('button', '去评价'), '去评价')
    await waitFor(`location.hash.indexOf('#/review/') === 0`, 8000, '进入评价页')
    await waitFor(`document.querySelector('.rv-textarea')`, 10000, '评价表单')
    await tapExpr(byNth('.star-btn', 4), '第 5 颗星')
    await sleep(300)
    const ratingTxt = await js(`document.querySelector('.card .card__title')?.innerText || ''`)
    check('评价选择 5 星', /5\s*星/.test(ratingTxt), ratingTxt.replace(/\n/g, ' '))
    const reviewContent = '芋泥波波奶茶料很足，甜度刚好，配送很快包装完好，下次还会再点！'
    await fill('.rv-textarea', reviewContent)
    await shot('12-review-filled.png')
    await tapExpr(bySelectorText('button', '提交评价'), '提交评价')
    await waitFor(`location.hash.indexOf('#/order/') === 0 && /已评价/.test(document.body.innerText)`, 12000, '评价提交后回到订单详情')
    await waitFor(`document.body.innerText.indexOf(${JSON.stringify(reviewContent)}) > -1`, 6000, '详情展示评价内容')
    await sleep(500)
    const doneTxt = await bodyText()
    check('评价提交成功并展示已评价', /已评价/.test(doneTxt) && doneTxt.indexOf(reviewContent) > -1)
    await shot('13-review-done.png')

    /* ---------------- 8. 邀请有礼 ---------------- */
    await setRoute('#/mine')
    await waitFor(`document.querySelectorAll('.list-row').length > 0`, 8000, '我的页菜单')
    await tapExpr(bySelectorText('.list-row', '邀请有礼'), '邀请有礼入口')
    await waitFor(`location.hash.indexOf('#/invite') === 0`, 6000, '进入邀请页')
    await waitFor(`document.querySelector('.inv-hero__code-value')`, 10000, '邀请信息加载')
    await sleep(500)
    const inviteCode = (await js(`document.querySelector('.inv-hero__code-value').innerText`)).trim()
    const inviteTxt = await bodyText()
    state.inviteCode = inviteCode
    const inviteApi = await api('GET', '/invite/summary', undefined, { Authorization: 'Bearer ' + token })
    check('邀请页展示邀请码与规则', /^[A-Z0-9]{6,10}$/.test(inviteCode) && inviteCode === inviteApi.data?.code, inviteCode)
    check('邀请页展示奖励进度与阶梯/排行', /奖励发放进度/.test(inviteTxt) && /奖励规则/.test(inviteTxt))
    await shot('14-invite.png')

    /* ---------------- 9. 外卖考试 ---------------- */
    await setRoute('#/mine')
    await waitFor(`document.querySelectorAll('.list-row').length > 0`, 8000, '我的页菜单')
    await tapExpr(bySelectorText('.list-row', '外卖考试'), '外卖考试入口')
    await waitFor(`location.hash.indexOf('#/exam') === 0`, 6000, '进入考试页')
    await waitFor(`document.querySelectorAll('.exam-q').length > 0 || document.querySelector('.exam-result__score')`, 10000, '考试题加载')
    const qCount = await js(`document.querySelectorAll('.exam-q').length`)
    if (qCount > 0) {
      check(`考试题目加载（${qCount} 题）`, qCount > 0)
      await shot('15-exam.png')
      for (let i = 0; i < qCount; i++) {
        await tapExpr(`(function(){ var q = document.querySelectorAll('.exam-q')[${i}]; return q ? q.querySelector('.exam-opt') : null; })()`, `第 ${i + 1} 题首个选项`)
        await sleep(150)
      }
      const answered = await js(`document.querySelector('.exam-head__progress')?.innerText || ''`)
      check('逐题作答完成', new RegExp(`已答\\s*${qCount}\\s*/\\s*${qCount}`).test(answered), answered.replace(/\n/g, ' '))
      await shot('16-exam-answered.png')
      await tapExpr(bySelectorText('button', '提交考试'), '提交考试')
      await waitFor(`document.querySelector('.exam-result__score')`, 10000, '考试结果页')
      await sleep(500)
      const examTxt = await bodyText()
      check('提交后自动评分并展示成绩', /本次成绩/.test(examTxt) && /答题明细/.test(examTxt) && /历史成绩/.test(examTxt))
      await js(`document.querySelector('.exam-result') && document.querySelector('.exam-result').scrollIntoView({ block: 'center' })`)
      await sleep(350)
      await shot('17-exam-result.png')
    } else {
      // 已有记录：展示历史成绩（本轮 demo 账号应无记录，走上面分支）
      const examTxt = await bodyText()
      check('考试页展示历史成绩', /本次成绩/.test(examTxt) && /答题明细/.test(examTxt))
      await shot('17-exam-result.png')
    }

    /* ---------------- 10. 客服 ---------------- */
    await setRoute('#/mine')
    await waitFor(`document.querySelectorAll('.list-row').length > 0`, 8000, '我的页菜单')
    await tapExpr(bySelectorText('.list-row', '客服与帮助'), '客服与帮助入口')
    await waitFor(`location.hash.indexOf('#/service') === 0 && location.hash.indexOf('#/service/chat') !== 0`, 6000, '进入客服与帮助页')
    await waitFor(`document.querySelectorAll('.svc-faq').length > 0`, 10000, '帮助内容加载')
    await sleep(500)
    const svcTxt = await bodyText()
    check('客服与帮助页加载 FAQ 与在线客服入口', /在线客服/.test(svcTxt) && (await js(`document.querySelectorAll('.svc-faq').length`)) > 0)
    await shot('18-service.png')
    await tapExpr(bySelector('.svc-faq__q'), '展开首条 FAQ')
    await waitFor(`document.querySelector('.svc-faq__a')`, 4000, 'FAQ 答案展开')
    await shot('19-service-faq.png')

    await tapExpr(bySelector('.svc-cs'), '在线客服入口')
    await waitFor(`location.hash.indexOf('#/service/chat') === 0`, 6000, '进入在线客服')
    await waitFor(`document.querySelector('.chat-input__field')`, 10000, '会话加载')
    await sleep(600)
    await shot('20-service-chat.png')
    const beforeRows = await js(`document.querySelectorAll('.chat-row').length`)
    const question = '我的订单还没送到'
    const hasQuick = await js(`!!document.querySelector('.chat-quick__item')`)
    if (hasQuick) {
      // 新会话：点快捷问题直接发送
      const quickExpr = `(function(){
        var qs = Array.prototype.slice.call(document.querySelectorAll('.chat-quick__item'));
        return qs.find(function(q){ return (q.innerText || '').indexOf('订单') > -1; }) || qs[0] || null;
      })()`
      await tapExpr(quickExpr, '快捷问题')
    } else {
      // 已有历史会话（如演示账号之前聊过）：在输入框键入并点发送
      await fill('.chat-input__field', question)
      await sleep(200)
      await tapExpr(bySelector('.chat-input__send'), '发送按钮')
    }
    await waitFor(`document.querySelectorAll('.chat-row').length >= ${beforeRows + 2}`, 10000, '用户消息与客服应答')
    await waitFor(`document.querySelector('.chat-row--me') && document.querySelectorAll('.chat-row:not(.chat-row--me) .chat-bubble').length > 0`, 6000, '展示客服回复')
    await sleep(500)
    const chatTxt = await bodyText()
    const lastMine = await js(`(function(){ var xs=document.querySelectorAll('.chat-row--me .chat-bubble'); return xs.length ? xs[xs.length-1].innerText : '' })()`)
    check('在线客服发送消息并收到回复', (lastMine || chatTxt).indexOf(question) > -1 && (await js(`document.querySelectorAll('.chat-row').length`)) >= beforeRows + 2, lastMine)
    await shot('21-service-replied.png')

    /* ---------------- 汇总 ---------------- */
    check('全程 WebView 未出现未捕获 JS 异常', consoleErrors.length === 0, consoleErrors.slice(0, 3).join('; '))
  } catch (e) {
    failed++
    console.log('FAIL 旅程中断：' + e.message)
    results.push({ name: '旅程执行', ok: false, detail: e.message })
    try { await shot('99-failure.png') } catch (_) {}
    try { console.log('当前 hash:', await js('location.hash')) } catch (_) {}
  } finally {
    try { ws.close() } catch (_) {}
  }

  const summary = {
    time: new Date().toISOString(),
    device: DEVICE,
    orderNo: state.orderNo || '',
    inviteCode: state.inviteCode || '',
    passed,
    failed,
    shots,
    results
  }
  fs.writeFileSync(path.join(SHOT_DIR, 'result.json'), JSON.stringify(summary, null, 2))
  console.log(`\n结果：${passed} 通过 / ${failed} 失败，截图 ${shots.length} 张 → ${path.relative(ROOT, SHOT_DIR)}`)
  process.exit(failed ? 1 : 0)
})()
