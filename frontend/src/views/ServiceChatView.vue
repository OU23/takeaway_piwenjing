<template>
  <div class="page page--notab chat-page">
    <NavBar title="在线客服">
      <template #extra>
        <span class="chat-online"><i />在线</span>
      </template>
    </NavBar>

    <!-- 消息区：整页固定，仅此区域滚动，输入框始终可见 -->
    <div ref="scrollEl" class="chat-body">
      <div v-if="state === 'loading'" class="chat-skeletons">
        <div v-for="i in 3" :key="i" class="skeleton chat-skeleton" />
      </div>

      <div v-else-if="state === 'error'" class="chat-error">
        <Icon name="alert" :size="28" color="#E5484D" />
        <div class="text-strong mt-8">会话加载失败</div>
        <div class="text-aux mt-4">{{ errorMsg }}</div>
        <button class="btn btn--weak mt-8" :disabled="loading" @click="load">
          {{ loading ? '重试中…' : '重新加载' }}
        </button>
      </div>

      <template v-else>
        <div class="chat-hint">客服会话已加密保存，请勿发送银行卡等敏感信息</div>

        <div v-for="m in messages" :key="m.id">
          <!-- 系统提示居中 -->
          <div v-if="m.senderType === 'SYSTEM'" class="chat-sys">{{ m.content }}</div>

          <div v-else class="chat-row" :class="{ 'chat-row--me': m.senderType === 'USER' }">
            <div v-if="m.senderType !== 'USER'" class="chat-avatar">
              <Icon name="service" :size="15" color="#fff" />
            </div>
            <div class="chat-bubble-wrap">
              <div v-if="m.senderType !== 'USER'" class="chat-name">{{ m.senderName }}</div>
              <div class="chat-bubble">{{ m.content }}</div>
              <div class="chat-time">{{ clock(m.createdAt) }}</div>
            </div>
          </div>
        </div>
      </template>
    </div>

    <!-- 快捷问题：仅在会话刚开始时露出，避免长期占位 -->
    <div v-if="state === 'ready' && messages.length <= 1" class="chat-quick">
      <button v-for="q in quickQuestions" :key="q" type="button" class="chat-quick__item" @click="onSend(q)">
        {{ q }}
      </button>
    </div>

    <!-- 输入区 -->
    <div class="chat-input">
      <input
        v-model="draft"
        class="chat-input__field"
        placeholder="请输入问题，回复「人工」转接客服"
        maxlength="500"
        enterkeyhint="send"
        @keyup.enter="onSend()"
      />
      <button
        type="button"
        class="chat-input__send"
        :disabled="sending || !draft.trim()"
        @click="onSend()"
      >
        {{ sending ? '发送中' : '发送' }}
      </button>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onMounted, onUnmounted, ref } from 'vue'
import NavBar from '../components/NavBar.vue'
import Icon from '../components/Icon.vue'
import { getCsConversation, pollCsMessages, sendCsMessage } from '../api'
import { toast } from '../api/http'
import { createVisiblePoller } from '../utils/ui'

const POLL_MS = 5000

const messages = ref([])
const state = ref('loading') // loading / error / ready
const errorMsg = ref('')
const loading = ref(false)
const sending = ref(false)
const draft = ref('')
const scrollEl = ref(null)

let poller = null

const quickQuestions = ['我的订单还没送到', '如何申请退款', '可以修改配送地址吗', '转人工客服']

onMounted(() => {
  load()
  startPoll()
})

onUnmounted(stopPoll)

async function load() {
  state.value = 'loading'
  errorMsg.value = ''
  loading.value = true
  try {
    const r = await getCsConversation()
    messages.value = r.data?.messages || []
    state.value = 'ready'
    await nextTick()
    scrollToBottom(true)
  } catch (e) {
    errorMsg.value = e?.message || '网络异常，请稍后重试'
    state.value = 'error'
  } finally {
    loading.value = false
  }
}

/** 发消息：用户消息与智能客服应答同时返回，直接追加，不等轮询 */
async function onSend(text) {
  const content = (typeof text === 'string' ? text : draft.value).trim()
  if (!content || sending.value) return
  sending.value = true
  const backup = draft.value
  if (typeof text !== 'string') draft.value = ''
  try {
    const r = await sendCsMessage(content)
    appendMessages([r.data?.userMessage, r.data?.reply].filter(Boolean))
    await nextTick()
    scrollToBottom()
  } catch (e) {
    // 失败还原草稿，用户不用重打
    if (typeof text !== 'string') draft.value = backup
    toast(e?.message || '发送失败，请重试', 'error')
  } finally {
    sending.value = false
  }
}

/** 追加并去重：发送返回与轮询可能拿到同一条消息 */
function appendMessages(list) {
  if (!list.length) return
  const ids = new Set(messages.value.map((m) => String(m.id)))
  const add = list.filter((m) => !ids.has(String(m.id)))
  if (add.length) messages.value = messages.value.concat(add)
}

function startPoll() {
  stopPoll()
  poller = createVisiblePoller(pollNew, {
    interval: POLL_MS,
    maxInterval: 30000,
    immediate: true
  })
  poller.start()
}

function stopPoll() {
  if (!poller) return
  poller.stop()
  poller = null
}

/** 增量轮询：可见性暂停与失败退避由 createVisiblePoller 统一处理 */
async function pollNew() {
  if (state.value !== 'ready') return
  const last = messages.value[messages.value.length - 1]
  const r = await pollCsMessages(last ? last.id : 0)
  const list = r.data || []
  if (list.length) {
    appendMessages(list)
    await nextTick()
    scrollToBottom()
  }
}

function scrollToBottom(instant) {
  const el = scrollEl.value
  if (!el) return
  el.scrollTo({ top: el.scrollHeight, behavior: instant ? 'auto' : 'smooth' })
}

function clock(v) {
  if (!v) return ''
  const d = new Date(v)
  if (Number.isNaN(d.getTime())) return ''
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
}
</script>

<style scoped>
/* 聊天页固定视口高度：NavBar + 可滚动消息区 + 输入区 */
.chat-page {
  height: 100vh;
  height: 100dvh;
  padding-bottom: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--bg-page);
}

.chat-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 12px var(--sp-page) 14px;
  -webkit-overflow-scrolling: touch;
}

.chat-skeletons {
  padding-top: 4px;
}

.chat-skeleton {
  height: 54px;
  border-radius: 12px;
  margin-bottom: 14px;
}

.chat-error {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 48px 18px 0;
}

.chat-hint {
  margin: 0 auto 14px;
  max-width: 300px;
  padding: 6px 10px;
  border-radius: 6px;
  background: rgba(23, 24, 26, .05);
  font-size: 10px;
  color: var(--t-3);
  text-align: center;
  line-height: 1.5;
}

/* ---------------- 在线状态 ---------------- */
.chat-online {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  color: var(--c-success);
}

.chat-online i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--c-success);
}

/* ---------------- 消息气泡 ---------------- */
.chat-sys {
  margin: 10px 0;
  text-align: center;
  font-size: 11px;
  color: var(--t-3);
}

.chat-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 14px;
}

.chat-row--me {
  flex-direction: row-reverse;
}

.chat-avatar {
  flex: none;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: var(--brand-grad);
  display: grid;
  place-items: center;
  box-shadow: 0 3px 8px rgba(245, 72, 31, .18);
}

.chat-bubble-wrap {
  max-width: 76%;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.chat-row--me .chat-bubble-wrap {
  align-items: flex-end;
}

.chat-name {
  font-size: 10px;
  color: var(--t-3);
  padding-left: 2px;
}

.chat-bubble {
  padding: 9px 12px;
  border-radius: 12px;
  border-top-left-radius: 4px;
  background: var(--bg-card);
  box-shadow: var(--sh-light);
  font-size: 13px;
  line-height: 1.6;
  color: var(--t-1);
  word-break: break-word;
  white-space: pre-wrap;
}

.chat-row--me .chat-bubble {
  border-radius: 12px;
  border-top-right-radius: 4px;
  background: var(--brand-grad);
  color: #fff;
  box-shadow: 0 4px 12px rgba(245, 72, 31, .18);
}

.chat-time {
  font-size: 10px;
  color: var(--t-3);
  padding: 0 2px;
}

/* ---------------- 快捷问题 ---------------- */
.chat-quick {
  flex: none;
  display: flex;
  gap: 8px;
  overflow-x: auto;
  padding: 8px var(--sp-page) 2px;
  background: var(--bg-card);
  scrollbar-width: none;
}

.chat-quick::-webkit-scrollbar {
  display: none;
}

.chat-quick__item {
  flex: none;
  padding: 6px 11px;
  border-radius: 16px;
  border: 1px solid var(--line-strong);
  background: var(--bg-page);
  font-size: var(--fs-aux);
  color: var(--t-2);
}

.chat-quick__item:active {
  background: #fff2e8;
  border-color: #ffcfae;
  color: var(--brand-3);
}

/* ---------------- 输入区 ---------------- */
.chat-input {
  flex: none;
  display: flex;
  gap: 8px;
  padding: 8px var(--sp-page) calc(8px + env(safe-area-inset-bottom, 0px));
  background: var(--bg-card);
  border-top: 1px solid var(--line);
}

.chat-input__field {
  flex: 1;
  min-width: 0;
  height: 40px;
  padding: 0 12px;
  border-radius: 20px;
  background: var(--bg-sunken);
  font-size: 13px;
}

.chat-input__field::placeholder {
  color: var(--t-3);
}

.chat-input__send {
  flex: none;
  height: 40px;
  padding: 0 16px;
  border-radius: 20px;
  background: var(--brand-2);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
}

.chat-input__send:disabled {
  background: #e4e6ea;
  color: #9ca0a8;
}
</style>
