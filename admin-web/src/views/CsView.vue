<template>
  <div>
    <div class="page-head">
      <div>
        <h2>客服会话</h2>
        <div class="sub">用户端「客服与帮助」的在线咨询 · 回复后用户端 5 秒内可见</div>
      </div>
      <div class="cs-filters">
        <input
          v-model="keyword"
          class="input"
          placeholder="搜索用户或消息内容"
          @keyup.enter="loadConversations"
        />
        <select v-model="status" class="select" @change="loadConversations">
          <option value="ALL">全部状态</option>
          <option value="OPEN">进行中</option>
          <option value="CLOSED">已结束</option>
        </select>
        <button class="btn" @click="loadConversations">刷新</button>
      </div>
    </div>

    <div v-if="error" class="notice">{{ error }}</div>

    <div class="cs-layout">
      <!-- 会话列表 -->
      <div class="card cs-list">
        <div class="cs-list__head">
          <b>会话</b>
          <span class="muted">共 {{ total }} 个</span>
        </div>
        <div v-if="!listReady" class="spin">加载中…</div>
        <template v-else>
          <button
            v-for="c in conversations"
            :key="c.id"
            type="button"
            class="cs-item"
            :class="{ 'cs-item--on': String(c.id) === String(activeId) }"
            @click="openConversation(c)"
          >
            <div class="cs-item__top">
              <span class="cs-item__name">{{ c.userName || '用户' + c.id }}</span>
              <span v-if="c.unreadAdmin" class="cs-item__badge">{{ c.unreadAdmin }}</span>
            </div>
            <div class="cs-item__last ellipsis">{{ c.lastMessage || '（暂无消息）' }}</div>
            <div class="cs-item__time">{{ fmtClock(c.lastMessageAt || c.createdAt) }}</div>
          </button>
          <div v-if="!conversations.length" class="empty">暂无客服会话</div>
        </template>
      </div>

      <!-- 消息与回复 -->
      <div class="card cs-chat">
        <template v-if="activeId">
          <div class="cs-chat__head">
            <div class="cs-chat__who">
              <b>{{ activeConv?.userName || '会话' }}</b>
              <span class="muted num">#{{ activeId }}</span>
            </div>
            <span class="tag" :class="activeConv?.status === 'OPEN' ? 'tag--success' : 'tag--info'">
              {{ activeConv?.status === 'OPEN' ? '进行中' : '已结束' }}
            </span>
          </div>

          <div ref="msgEl" class="cs-chat__body">
            <div v-if="msgLoading" class="spin">加载中…</div>
            <template v-else>
              <div
                v-for="m in messages"
                :key="m.id"
                class="cs-msg"
                :class="'cs-msg--' + (m.senderType || '').toLowerCase()"
              >
                <div class="cs-msg__meta">
                  <span>{{ m.senderName || m.senderType }}</span>
                  <span class="muted">{{ fmtClock(m.createdAt) }}</span>
                </div>
                <div class="cs-msg__bubble">{{ m.content }}</div>
              </div>
              <div v-if="!messages.length" class="empty">暂无消息</div>
            </template>
          </div>

          <div class="cs-chat__input">
            <textarea
              v-model="reply"
              class="input cs-reply"
              rows="3"
              maxlength="500"
              placeholder="输入回复内容，Ctrl + Enter 发送"
              @keydown.ctrl.enter="sendReply"
            />
            <div class="cs-chat__actions">
              <span class="muted">{{ reply.length }}/500</span>
              <button class="btn btn--primary" :disabled="sending || !reply.trim()" @click="sendReply">
                {{ sending ? '发送中…' : '发送回复' }}
              </button>
            </div>
          </div>
        </template>
        <div v-else class="cs-empty">
          <div class="cs-empty__icon">💬</div>
          <p class="muted">从左侧选择一个会话开始回复</p>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onMounted, onUnmounted, ref } from 'vue'
import { adminApi } from '../api/admin'

const conversations = ref([])
const total = ref(0)
const listReady = ref(false)
const error = ref('')
const keyword = ref('')
const status = ref('ALL')

const activeId = ref(null)
const activeConv = ref(null)
const messages = ref([])
const msgLoading = ref(false)
const reply = ref('')
const sending = ref(false)
const msgEl = ref(null)

let pollTimer = null

onMounted(() => {
  loadConversations()
  startPoll()
})

onUnmounted(stopPoll)

async function loadConversations() {
  try {
    const r = await adminApi.csConversations({
      status: status.value,
      keyword: keyword.value.trim() || undefined,
      pageNum: 1,
      pageSize: 50
    })
    conversations.value = r.data?.list || []
    total.value = r.data?.total || 0
    // 选中项的未读数与最后消息可能已变化，用最新列表覆盖，避免右侧头部信息过期
    if (activeId.value) {
      const cur = conversations.value.find((c) => String(c.id) === String(activeId.value))
      if (cur) activeConv.value = cur
    }
    error.value = ''
  } catch (e) {
    error.value = e.message || '会话加载失败'
    conversations.value = []
  } finally {
    listReady.value = true
  }
}

async function openConversation(c) {
  activeId.value = c.id
  activeConv.value = c
  reply.value = ''
  msgLoading.value = true
  try {
    const r = await adminApi.csMessages({ conversationId: c.id })
    messages.value = r.data || []
    // 打开即视为已读：本地清零并刷新列表，让红点立刻消失
    if (c.unreadAdmin) {
      c.unreadAdmin = 0
      loadConversations()
    }
  } catch (e) {
    error.value = e.message || '消息加载失败'
    messages.value = []
  } finally {
    // 先关加载态让消息真正渲染，再滚动到底；否则 scrollHeight 还是骨架高度，会停在顶部
    msgLoading.value = false
    await nextTick()
    scrollBottom()
  }
}

/** 8 秒轮询：用户端新消息与列表未读数都靠它刷新 */
async function pollMessages() {
  if (!activeId.value) return
  const last = messages.value[messages.value.length - 1]
  try {
    const r = await adminApi.csMessages({
      conversationId: activeId.value,
      afterId: last ? last.id : 0
    })
    const list = r.data || []
    if (list.length) {
      const ids = new Set(messages.value.map((m) => String(m.id)))
      const add = list.filter((m) => !ids.has(String(m.id)))
      if (add.length) {
        messages.value = messages.value.concat(add)
        await nextTick()
        scrollBottom()
      }
    }
  } catch (e) {
    // 轮询失败静默：下一轮继续
  }
}

async function sendReply() {
  const content = reply.value.trim()
  if (!content || sending.value || !activeId.value) return
  sending.value = true
  try {
    const r = await adminApi.csReply(activeId.value, content)
    if (r.data) {
      messages.value = messages.value.concat([r.data])
      reply.value = ''
      await nextTick()
      scrollBottom()
      loadConversations()
    }
  } catch (e) {
    error.value = e.message || '回复失败'
  } finally {
    sending.value = false
  }
}

function startPoll() {
  stopPoll()
  pollTimer = setInterval(() => {
    if (document.visibilityState !== 'visible') return
    loadConversations()
    pollMessages()
  }, 8000)
}

function stopPoll() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

function scrollBottom() {
  const el = msgEl.value
  if (el) el.scrollTop = el.scrollHeight
}

function fmtClock(v) {
  if (!v) return ''
  const d = new Date(v)
  if (Number.isNaN(d.getTime())) return ''
  const p = (n) => String(n).padStart(2, '0')
  return `${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}
</script>

<style scoped>
.cs-filters {
  display: flex;
  align-items: center;
  gap: 10px;
}

.cs-filters .input {
  width: 220px;
}

.cs-layout {
  display: grid;
  grid-template-columns: 300px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

/* ---------------- 会话列表 ---------------- */
.cs-list {
  padding: 0;
  overflow-y: auto;
  max-height: calc(100vh - var(--topbar-h) - 110px);
  display: flex;
  flex-direction: column;
}

.cs-list__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 14px;
  border-bottom: 1px solid var(--line);
  flex: none;
}

.cs-item {
  display: block;
  width: 100%;
  padding: 12px 14px;
  border-bottom: 1px solid var(--line);
  text-align: left;
  background: transparent;
  transition: background .15s ease;
}

.cs-item:hover {
  background: var(--panel-2, #fafbfc);
}

.cs-item--on {
  background: var(--primary-weak);
  box-shadow: inset 3px 0 0 var(--primary);
}

.cs-item__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.cs-item__name {
  font-weight: 600;
  color: var(--text-1);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cs-item__badge {
  flex: none;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 9px;
  background: var(--danger);
  color: #fff;
  font-size: 11px;
  line-height: 18px;
  text-align: center;
}

.cs-item__last {
  margin-top: 5px;
  font-size: 12px;
  color: var(--text-2);
}

.cs-item__time {
  margin-top: 5px;
  font-size: 11px;
  color: var(--text-3);
}

/* ---------------- 消息区 ---------------- */
.cs-chat {
  display: flex;
  flex-direction: column;
  padding: 0;
  overflow: hidden;
  min-height: calc(100vh - var(--topbar-h) - 110px);
  max-height: calc(100vh - var(--topbar-h) - 110px);
}

.cs-chat__head {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 12px 14px;
  border-bottom: 1px solid var(--line);
}

.cs-chat__who {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}

.cs-chat__who .muted {
  font-size: 11px;
}

.cs-chat__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  /* 右侧多留 4px：垂直滚动条占位后，用户气泡不会紧贴甚至压到滚动条 */
  padding: 14px 18px 14px 14px;
  background: var(--panel-2, #fafbfc);
}

.cs-msg {
  margin-bottom: 14px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
}

.cs-msg--user {
  align-items: flex-end;
}

.cs-msg__meta {
  display: flex;
  gap: 8px;
  margin-bottom: 4px;
  font-size: 11px;
  color: var(--text-3);
}

.cs-msg__bubble {
  max-width: 74%;
  padding: 9px 12px;
  border-radius: 10px;
  background: var(--panel);
  border: 1px solid var(--line);
  font-size: 13px;
  line-height: 1.65;
  color: var(--text-1);
  white-space: pre-wrap;
  word-break: break-word;
}

.cs-msg--user .cs-msg__bubble {
  background: var(--primary-weak);
  border-color: #ffd9bd;
}

.cs-msg--system .cs-msg__bubble {
  background: var(--bg);
  color: var(--text-2);
  border-style: dashed;
}

.cs-chat__input {
  flex: none;
  padding: 12px 14px;
  border-top: 1px solid var(--line);
  background: var(--panel);
}

.cs-reply {
  width: 100%;
  resize: vertical;
  min-height: 68px;
  line-height: 1.6;
}

.cs-chat__actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}

.cs-chat__actions .muted {
  font-size: 11px;
}

/* ---------------- 空态 ---------------- */
.cs-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 360px;
}

.cs-empty__icon {
  font-size: 34px;
  opacity: .55;
}

@media (max-width: 1024px) {
  .cs-layout {
    grid-template-columns: 1fr;
  }

  .cs-list {
    max-height: 260px;
  }

  .cs-chat {
    min-height: 460px;
    max-height: none;
  }

  .cs-filters .input {
    width: 160px;
  }
}
</style>
