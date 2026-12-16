/*
 * 首页接口失败回归：模拟 /home 与 /shops 同时 503，确认页面显示错误态而不是
 * 「空白轮播 + 附近 0 家」；恢复接口后点击重试，确认数据与轮播重新出现。
 *
 * 用法：node scripts/check-home-load-error.js
 * 退出码：0=全部通过，1=存在失败
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const URL = 'http://127.0.0.1:5173/#/'
const PORT = 9393
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PROFILE = path.join(os.tmpdir(), 'xg-home-error-check-' + process.pid)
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
    let n = 0; const pending = new Map()
    let failApi = true
    let hangApi = false
    let failFirstBatch = false
    let failCount = 0

    const errorBody = Buffer.from(JSON.stringify({ code: 500, message: '模拟接口失败' })).toString('base64')
    ws.onmessage = e => {
      const m = JSON.parse(e.data)
      if (m.method === 'Fetch.requestPaused') {
        // 挂起模式：故意不响应，模拟请求卡住
        if (hangApi) return
        const shouldFail = failFirstBatch ? (++failCount <= 2) : failApi
        const params = shouldFail
          ? { requestId: m.params.requestId, responseCode: 503,
              responseHeaders: [{ name: 'Content-Type', value: 'application/json; charset=utf-8' }],
              body: errorBody }
          : { requestId: m.params.requestId }
        ws.send(JSON.stringify({
          id: ++n,
          method: failApi ? 'Fetch.fulfillRequest' : 'Fetch.continueRequest',
          params
        }))
      }
      if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id) }
    }
    const send = (method, params = {}) => new Promise(r => {
      const i = ++n; pending.set(i, r); ws.send(JSON.stringify({ id: i, method, params }))
    })
    const js = async expr => {
      const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true, awaitPromise: true })
      return r.result && r.result.result ? r.result.result.value : undefined
    }
    const snapshot = async () => JSON.parse(await js(`JSON.stringify((function(){
      var emptyTitle=document.querySelector('.empty__title');
      return {
        hash:location.hash,
        banners:document.querySelectorAll('.banners .banner').length,
        bannerShell:document.querySelectorAll('.banners').length,
        categoryCards:document.querySelectorAll('.home-categories').length,
        shopCards:document.querySelectorAll('.rc').length,
        errorBanner:document.querySelectorAll('.home-fetch-error').length,
        errorText:document.querySelector('.home-fetch-error')?.innerText.trim() || '',
        emptyTitle:emptyTitle?emptyTitle.textContent.trim():'',
        shopCount:(document.querySelector('.section-title small')?.textContent || '').trim(),
        ready:!document.querySelector('.skeleton')
      };
    })())`))

    await send('Runtime.enable')
    await send('Page.enable')
    await send('Fetch.enable', {
      patterns: [
        { urlPattern: '*api/v1/home*', requestStage: 'Request' },
        { urlPattern: '*api/v1/shops*', requestStage: 'Request' }
      ]
    })
    await send('Page.navigate', { url: URL })
    await sleep(5000)

    const bad = await snapshot()
    check('接口失败时页面已结束加载态', bad.ready === true, JSON.stringify(bad))
    check('接口失败时不留空白轮播壳', bad.bannerShell === 0 && bad.banners === 0,
      `shell=${bad.bannerShell} banners=${bad.banners}`)
    check('接口失败时不留空白分类卡', bad.categoryCards === 0, String(bad.categoryCards))
    check('显示可见的加载失败提示', bad.errorBanner === 1 && bad.errorText.includes('数据加载失败'), bad.errorText)
    check('空态区分「失败」与「无门店」', bad.emptyTitle === '数据加载失败', bad.emptyTitle)
    const shot1 = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false })
    if (shot1.result && shot1.result.data) {
      fs.writeFileSync('D:/外卖/docs/screenshots/home-load-error.png', Buffer.from(shot1.result.data, 'base64'))
    }

    // 恢复接口并点击错误提示里的重试
    failApi = false
    const clicked = await js(`(function(){
      var b=document.querySelector('.home-fetch-error button');
      if(!b) return false; b.click(); return true;
    })()`)
    check('错误态提供可点击重试', clicked === true)
    await sleep(5500)

    const good = await snapshot()
    check('重试后轮播恢复', good.banners >= 3, JSON.stringify(good))
    check('重试后分类卡恢复', good.categoryCards === 1, String(good.categoryCards))
    check('重试后门店列表恢复', parseInt(good.shopCount, 10) > 0, good.shopCount)
    check('重试后错误提示消失', good.errorBanner === 0, String(good.errorBanner))
    const shot2 = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false })
    if (shot2.result && shot2.result.data) {
      fs.writeFileSync('D:/外卖/docs/screenshots/home-load-recovered.png', Buffer.from(shot2.result.data, 'base64'))
    }

    // 第三种场景：首轮失败、自动重试成功，用户不应看到错误条
    failFirstBatch = true
    failCount = 0
    await send('Page.reload', { ignoreCache: true })
    await sleep(4500)
    const auto = await snapshot()
    check('首轮失败自动重试后无错误条', auto.errorBanner === 0, String(auto.errorBanner))
    check('首轮失败自动重试后店铺恢复', auto.shopCards > 0, JSON.stringify(auto))

    // 第四种场景：请求一直挂起，页面必须在两次超时后退出骨架态并给出重试入口
    failFirstBatch = false
    hangApi = true
    await send('Page.reload', { ignoreCache: true })
    await sleep(19000)
    const hung = await snapshot()
    check('请求挂起时不会永远停在骨架态', hung.ready === true, JSON.stringify(hung))
    check('请求挂起时显示可重试错误态', hung.errorBanner === 1, String(hung.errorBanner))
    const shot3 = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false })
    if (shot3.result && shot3.result.data) {
      fs.writeFileSync('D:/外卖/docs/screenshots/home-load-timeout.png', Buffer.from(shot3.result.data, 'base64'))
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
