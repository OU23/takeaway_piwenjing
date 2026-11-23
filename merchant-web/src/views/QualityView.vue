<template>
  <!-- 加载失败态：明确提示 + 重试，不显示误导性的空表单 -->
  <div v-if="loadError" class="load-error">
    <div class="load-error__icon">!</div>
    <div class="muted">品质数据加载失败：{{ loadError }}</div>
    <van-button size="small" type="primary" class="mt-12" @click="loadQuality">重新加载</van-button>
  </div>

  <div v-else-if="ready">
    <!-- 卫生评级 -->
    <van-cell-group inset title="卫生评级与承诺">
      <div class="grade-box">
        <div class="grade-box__badge" :class="'grade-box__badge--' + (form.grade || 'C')">{{ form.grade || 'C' }}</div>
        <div class="grade-picker">
          <button v-for="g in ['A','B','C']" :key="g" type="button"
                  class="grade-picker__btn" :class="{ 'grade-picker__btn--on': form.grade === g }"
                  @click="form.grade = g">{{ g }} 级</button>
        </div>
      </div>
      <van-field v-model="form.inspectOrg" label="检查机构" placeholder="如：市场监督管理局" />
      <van-field v-model="form.inspectDate" label="检查日期" placeholder="YYYY-MM-DD" />
      <div class="score-row">
        <div v-for="s in scoreFields" :key="s.key" class="score-row__item">
          <div class="score-row__label">{{ s.label }}</div>
          <van-stepper v-model="form[s.key]" :min="0" :max="5" :step="0.1" :decimal-length="1" theme="round" />
        </div>
      </div>
      <van-field v-model="form.promise" label="服务承诺" type="textarea" rows="2" autosize placeholder="向顾客承诺的品质说明" />
      <div style="padding: 12px 16px">
        <van-button type="primary" block round :loading="saving" @click="doSaveQuality">保存评级</van-button>
      </div>
    </van-cell-group>

    <!-- 后厨直播 -->
    <van-cell-group inset title="后厨直播" class="mt-12">
      <van-cell title="直播状态" :value="liveStatusLabel" />
      <van-field v-model="live.streamUrl" label="播放地址" placeholder="https://...m3u8（留空则未配置）" />
      <div class="live-actions">
        <van-button size="small" type="primary" :loading="liveSaving" @click="doLive(1)">开播</van-button>
        <van-button size="small" @click="doLive(2)">暂停</van-button>
        <van-button size="small" plain @click="doLive(0)">未开播</van-button>
      </div>
    </van-cell-group>

    <!-- 食材溯源 -->
    <van-cell-group inset title="食材溯源" class="mt-12">
      <div v-for="(t, i) in traces" :key="i" class="trace-item">
        <van-field v-model="t.ingredient" label="食材" placeholder="如：散养土鸡" />
        <van-field v-model="t.origin" label="产地" placeholder="如：山东潍坊" />
        <van-field v-model="t.supplier" label="供应商" placeholder="供应商名称" />
        <van-field v-model="t.batchNo" label="批次号" placeholder="如：B20269001" />
        <van-field v-model="t.inspectResult" label="检测结果" placeholder="合格 / 待检" />
        <van-field v-model="t.certNo" label="报告编号" placeholder="如：JC-2026-09001" />
        <van-button size="mini" plain type="danger" class="trace-del" @click="traces.splice(i, 1)">删除</van-button>
      </div>
      <div class="trace-actions">
        <van-button size="small" block @click="addTrace">+ 添加食材</van-button>
        <van-button size="small" block type="primary" :loading="traceSaving" @click="doSaveTraces">覆盖保存溯源</van-button>
      </div>
      <div class="muted trace-tip">保存将覆盖本店全部溯源文件（与后端覆盖式语义一致）</div>
    </van-cell-group>

    <!-- 改进任务单 -->
    <van-cell-group inset title="改进任务单" class="mt-12">
      <div v-if="!tasks.length" class="muted" style="padding: 16px">暂无改进任务</div>
      <div v-for="t in tasks" :key="t.id" class="task-item">
        <div class="task-item__head">
          <span class="text-strong">{{ t.title }}</span>
          <van-tag :type="t.status === 'DONE' ? 'success' : 'warning'">{{ statusLabel(t.status) }}</van-tag>
        </div>
        <div class="muted">{{ t.detail }}</div>
        <div class="muted">优先级 {{ t.priority }} · {{ fmtTime(t.createdAt) }}</div>
        <div v-if="t.result" class="task-item__result">处理结果：{{ t.result }}</div>
        <template v-if="t.status !== 'DONE'">
          <van-field v-model="handleResults[t.id]" placeholder="填写处理结果" class="task-item__input" />
          <div class="task-item__actions">
            <van-button size="mini" type="primary" @click="doHandle(t.id, 'DONE')">标记完成</van-button>
            <van-button size="mini" @click="doHandle(t.id, 'PROCESSING')">标记处理中</van-button>
          </div>
        </template>
      </div>
    </van-cell-group>
  </div>

  <van-loading v-else style="margin-top:45%;" vertical>加载中…</van-loading>
</template>

<script setup>
import { onMounted, reactive, ref, computed } from 'vue'
import { showToast } from 'vant'
import { merchantApi } from '../api/merchant'

const ready = ref(false)
const loadError = ref('')
const saving = ref(false)
const liveSaving = ref(false)
const traceSaving = ref(false)
const form = reactive({ grade: 'A', inspectOrg: '', inspectDate: '', hygieneScore: 5, envScore: 5, serviceScore: 5, promise: '', certified: 1 })
const live = reactive({ status: 0, streamUrl: '' })
const traces = ref([])
const tasks = ref([])
const handleResults = reactive({})
const scoreFields = [
  { key: 'hygieneScore', label: '卫生' },
  { key: 'envScore', label: '环境' },
  { key: 'serviceScore', label: '服务' }
]

const liveStatusLabel = computed(() => ({ 0: '未开播', 1: '直播中', 2: '已暂停' }[live.status] || '未知'))
function statusLabel(s) { return { PENDING: '待处理', PROCESSING: '处理中', DONE: '已完成' }[s] || s }
function fmtTime(v) { return v ? String(v).replace('T', ' ').slice(0, 16) : '' }

function applyQuality(q) {
  if (!q) return
  form.grade = q.grade || 'A'
  form.inspectOrg = q.inspectOrg || ''
  form.inspectDate = q.inspectDate || ''
  form.hygieneScore = Number(q.hygieneScore) || 5
  form.envScore = Number(q.envScore) || 5
  form.serviceScore = Number(q.serviceScore) || 5
  form.promise = q.promise || ''
  form.certified = q.certified ?? 1
}

function applyLive(l) {
  if (!l) return
  live.status = l.status || 0
  live.streamUrl = l.streamUrl || ''
}

function applyTraces(list) {
  traces.value = (list || []).map(t => ({
    ingredient: t.ingredient || '', origin: t.origin || '', supplier: t.supplier || '',
    batchNo: t.batchNo || '', inspectResult: t.inspectResult || '', certNo: t.certNo || ''
  }))
  if (!traces.value.length) addTrace()
}

function addTrace() {
  traces.value.push({ ingredient: '', origin: '', supplier: '', batchNo: '', inspectResult: '', certNo: '' })
}

/** 加载品质数据：失败进入错误态而非显示空表单，支持重试 */
async function loadQuality() {
  loadError.value = ''
  ready.value = false
  try {
    const r = await merchantApi.quality()
    applyQuality(r.quality)
    applyLive(r.quality?.live || r.live)
    applyTraces(r.quality?.traces || r.traces)
    tasks.value = r.tasks || []
    ready.value = true
  } catch (e) {
    loadError.value = e.message || '网络异常，请检查网络后重试'
  }
}

onMounted(loadQuality)

/* ---------- 字段校验：前端先挡一道，避免无效请求 ---------- */
const DATE_RE = /^\d{4}-\d{2}-\d{2}$/
const URL_RE = /^https?:\/\/\S+$/

function validateQuality() {
  if (!form.inspectOrg.trim()) { showToast('请填写检查机构'); return false }
  if (form.inspectDate && !DATE_RE.test(form.inspectDate.trim())) { showToast('检查日期格式应为 YYYY-MM-DD'); return false }
  if (form.promise && form.promise.length > 200) { showToast('服务承诺不能超过 200 字'); return false }
  return true
}

function validateLive() {
  if (live.status !== 0 && live.streamUrl.trim() && !URL_RE.test(live.streamUrl.trim())) {
    showToast('播放地址需以 http:// 或 https:// 开头'); return false
  }
  if (live.status === 1 && !live.streamUrl.trim()) { showToast('开播前请填写播放地址'); return false }
  return true
}

function validateTraces() {
  const valid = traces.value.filter(t => t.ingredient.trim())
  if (!valid.length) { showToast('请至少填写一条有效食材'); return false }
  for (const t of valid) {
    if (!t.origin.trim() || !t.supplier.trim()) { showToast('食材「' + t.ingredient.trim() + '」缺产地或供应商'); return false }
  }
  return true
}

async function doSaveQuality() {
  if (!validateQuality()) return
  saving.value = true
  try {
    await merchantApi.updateQuality({ ...form })
    showToast('评级已保存')
  } catch (e) {
    showToast(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function doLive(status) {
  // 仅开播(1)需要校验地址；暂停/关播不强制
  if (status === 1 && !validateLive()) return
  liveSaving.value = true
  try {
    const r = await merchantApi.updateLive({ status, streamUrl: live.streamUrl })
    live.status = r.status
    showToast('直播状态已更新')
  } catch (e) {
    showToast(e.message || '更新失败')
  } finally {
    liveSaving.value = false
  }
}

async function doSaveTraces() {
  if (!validateTraces()) return
  traceSaving.value = true
  try {
    await merchantApi.saveTraces(traces.value.filter(t => t.ingredient.trim()))
    showToast('溯源已保存')
  } catch (e) {
    showToast(e.message || '保存失败')
  } finally {
    traceSaving.value = false
  }
}

async function doHandle(id, status) {
  const result = (handleResults[id] || '').trim()
  if (!result) { showToast('请填写处理结果'); return }
  try {
    await merchantApi.handleTask(id, result, status)
    showToast('已更新任务')
    const r = await merchantApi.qualityTasks()
    tasks.value = r || []
  } catch (e) {
    showToast(e.message || '处理失败')
  }
}
</script>

<style scoped>
.mt-12 { margin-top: 12px; }
.muted { color: #969799; font-size: 12px; }
.load-error { display: flex; flex-direction: column; align-items: center; justify-content: center; min-height: 60vh; gap: 12px; text-align: center; padding: 24px; }
.load-error__icon { width: 44px; height: 44px; border-radius: 50%; background: #fff1f0; color: #f56c6c; display: flex; align-items: center; justify-content: center; font-size: 24px; font-weight: 700; }
.grade-box { display: flex; align-items: center; gap: 12px; padding: 12px 16px; }
.grade-box__badge { width: 42px; height: 42px; border-radius: 8px; color: #fff; font-size: 22px; font-weight: 800; display: flex; align-items: center; justify-content: center; background: #12bfa0; }
.grade-box__badge--b { background: #f5a623; }
.grade-box__badge--c { background: #969799; }
.grade-picker { display: flex; gap: 6px; }
.grade-picker__btn { border: 1px solid #dcdee0; background: #fff; border-radius: 14px; padding: 4px 10px; font-size: 12px; color: #646566; }
.grade-picker__btn--on { border-color: #12bfa0; color: #0f8a78; background: #e8f8f2; }
.score-row { display: flex; gap: 8px; padding: 10px 16px; }
.score-row__item { flex: 1; text-align: center; }
.score-row__label { font-size: 12px; color: #646566; margin-bottom: 4px; }
.live-actions, .trace-actions { display: flex; gap: 8px; padding: 12px 16px; }
.trace-item { border-bottom: 1px solid #ebedf0; padding-bottom: 8px; }
.trace-del { margin: 0 16px 8px; }
.trace-tip { padding: 0 16px 12px; }
.task-item { padding: 12px 16px; border-bottom: 1px solid #ebedf0; }
.task-item__head { display: flex; justify-content: space-between; align-items: center; gap: 8px; }
.task-item__result { margin-top: 6px; padding: 6px 8px; background: #f7f8fa; border-radius: 6px; font-size: 12px; }
.task-item__input { margin-top: 8px; }
.task-item__actions { display: flex; gap: 8px; margin-top: 6px; }
</style>
