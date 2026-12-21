/*
 * 轮询治理静态回归：确认客服会话与支付结果轮询使用可见性感知 + 指数退避 poller，
 * 不再使用固定 setInterval 持续打接口。
 *
 * 用法：node scripts/check-poll-governance.js
 */
const fs = require('fs')
const path = require('path')

const root = path.resolve(__dirname, '..')
const files = [
  'frontend/src/views/ServiceChatView.vue',
  'frontend/src/views/PayView.vue'
]
let passed = 0, failed = 0
const check = (name, ok, extra = '') => {
  if (ok) { passed++; console.log(`PASS ${name}`) }
  else { failed++; console.log(`FAIL ${name}${extra ? ' → ' + extra : ''}`) }
}

for (const rel of files) {
  const src = fs.readFileSync(path.join(root, rel), 'utf8')
  const label = path.basename(rel)
  check(`${label} 使用 createVisiblePoller`, src.includes('createVisiblePoller'))
  check(`${label} 配置 maxInterval`, /maxInterval:\s*\d+/.test(src))
  check(`${label} 无固定间隔轮询`, !/setInterval\((pollNew|checkNow)/.test(src))
}

const util = fs.readFileSync(path.join(root, 'frontend/src/utils/ui.js'), 'utf8')
check('poller 后台暂停', util.includes('document.hidden'))
check('poller 失败退避', util.includes('delay * 2') && util.includes('maxInterval'))
check('poller 回前台补拉', util.includes('visibilitychange') && util.includes('schedule(0)'))

console.log(`结果：${passed}/${passed + failed} 通过`)
process.exit(failed ? 1 : 0)
