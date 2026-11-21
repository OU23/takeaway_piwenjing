<template>
  <div>
    <div v-if="notice" class="msg">{{ notice }}</div>
    <div class="page-head">
      <div>
        <h2>商品图片自动补全</h2>
        <p class="muted">按菜名匹配图源并批量补图，仅处理无图或占位图商品；已有真实图不会覆盖</p>
      </div>
    </div>

    <div class="notice">
      <b>演示用途声明：</b>图片来自可插拔图源，版权归原作者所有。本功能仅用于本地演示与技术验证，
      不得商用或对外发布；上线前须整批替换为已授权素材。所有补图均记录来源、作者与许可，可在「来源留痕」中追溯。
    </div>

    <div class="card">
      <div class="row" style="gap:10px; flex-wrap:wrap">
        <button class="btn btn--ghost" :disabled="running" @click="start(true, false)">预览匹配（dryRun）</button>
        <button class="btn btn--primary" :disabled="running" @click="start(false, false)">开始批量补图</button>
        <button class="btn btn--ghost" :disabled="running" @click="start(false, true)">强制重配（含已有图）</button>
        <button v-if="running" class="btn btn--weak" @click="cancel">取消任务</button>
      </div>
      <div class="muted mt-8">任务单线程执行，批间礼貌延迟；请在预览确认后再正式补图。</div>
    </div>

    <div v-if="job" class="card mt-12">
      <div class="row row--between">
        <span class="text-strong">任务进度 #{{ job.id }}</span>
        <span class="tag" :class="job.status === 'DONE' ? 'tag--success' : 'tag--warn'">{{ statusLabel }}</span>
      </div>
      <div class="progress mt-12">
        <div class="progress__bar" :style="{ width: percent + '%' }"></div>
      </div>
      <div class="stats mt-12">
        <div><span class="muted">总数</span><b>{{ job.total }}</b></div>
        <div><span class="muted">已完成</span><b>{{ job.done }}</b></div>
        <div><span class="muted">成功</span><b class="ok">{{ job.success }}</b></div>
        <div><span class="muted">跳过</span><b>{{ job.skipped }}</b></div>
        <div><span class="muted">失败</span><b class="bad">{{ job.failed }}</b></div>
      </div>
      <div v-if="job.errors && job.errors !== '[]'" class="mt-12">
        <div class="text-strong">失败明细</div>
        <pre class="errors">{{ prettyErrors }}</pre>
      </div>
    </div>

    <div class="card mt-12">
      <div class="text-strong">来源留痕查询</div>
      <div class="row mt-8" style="gap:8px">
        <input v-model="dishId" class="input" placeholder="输入商品 ID" />
        <button class="btn btn--weak" :disabled="!dishId" @click="loadSource">查询</button>
      </div>
      <div v-if="sourceList.length" class="mt-12">
        <div v-for="s in sourceList" :key="s.id" class="source-row">
          <div class="row row--between">
            <span class="text-strong">{{ s.sourceName }} · {{ s.license }}</span>
            <span class="muted num">{{ fmtTime(s.createdAt) }}</span>
          </div>
          <div class="muted ellipsis">{{ s.sourcePage || s.sourceUrl }}</div>
          <div class="muted">对象键：{{ s.objectKey }}</div>
        </div>
      </div>
      <div v-else-if="queried" class="muted mt-8">该商品暂无补图留痕</div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { adminApi } from '../api/admin'

// 页面内消息条（后台未引入 UI 消息组件，避免新增依赖）
const notice = ref('')
function showMsg(text, ok = true) {
  notice.value = (ok ? '✓ ' : '✗ ') + text
  setTimeout(() => { if (notice.value.startsWith(ok ? '✓ ' : '✗ ')) notice.value = '' }, 3500)
}

const job = ref(null)
const dishId = ref('')
const sourceList = ref([])
const queried = ref(false)
let timer = null

const running = computed(() => job.value?.status === 'RUNNING')
const statusLabel = computed(() => ({ RUNNING: '进行中', DONE: '已完成', CANCELED: '已取消' }[job.value?.status] || '-'))
const percent = computed(() => job.value?.total ? Math.round(job.value.done / job.value.total * 100) : 0)
const prettyErrors = computed(() => {
  try { return JSON.stringify(JSON.parse(job.value?.errors || '[]'), null, 2) }
  catch (e) { return job.value?.errors || '' }
})
function fmtTime(v) { return v ? String(v).replace('T', ' ').slice(0, 19) : '' }

async function refresh() {
  try {
    const r = await adminApi.imageFillLatest()
    job.value = r.data || null
  } catch (e) { /* 静默 */ }
}

async function start(dryRun, force) {
  try {
    await adminApi.imageFillStart(dryRun, force)
    showMsg(dryRun ? '预览任务已启动' : '补图任务已启动')
    await refresh()
  } catch (e) {
    showMsg(e.message || '启动失败', false)
  }
}

async function cancel() {
  if (!job.value) return
  try {
    await adminApi.imageFillCancel(job.value.id)
    showMsg('已请求取消')
    await refresh()
  } catch (e) {
    showMsg(e.message || '取消失败', false)
  }
}

async function loadSource() {
  if (!dishId.value) return
  try {
    const r = await adminApi.imageSource(dishId.value)
    sourceList.value = r.data || []
    queried.value = true
  } catch (e) {
    showMsg(e.message || '查询失败', false)
  }
}

onMounted(() => {
  refresh()
  timer = setInterval(() => { if (running.value) refresh() }, 2000)
})
onUnmounted(() => { if (timer) clearInterval(timer) })
</script>

<style scoped>
.msg { background:#e8f8f2; color:#0f8a78; padding:8px 14px; border-radius:6px; margin-bottom:12px; font-size:13px; }
.msg { background:#e8f8f2; color:#0f8a78; padding:8px 14px; border-radius:6px; margin-bottom:12px; font-size:13px; }
.page-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
h2 { margin: 0; font-size: 18px; }
.muted { color: #909399; font-size: 13px; }
.mt-8 { margin-top: 8px; } .mt-12 { margin-top: 12px; }
.notice { background: #fff7e6; border: 1px solid #ffd591; color: #ad6800; border-radius: 6px; padding: 12px 16px; font-size: 13px; line-height: 1.7; }
.card { background: #fff; border: 1px solid #ebeef5; border-radius: 8px; padding: 16px; }
.text-strong { font-weight: 600; }
.row { display: flex; align-items: center; } .row--between { justify-content: space-between; }
.btn { padding: 8px 14px; border-radius: 6px; border: 1px solid #dcdfe6; background: #fff; cursor: pointer; font-size: 13px; }
.btn--primary { background: #409eff; border-color: #409eff; color: #fff; }
.btn--weak { background: #f4f4f5; }
.btn--ghost { background: #fff; }
.btn:disabled { opacity: .5; cursor: not-allowed; }
.tag { padding: 2px 8px; border-radius: 10px; font-size: 12px; background: #f4f4f5; }
.tag--success { background: #e8f8f2; color: #0f8a78; }
.tag--warn { background: #fff7e6; color: #ad6800; }
.progress { height: 8px; background: #f0f2f5; border-radius: 4px; overflow: hidden; }
.progress__bar { height: 100%; background: #409eff; transition: width .3s; }
.stats { display: flex; gap: 24px; }
.stats div { display: flex; flex-direction: column; gap: 4px; }
.stats b { font-size: 18px; }
.stats .ok { color: #12bfa0; } .stats .bad { color: #f56c6c; }
.errors { background: #f7f8fa; padding: 10px; border-radius: 6px; font-size: 12px; max-height: 200px; overflow: auto; }
.input { flex: 1; border: 1px solid #dcdfe6; border-radius: 6px; padding: 7px 10px; font-size: 13px; }
.source-row { padding: 10px 0; border-bottom: 1px solid #ebeef5; font-size: 13px; line-height: 1.6; }
.ellipsis { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
