/*
 * 外卖考试前端回归：真实注册用户 → 答题（留 1 题未答）→ 未答确认 → 提交 → 结果页 → 刷新后成绩仍在。
 *
 * 用法：node scripts/check-exam.js
 * 退出码：0=全部通过，1=存在失败
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const WEB = 'http://127.0.0.1:5173'
const API_PORT = 8090
const PORT = 9401
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PROFILE = path.join(os.tmpdir(), 'xg-exam-check-' + process.pid)
const sleep = ms => new Promise(r => setTimeout(r, ms))
let passed = 0, failed = 0
const check = (name, ok, extra = '') => {
  if (ok) { passed++; console.log(`PASS ${name}`) }
  else { failed++; console.log(`FAIL ${name}${extra ? ' → ' + extra : ''}`) }
}

function api(p, method = 'GET', body = null) {
  return new Promise((res, rej) => {
    const payload = body ? JSON.stringify(body) : null
    const r = http.request({
      host: '127.0.0.1', port: API_PORT, path: '/api/v1' + p, method,
      headers: payload ? { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(payload) } : {}
    }, x => {
      let b = ''; x.on('data', c => b += c)
      x.on('end', () => { try { res(JSON.parse(b)) } catch (e) { res(b) } })
    })
    r.on('error', rej)
    if (payload) r.write(payload)
    r.end()
  })
}

function req(p, method = 'GET') {
  return new Promise((res, rej) => {
    const r = http.request({ host: '127.0.0.1', port: PORT, path: p, method }, x => {
      let b = ''; x.on('data', c => b += c)
      x.on('end', () => { try { res(JSON.parse(b)) } catch (e) { res(b) } })
    }); r.on('error', rej); r.end()
  })
}

async function main() {
  // 注册独立考生，避免 demo 用户已提交影响验证
  const suffix = Date.now().toString().slice(-8)
  const phone = '139' + suffix
  const username = 'exam' + suffix
  await api('/auth/sms/code', 'POST', { phone })
  const reg = await api('/auth/register', 'POST', {
    username, email: `${username}@test.com`, phone, code: '8888', password: 'Test1234'
  })
  const token = reg?.data?.token || ''
  check('注册独立考生成功', !!token, JSON.stringify(reg).slice(0, 160))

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
    const snapshot = async () => JSON.parse(await js(`JSON.stringify((function(){
      return {
        hash:location.hash,
        questions:document.querySelectorAll('.exam-q').length,
        selected:document.querySelectorAll('.exam-opt--on').length,
        progress:document.querySelector('.exam-head__progress span')?.textContent.trim() || '',
        confirm:document.querySelector('.cf-sheet__title')?.textContent.trim() || '',
        result:document.querySelectorAll('.exam-result').length,
        score:document.querySelector('.exam-result__score')?.textContent.trim() || '',
        details:document.querySelectorAll('.exam-detail').length,
        records:document.querySelectorAll('.exam-records__row').length,
        body:document.body.innerText.slice(0,80)
      };
    })())`))

    await send('Runtime.enable'); await send('Page.enable')
    await send('Emulation.setDeviceMetricsOverride', { width: 390, height: 844, deviceScaleFactor: 1, mobile: true })
    await send('Page.addScriptToEvaluateOnNewDocument', {
      source: `try{localStorage.setItem('xg_auth_token', ${JSON.stringify(token)})}catch(e){}`
    })
    await send('Page.navigate', { url: `${WEB}/#/exam` })
    await sleep(3500)

    const before = await snapshot()
    check('考试页可达', before.hash === '#/exam', before.hash)
    check('题目完整渲染', before.questions === 5, String(before.questions))
    check('初始进度为 0/5', before.progress.includes('0 / 5'), before.progress)

    // 前 4 题各选一个选项，第 5 题留空
    await js(`(function(){
      var cards=[].slice.call(document.querySelectorAll('.exam-q'));
      cards.slice(0,4).forEach(function(c){ c.querySelector('.exam-opt').click() });
    })()`)
    await sleep(500)
    const answered = await snapshot()
    check('已答 4 题', answered.selected === 4 && answered.progress.includes('4 / 5'), JSON.stringify(answered))

    await js(`(function(){
      var b=[].slice.call(document.querySelectorAll('button')).find(function(x){return x.textContent.includes('提交考试')});
      if(b) b.click();
    })()`)
    await sleep(600)
    const confirm = await snapshot()
    check('未答完弹出确认', confirm.confirm.includes('1 题未作答'), confirm.confirm)

    await js(`document.querySelector('.cf-btn--ok')?.click()`)
    await sleep(2500)
    const after = await snapshot()
    check('提交后显示结果页', after.result === 1, JSON.stringify(after).slice(0, 160))
    check('结果包含分数', /\d+\s*\/\s*100/.test(after.score), after.score)
    check('答题明细 5 条', after.details === 5, String(after.details))
    check('历史成绩 1 条', after.records === 1, String(after.records))
    const shot = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false })
    if (shot.result && shot.result.data) fs.writeFileSync('D:/外卖/docs/screenshots/exam-result.png', Buffer.from(shot.result.data, 'base64'))

    // 刷新后仍应显示成绩，不再显示题目（重复提交防护）
    await send('Page.reload', { ignoreCache: true })
    await sleep(3200)
    const reloaded = await snapshot()
    check('刷新后成绩保留', reloaded.result === 1 && reloaded.questions === 0, JSON.stringify(reloaded).slice(0, 160))
    check('无运行时异常', errors.length === 0, errors.join('; '))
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
