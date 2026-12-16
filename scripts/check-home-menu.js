/*
 * 首页主导航回归：确认 /#/ 始终渲染底部五 tab，且可点击跳转。
 *
 * 用法：node scripts/check-home-menu.js
 * 退出码：0=全部通过，1=存在失败
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const URL = 'http://127.0.0.1:5173/#/'
const PORT = 9391
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PROFILE = path.join(os.tmpdir(), 'xg-home-menu-check-' + process.pid)
const sleep = ms => new Promise(r => setTimeout(r, ms))
let passed = 0
let failed = 0

function check(name, ok, extra = '') {
  if (ok) { passed++; console.log(`PASS ${name}`) }
  else { failed++; console.log(`FAIL ${name}${extra ? ' → ' + extra : ''}`) }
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

async function main() {
  try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  const edge = spawn(EDGE, [
    '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${PROFILE}`,
    '--no-first-run', '--window-size=390,844', 'about:blank'
  ], { stdio: 'ignore' })

  try {
    let info
    for (let i = 0; i < 40; i++) {
      try { info = await req('/json/version'); if (info.webSocketDebuggerUrl) break } catch (e) {}
      await sleep(500)
    }
    if (!info) throw new Error('无头浏览器未就绪')

    const t = await req('/json/new?' + encodeURIComponent('about:blank'), 'PUT')
    const ws = new WebSocket(t.webSocketDebuggerUrl)
    await new Promise(r => ws.onopen = r)
    let n = 0; const pending = new Map(); const errors = []
    ws.onmessage = e => {
      const m = JSON.parse(e.data)
      if (m.method === 'Runtime.exceptionThrown') errors.push(m.params.exceptionDetails.text)
      if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id) }
    }
    const send = (method, params = {}) => new Promise(r => {
      const i = ++n; pending.set(i, r); ws.send(JSON.stringify({ id: i, method, params }))
    })
    const js = async expr => {
      const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true, awaitPromise: true })
      return r.result && r.result.result ? r.result.result.value : undefined
    }

    await send('Runtime.enable')
    await send('Page.enable')
    await send('Emulation.setDeviceMetricsOverride', {
      width: 375, height: 667, deviceScaleFactor: 1, mobile: true
    })
    await send('Page.navigate', { url: URL })
    await sleep(4500)

    const ui = JSON.parse(await js(`JSON.stringify((function(){
      var nav=document.querySelector('nav.tabbar');
      var cs=nav?getComputedStyle(nav):null;
      var r=nav?nav.getBoundingClientRect():null;
      return {
        hash:location.hash,
        navCount:document.querySelectorAll('nav.tabbar').length,
        labels:[].slice.call(document.querySelectorAll('.tabbar__item span')).map(function(x){return x.textContent.trim()}),
        hrefs:[].slice.call(document.querySelectorAll('.tabbar__item')).map(function(x){return x.getAttribute('href')}),
        display:cs?cs.display:null,
        visibility:cs?cs.visibility:null,
        rect:r?{top:r.top,bottom:r.bottom,width:r.width}:null,
        viewport:{w:innerWidth,h:innerHeight},
        shopCards:document.querySelectorAll('.rc').length,
        shopCount:(document.querySelector('.section-title small')?.textContent || '').trim(),
        emptyTitle:document.querySelector('.empty__title')?.textContent.trim() || '',
        active:[].slice.call(document.querySelectorAll('.tabbar__item--active')).map(function(x){return x.textContent.trim()})
      };
    })())`))

    check('首页 hash 正确', ui.hash === '#/', ui.hash)
    check('底部导航存在且唯一', ui.navCount === 1, String(ui.navCount))
    check('导航可见', ui.display === 'flex' && ui.visibility === 'visible', `${ui.display}/${ui.visibility}`)
    check('五个导航入口完整', JSON.stringify(ui.labels) === JSON.stringify(['首页', '附近', '订单', '消息', '我的']), JSON.stringify(ui.labels))
    check('五个入口均有路由', ui.hrefs.length === 5 && ui.hrefs.every(Boolean), JSON.stringify(ui.hrefs))
    check('导航在视口内', ui.rect && ui.rect.top >= 0 && ui.rect.bottom <= ui.viewport.h + 1,
      JSON.stringify(ui.rect))
    check('首页高亮正确', JSON.stringify(ui.active) === JSON.stringify(['首页']), JSON.stringify(ui.active))
    check('首页店铺卡片已加载', ui.shopCards > 0 && parseInt(ui.shopCount, 10) === ui.shopCards,
      `cards=${ui.shopCards} count=${ui.shopCount} empty=${ui.emptyTitle}`)

    // 真实点击「附近」→「首页」，验证导航不是只渲染不可交互
    await js(`document.querySelectorAll('.tabbar__item')[1].click()`)
    await sleep(900)
    const near = await js(`location.hash`)
    check('点击「附近」可跳转', near === '#/nearby', String(near))
    await js(`document.querySelectorAll('.tabbar__item')[0].click()`)
    await sleep(900)
    const back = await js(`location.hash + '|' + document.querySelectorAll('.tabbar').length`)
    check('点击「首页」可返回且导航保留', back === '#/|1', String(back))
    check('无运行时异常', errors.length === 0, errors.join('; '))

    const shot = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false })
    if (shot.result && shot.result.data) {
      fs.writeFileSync('D:/外卖/docs/screenshots/home-menu.png', Buffer.from(shot.result.data, 'base64'))
    }
    try { ws.close() } catch (e) {}
  } finally {
    const kill = () => { try { edge.kill() } catch (e) {} }
    kill(); await sleep(600); kill()
    try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  }

  console.log(`结果：${passed}/${passed + failed} 通过`)
  process.exit(failed ? 1 : 0)
}

main().catch(e => { console.error('FATAL', e.message); process.exit(1) })
