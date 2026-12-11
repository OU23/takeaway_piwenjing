<template>
  <div class="page page--notab">
    <NavBar title="客服与帮助" />
    <div class="page-body">
      <!-- 搜索：与分类筛选组合生效，后端统一处理 -->
      <div class="svc-search">
        <Icon name="search" :size="15" color="#9CA0A8" />
        <input
          v-model="keyword"
          class="svc-search__input"
          placeholder="搜索配送、退款、账号等问题"
          type="search"
          enterkeyhint="search"
          @input="onKeywordInput"
        />
        <button v-if="keyword" type="button" class="svc-search__clear" aria-label="清空搜索" @click="clearKeyword">
          <Icon name="close" :size="11" color="#9CA0A8" />
        </button>
      </div>

      <!-- 在线客服入口：会话页需要登录，未登录由路由守卫带回 -->
      <button type="button" class="svc-cs" @click="$router.push('/service/chat')">
        <span class="svc-cs__ico"><Icon name="service" :size="21" color="#fff" /></span>
        <span class="svc-cs__main">
          <span class="svc-cs__title">在线客服</span>
          <span class="svc-cs__sub">智能客服 7×24 在线 · 人工 09:00-22:00</span>
        </span>
        <span class="svc-cs__go">去咨询</span>
      </button>

      <!-- 分类筛选 -->
      <div class="svc-cats" role="tablist" aria-label="问题分类">
        <button
          v-for="c in categories"
          :key="c.key"
          type="button"
          class="svc-cat"
          :class="{ 'svc-cat--on': c.key === activeCat }"
          role="tab"
          :aria-selected="c.key === activeCat"
          @click="selectCat(c.key)"
        >
          {{ c.label }}<span v-if="c.count" class="svc-cat__n">{{ c.count }}</span>
        </button>
      </div>

      <!-- FAQ 四态：加载 / 错误 / 空 / 有数据 -->
      <div v-if="state === 'loading'" class="mt-12">
        <div v-for="i in 4" :key="i" class="skeleton svc-skeleton" />
      </div>

      <div v-else-if="state === 'error'" class="card mt-12 svc-state">
        <Icon name="alert" :size="28" color="#E5484D" />
        <div class="text-strong mt-8">帮助内容加载失败</div>
        <div class="text-aux mt-4">{{ errorMsg }}</div>
        <button class="btn btn--weak mt-8" :disabled="loading" @click="loadFaqs">
          {{ loading ? '重试中…' : '重新加载' }}
        </button>
      </div>

      <div v-else-if="state === 'empty'" class="card mt-12 svc-state">
        <Icon name="search" :size="28" color="#9CA0A8" />
        <div class="text-strong mt-8">没有找到相关问题</div>
        <div class="text-aux mt-4">换个关键词试试，或直接咨询在线客服</div>
        <button class="btn btn--weak mt-8" @click="$router.push('/service/chat')">去问客服</button>
      </div>

      <template v-else>
        <div v-for="f in faqs" :key="f.id" class="card svc-faq">
          <button type="button" class="svc-faq__q" :aria-expanded="openId === f.id" @click="toggleFaq(f.id)">
            <span class="svc-faq__qtext">
              <span v-if="f.hot" class="tag tag--promo">热门</span>{{ f.question }}
            </span>
            <Icon
              name="chevron"
              :size="14"
              color="#C4C7CE"
              class="svc-faq__arrow"
              :class="{ 'svc-faq__arrow--open': openId === f.id }"
            />
          </button>
          <div v-if="openId === f.id" class="svc-faq__a">{{ f.answer }}</div>
        </div>
      </template>

      <!-- 意见反馈：写入 complaint，运营后台「客诉管理」可见 -->
      <div class="card mt-12">
        <div class="card__title">
          <span>意见反馈</span>
          <small>提交后可查看处理进度</small>
        </div>

        <div class="svc-form__label">问题类型</div>
        <div class="svc-types">
          <button
            v-for="t in feedbackTypes"
            :key="t.value"
            type="button"
            class="svc-type"
            :class="{ 'svc-type--on': form.type === t.value }"
            @click="form.type = t.value"
          >
            {{ t.label }}
          </button>
        </div>

        <div class="svc-form__label">关联订单号 <span class="svc-form__opt">选填</span></div>
        <input v-model="form.orderNo" class="svc-input" placeholder="如 XG20261209123456" maxlength="32" />

        <div class="svc-form__label">问题描述</div>
        <textarea
          v-model="form.content"
          class="svc-textarea"
          rows="4"
          maxlength="200"
          placeholder="请描述遇到的问题（至少 5 个字），方便客服快速定位"
        />
        <div class="svc-form__foot">
          <span class="svc-form__count" :class="{ 'svc-form__count--warn': form.content.length > 180 }">
            {{ form.content.length }}/200
          </span>
          <button class="btn btn--primary btn--sm" :disabled="submitting" @click="onSubmit">
            {{ submitting ? '提交中…' : '提交反馈' }}
          </button>
        </div>
        <div v-if="formError" class="svc-form__err" role="alert">{{ formError }}</div>
      </div>

      <!-- 我的反馈：仅在有记录时展示，避免空块占位 -->
      <div v-if="feedbacks.length" class="card mt-12">
        <div class="card__title">
          <span>我的反馈</span>
          <small>最近 {{ feedbacks.length }} 条</small>
        </div>
        <div v-for="f in feedbacks" :key="f.id" class="svc-fb">
          <div class="row row--between">
            <span class="svc-fb__type">
              {{ f.typeLabel }}
              <span v-if="f.orderNo" class="svc-fb__order num">{{ f.orderNo }}</span>
            </span>
            <span class="tag" :class="statusClass(f.status)">{{ f.statusLabel }}</span>
          </div>
          <div class="svc-fb__content">{{ f.content }}</div>
          <div class="svc-fb__meta">{{ fmtTime(f.createdAt) }}</div>
          <div v-if="f.handleNote" class="svc-fb__note">客服回复：{{ f.handleNote }}</div>
        </div>
      </div>

      <div class="svc-foot">
        客服与帮助 · 数创星光外卖<br />
        紧急问题请优先使用在线客服
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, onUnmounted, reactive, ref } from 'vue'
import NavBar from '../components/NavBar.vue'
import Icon from '../components/Icon.vue'
import { getHelpFaqs, listMyFeedback, submitFeedback } from '../api'
import { toast } from '../api/http'
import { fmtTime } from '../utils/format'

const categories = ref([{ key: 'ALL', label: '全部', count: 0 }])
const faqs = ref([])
const activeCat = ref('ALL')
const keyword = ref('')
const state = ref('loading') // loading / error / empty / ready
const errorMsg = ref('')
const loading = ref(false)
const openId = ref(null)

let searchTimer = null

onMounted(() => {
  loadFaqs()
  loadFeedbacks()
})

onUnmounted(() => {
  if (searchTimer) clearTimeout(searchTimer)
})

async function loadFaqs() {
  state.value = 'loading'
  errorMsg.value = ''
  loading.value = true
  try {
    const r = await getHelpFaqs({
      keyword: keyword.value.trim() || undefined,
      category: activeCat.value
    })
    const d = r.data || {}
    categories.value = d.categories || categories.value
    faqs.value = d.faqs || []
    state.value = faqs.value.length ? 'ready' : 'empty'
  } catch (e) {
    faqs.value = []
    errorMsg.value = e?.message || '网络异常，请稍后重试'
    state.value = 'error'
  } finally {
    loading.value = false
  }
}

/** 输入即搜，300ms 防抖：避免每敲一个字都打一次接口 */
function onKeywordInput() {
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    openId.value = null
    loadFaqs()
  }, 300)
}

function clearKeyword() {
  keyword.value = ''
  onKeywordInput()
}

function selectCat(key) {
  if (activeCat.value === key) return
  activeCat.value = key
  openId.value = null
  loadFaqs()
}

/** 手风琴：同时只展开一条，避免长答案把列表撑得很长 */
function toggleFaq(id) {
  openId.value = openId.value === id ? null : id
}

/* ------------------------------ 意见反馈 ------------------------------ */
const feedbackTypes = [
  { value: 'DELAY', label: '配送超时' },
  { value: 'QUALITY', label: '餐品质量' },
  { value: 'REFUND', label: '退款问题' },
  { value: 'SERVICE', label: '服务态度' },
  { value: 'OTHER', label: '其他问题' }
]

const form = reactive({ type: 'DELAY', orderNo: '', content: '' })
const submitting = ref(false)
const formError = ref('')
const feedbacks = ref([])

async function loadFeedbacks() {
  try {
    const r = await listMyFeedback()
    feedbacks.value = r.data || []
  } catch (e) {
    // 次要信息：加载失败不打断帮助内容，用户仍可正常提问与提交
    feedbacks.value = []
  }
}

async function onSubmit() {
  formError.value = ''
  const content = form.content.trim()
  if (content.length < 5) {
    formError.value = '请至少填写 5 个字，方便客服定位问题'
    return
  }
  if (submitting.value) return
  submitting.value = true
  try {
    const r = await submitFeedback({
      type: form.type,
      orderNo: form.orderNo.trim() || undefined,
      content
    })
    // 服务端返回的工单直接插到列表顶部，无需整页刷新
    if (r.data) feedbacks.value.unshift(r.data)
    form.content = ''
    form.orderNo = ''
    toast('反馈已提交，客服会尽快处理', 'success')
  } catch (e) {
    formError.value = e?.message || '提交失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}

/** 状态色与后台客诉管理保持一致：待处理警示、处理中信息、已解决成功 */
function statusClass(s) {
  if (s === 'RESOLVED') return 'tag--success'
  if (s === 'HANDLING') return 'tag--info'
  if (s === 'CLOSED') return 'tag--plain'
  return 'tag--warn'
}
</script>

<style scoped>
/* ---------------- 搜索 ---------------- */
.svc-search {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 40px;
  padding: 0 12px;
  background: var(--bg-card);
  border: 1px solid var(--line-strong);
  border-radius: var(--r-btn);
}

.svc-search__input {
  flex: 1;
  min-width: 0;
  height: 100%;
  font-size: var(--fs-body);
  background: transparent;
}

.svc-search__input::placeholder {
  color: var(--t-3);
}

.svc-search__clear {
  flex: none;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: var(--bg-sunken);
  display: grid;
  place-items: center;
}

/* ---------------- 在线客服入口 ---------------- */
.svc-cs {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 10px;
  padding: 14px 12px;
  border-radius: var(--r-card);
  background: linear-gradient(135deg, #fff7ec 0%, #ffeadb 100%);
  border: 1px solid #ffd9b8;
  text-align: left;
}

.svc-cs:active {
  background: linear-gradient(135deg, #fff1e0 0%, #ffe0cb 100%);
}

.svc-cs__ico {
  flex: none;
  width: 42px;
  height: 42px;
  border-radius: 12px;
  background: var(--brand-grad);
  display: grid;
  place-items: center;
  box-shadow: 0 6px 14px rgba(245, 72, 31, .22);
}

.svc-cs__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.svc-cs__title {
  font-size: var(--fs-title);
  font-weight: var(--fw-title);
  color: var(--t-1);
}

.svc-cs__sub {
  font-size: var(--fs-aux);
  color: #a8642a;
}

.svc-cs__go {
  flex: none;
  padding: 5px 12px;
  border-radius: 20px;
  background: var(--brand-2);
  color: #fff;
  font-size: var(--fs-aux);
  font-weight: 600;
}

/* ---------------- 分类 ---------------- */
.svc-cats {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  padding: 12px 0 2px;
  scrollbar-width: none;
}

.svc-cats::-webkit-scrollbar {
  display: none;
}

.svc-cat {
  flex: none;
  padding: 6px 11px;
  border-radius: 16px;
  background: var(--bg-card);
  border: 1px solid var(--line-strong);
  font-size: var(--fs-aux);
  color: var(--t-2);
}

.svc-cat--on {
  background: #fff2e8;
  border-color: #ffcfae;
  color: var(--brand-3);
  font-weight: 600;
}

.svc-cat__n {
  margin-left: 3px;
  opacity: .65;
}

/* ---------------- FAQ ---------------- */
.svc-skeleton {
  height: 52px;
  border-radius: 10px;
  margin-bottom: 8px;
}

.svc-faq {
  padding: 0;
  overflow: hidden;
  margin-top: 8px;
}

.svc-faq__q {
  width: 100%;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  padding: 13px 12px;
  text-align: left;
}

.svc-faq__qtext {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-body);
  font-weight: 500;
  color: var(--t-1);
  line-height: 1.5;
}

.svc-faq__arrow {
  flex: none;
  margin-top: 3px;
  transition: transform .18s ease;
}

.svc-faq__arrow--open {
  transform: rotate(180deg);
}

.svc-faq__a {
  margin: 0 12px 13px;
  padding-top: 10px;
  border-top: 1px dashed var(--line-strong);
  font-size: 12px;
  color: var(--t-2);
  line-height: 1.75;
}

/* ---------------- 状态块 ---------------- */
.svc-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 32px 18px;
}

/* ---------------- 表单 ---------------- */
.svc-form__label {
  margin: 14px 0 6px;
  font-size: var(--fs-aux);
  font-weight: 600;
  color: var(--t-2);
}

.svc-form__label:first-of-type {
  margin-top: 4px;
}

.svc-form__opt {
  margin-left: 4px;
  font-weight: 400;
  color: var(--t-3);
}

.svc-types {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.svc-type {
  padding: 6px 10px;
  border-radius: 6px;
  background: var(--bg-sunken);
  border: 1px solid transparent;
  font-size: 12px;
  color: var(--t-2);
}

.svc-type--on {
  background: #fff2e8;
  border-color: #ffcfae;
  color: var(--brand-3);
  font-weight: 600;
}

.svc-input {
  width: 100%;
  height: 40px;
  padding: 0 11px;
  background: var(--bg-sunken);
  border-radius: var(--r-btn);
  font-size: var(--fs-body);
}

.svc-input::placeholder,
.svc-textarea::placeholder {
  color: var(--t-3);
}

.svc-textarea {
  width: 100%;
  min-height: 92px;
  padding: 10px 11px;
  background: var(--bg-sunken);
  border-radius: var(--r-btn);
  font-size: var(--fs-body);
  line-height: 1.6;
  resize: vertical;
}

.svc-form__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}

.svc-form__count {
  font-size: 11px;
  color: var(--t-3);
}

.svc-form__count--warn {
  color: var(--c-warn);
}

.svc-form__err {
  margin-top: 8px;
  font-size: 12px;
  color: var(--c-error);
}

/* ---------------- 我的反馈 ---------------- */
.svc-fb {
  padding: 12px 0;
  border-top: 1px solid var(--line);
}

.svc-fb:first-of-type {
  padding-top: 2px;
  border-top: none;
}

.svc-fb__type {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--t-1);
}

.svc-fb__order {
  margin-left: 6px;
  font-size: 10px;
  font-weight: 400;
  color: var(--t-3);
}

.svc-fb__content {
  margin-top: 6px;
  font-size: 12px;
  color: var(--t-2);
  line-height: 1.6;
}

.svc-fb__meta {
  margin-top: 6px;
  font-size: 11px;
  color: var(--t-3);
}

.svc-fb__note {
  margin-top: 8px;
  padding: 8px 10px;
  border-radius: 6px;
  background: #f2fbf8;
  font-size: 12px;
  color: #0e8c77;
  line-height: 1.6;
}

.svc-foot {
  margin: 18px 0 8px;
  text-align: center;
  font-size: 11px;
  color: var(--t-3);
  line-height: 1.7;
}
</style>
