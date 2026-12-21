<template>
  <div class="page page--notab exam-page">
    <NavBar title="外卖考试" />

    <div class="page-body">
      <div v-if="state === 'loading'" class="exam-loading">
        <div class="skeleton" style="height: 96px; border-radius: 10px" />
        <div v-for="i in 3" :key="i" class="skeleton mt-12" style="height: 84px; border-radius: 10px" />
      </div>

      <div v-else-if="state === 'error'" class="card exam-state">
        <Icon name="alert" :size="30" color="#E5484D" />
        <div class="text-strong mt-8">考试数据加载失败</div>
        <div class="text-aux mt-4">{{ errorMsg }}</div>
        <button class="btn btn--weak mt-12" @click="load">重新加载</button>
      </div>

      <!-- 答题态 -->
      <template v-else-if="state === 'questions'">
        <section class="exam-head">
          <div class="exam-head__title">外卖知识小测</div>
          <div class="exam-head__desc">
            共 {{ questions.length }} 题，每题 {{ firstScore }} 分。提交后自动评分，未作答按 0 分计。
          </div>
          <div class="exam-head__progress">
            <span>已答 {{ answeredCount }} / {{ questions.length }}</span>
            <div class="exam-head__bar"><i :style="{ width: progress + '%' }" /></div>
          </div>
        </section>

        <section v-for="(q, index) in questions" :key="q.id" class="card exam-q">
          <div class="exam-q__title">
            <span class="exam-q__no num">{{ index + 1 }}</span>
            <span>{{ q.stem }}</span>
          </div>
          <div class="exam-q__options">
            <button
              v-for="opt in q.options"
              :key="opt.key"
              type="button"
              class="exam-opt"
              :class="{ 'exam-opt--on': answers[q.id] === opt.key }"
              @click="choose(q.id, opt.key)"
            >
              <span class="exam-opt__key num">{{ opt.key }}</span>
              <span class="exam-opt__text">{{ opt.text }}</span>
            </button>
          </div>
        </section>

        <button class="btn btn--primary btn--block mt-16" :disabled="submitting" @click="onSubmit">
          {{ submitting ? '提交中…' : '提交考试' }}
        </button>
        <p class="exam-tip">每位用户只能提交一次，请确认后再提交。</p>
      </template>

      <!-- 结果态 -->
      <template v-else>
        <section class="card exam-result">
          <div class="exam-result__label">本次成绩</div>
          <div class="exam-result__score num">{{ result.score }}<small>/ {{ result.fullScore }}</small></div>
          <div class="exam-result__tag" :class="resultClass">{{ resultText }}</div>
          <div class="exam-result__stats">
            <div><b class="num">{{ result.correctCount }}</b><span>答对</span></div>
            <div><b class="num">{{ result.totalCount }}</b><span>总题数</span></div>
            <div><b class="num">{{ result.unansweredCount }}</b><span>未作答</span></div>
          </div>
          <div class="exam-result__time">提交时间：{{ formatTime(result.submittedAt) }}</div>
        </section>

        <div class="section-title mt-16">答题明细</div>
        <section v-for="(item, i) in result.items" :key="item.questionId" class="card exam-detail">
          <div class="exam-detail__head">
            <span class="exam-detail__no num">{{ i + 1 }}</span>
            <span class="exam-detail__stem">{{ item.stem }}</span>
            <span class="exam-detail__flag" :class="item.correct ? 'is-right' : 'is-wrong'">
              {{ item.correct ? '+' + item.gainedScore : '0' }}
            </span>
          </div>
          <div class="exam-detail__row">你的答案：<b>{{ item.userAnswer || '未作答' }}</b></div>
          <div class="exam-detail__row">正确答案：<b>{{ item.correctAnswer }}</b></div>
          <div v-if="item.explanation" class="exam-detail__exp">{{ item.explanation }}</div>
        </section>

        <div class="section-title mt-16">历史成绩</div>
        <section class="card exam-records">
          <div v-if="!records.length" class="text-aux">暂无其他成绩记录</div>
          <div v-for="r in records" :key="r.id" class="exam-records__row">
            <span class="num">{{ r.score }}/{{ r.fullScore }}</span>
            <span class="text-aux">{{ formatTime(r.submittedAt) }}</span>
          </div>
        </section>
      </template>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import NavBar from '../components/NavBar.vue'
import Icon from '../components/Icon.vue'
import { getExamQuestions, getExamResult, getExamRecords, submitExam } from '../api'
import { toast } from '../api/http'
import { confirmDialog } from '../utils/confirm'

defineOptions({ name: 'ExamView' })

const state = ref('loading') // loading / questions / result / error
const errorMsg = ref('')
const questions = ref([])
const answers = reactive({})
const result = ref(null)
const records = ref([])
const submitting = ref(false)

const answeredCount = computed(() => Object.keys(answers).filter(k => answers[k]).length)
const progress = computed(() => questions.value.length ? Math.round(answeredCount.value / questions.value.length * 100) : 0)
const firstScore = computed(() => questions.value[0]?.score || 0)
const resultClass = computed(() => {
  const ratio = result.value?.fullScore ? result.value.score / result.value.fullScore : 0
  return ratio >= 0.8 ? 'is-great' : ratio >= 0.6 ? 'is-pass' : 'is-low'
})
const resultText = computed(() => {
  const ratio = result.value?.fullScore ? result.value.score / result.value.fullScore : 0
  return ratio >= 0.8 ? '优秀' : ratio >= 0.6 ? '合格' : '继续加油'
})

onMounted(load)

async function load() {
  state.value = 'loading'
  errorMsg.value = ''
  try {
    const [r, q, rec] = await Promise.all([
      getExamResult(),
      getExamQuestions(),
      getExamRecords()
    ])
    records.value = rec.data || []
    questions.value = q.data || []
    if (r.data) {
      result.value = r.data
      state.value = 'result'
    } else {
      result.value = null
      state.value = 'questions'
    }
  } catch (e) {
    errorMsg.value = e?.message || '请稍后重试'
    state.value = 'error'
  }
}

function choose(questionId, key) {
  answers[questionId] = answers[questionId] === key ? '' : key
}

async function onSubmit() {
  const unanswered = questions.value.length - answeredCount.value
  if (unanswered > 0) {
    const ok = await confirmDialog({
      title: `还有 ${unanswered} 题未作答`,
      message: '未作答的题目将按 0 分计算，仍要提交吗？',
      confirmText: '提交',
      danger: true
    })
    if (!ok) return
  }

  submitting.value = true
  try {
    const payload = questions.value
      .filter(q => answers[q.id])
      .map(q => ({ questionId: q.id, optionKey: answers[q.id] }))
    const r = await submitExam(payload)
    result.value = r.data
    records.value = [{ ...r.data }, ...records.value]
    state.value = 'result'
    toast('提交成功，已自动评分', 'success')
  } catch (e) {
    // http 拦截器已提示；保持答题态，用户可查看已有成绩
    if (e?.message?.includes('重复提交')) await load()
  } finally {
    submitting.value = false
  }
}

function formatTime(value) {
  if (!value) return ''
  return String(value).replace('T', ' ').slice(0, 19)
}
</script>

<style scoped>
.exam-loading {
  padding-top: 4px;
}

.exam-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 32px 16px;
  text-align: center;
}

.exam-head {
  padding: 16px;
  border-radius: var(--r-card);
  background: var(--brand-head);
  color: #fff;
}

.exam-head__title {
  font-size: var(--fs-title-lg);
  font-weight: 700;
}

.exam-head__desc {
  margin-top: 6px;
  font-size: var(--fs-body);
  line-height: 1.6;
  color: rgba(255, 255, 255, .88);
}

.exam-head__progress {
  margin-top: 12px;
  font-size: var(--fs-aux);
}

.exam-head__bar {
  height: 4px;
  margin-top: 6px;
  border-radius: 2px;
  background: rgba(255, 255, 255, .32);
  overflow: hidden;
}

.exam-head__bar i {
  display: block;
  height: 100%;
  background: #fff;
  transition: width .2s ease;
}

.exam-q {
  padding: 14px;
}

.exam-q__title {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  font-size: var(--fs-body);
  font-weight: var(--fw-title);
  line-height: 1.6;
  color: var(--t-1);
}

.exam-q__no {
  flex: 0 0 20px;
  height: 20px;
  border-radius: 4px;
  background: var(--brand-grad);
  color: #fff;
  font-size: 11px;
  line-height: 20px;
  text-align: center;
}

.exam-q__options {
  display: grid;
  gap: 8px;
  margin-top: 12px;
}

.exam-opt {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  min-height: 42px;
  padding: 8px 10px;
  border: 1px solid var(--line-strong);
  border-radius: var(--r-btn);
  background: var(--bg-card);
  text-align: left;
  font-size: var(--fs-body);
  color: var(--t-1);
}

.exam-opt--on {
  border-color: var(--brand-2);
  background: rgba(255, 122, 26, .06);
  color: var(--brand-2);
}

.exam-opt__key {
  flex: 0 0 22px;
  height: 22px;
  border-radius: 4px;
  background: var(--bg-sunken);
  color: var(--t-2);
  line-height: 22px;
  text-align: center;
  font-weight: var(--fw-title);
}

.exam-opt--on .exam-opt__key {
  background: var(--brand-2);
  color: #fff;
}

.exam-opt__text {
  min-width: 0;
  line-height: 1.5;
}

.exam-tip {
  margin: 10px 0 0;
  text-align: center;
  font-size: var(--fs-aux);
  color: var(--t-3);
}

.exam-result {
  padding: 18px;
  text-align: center;
}

.exam-result__label {
  font-size: var(--fs-aux);
  color: var(--t-3);
}

.exam-result__score {
  margin-top: 4px;
  font-size: 38px;
  font-weight: 700;
  line-height: 1.2;
  color: var(--brand-2);
}

.exam-result__score small {
  margin-left: 6px;
  font-size: 14px;
  font-weight: 400;
  color: var(--t-3);
}

.exam-result__tag {
  display: inline-block;
  margin-top: 8px;
  padding: 3px 10px;
  border-radius: var(--r-tag);
  font-size: var(--fs-aux);
  font-weight: var(--fw-title);
}

.is-great { background: rgba(18, 191, 160, .12); color: var(--c-success); }
.is-pass { background: rgba(255, 149, 0, .12); color: var(--c-warn); }
.is-low { background: rgba(229, 72, 77, .10); color: var(--c-error); }

.exam-result__stats {
  display: flex;
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid var(--line);
}

.exam-result__stats div {
  flex: 1;
}

.exam-result__stats b {
  display: block;
  font-size: var(--fs-title);
}

.exam-result__stats span {
  font-size: var(--fs-aux);
  color: var(--t-3);
}

.exam-result__time {
  margin-top: 12px;
  font-size: var(--fs-aux);
  color: var(--t-3);
}

.exam-detail {
  padding: 14px;
}

.exam-detail__head {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.exam-detail__no {
  flex: 0 0 20px;
  height: 20px;
  border-radius: 4px;
  background: var(--bg-sunken);
  color: var(--t-2);
  font-size: 11px;
  line-height: 20px;
  text-align: center;
}

.exam-detail__stem {
  flex: 1;
  font-size: var(--fs-body);
  font-weight: var(--fw-title);
  line-height: 1.6;
}

.exam-detail__flag {
  flex: 0 0 auto;
  font-size: var(--fs-body);
  font-weight: var(--fw-title);
}

.is-right { color: var(--c-success); }
.is-wrong { color: var(--c-error); }

.exam-detail__row {
  margin-top: 8px;
  font-size: var(--fs-body);
  color: var(--t-2);
}

.exam-detail__exp {
  margin-top: 8px;
  padding: 8px 10px;
  border-radius: var(--r-btn);
  background: var(--bg-sunken);
  font-size: var(--fs-aux);
  line-height: 1.6;
  color: var(--t-2);
}

.exam-records {
  padding: 12px 14px;
}

.exam-records__row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 8px 0;
  border-bottom: 1px solid var(--line);
  font-size: var(--fs-body);
}

.exam-records__row:last-child {
  border-bottom: none;
}
</style>
