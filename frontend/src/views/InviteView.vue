<template>
  <div class="page page--notab">
    <NavBar title="邀请有礼" />
    <div class="page-body">
      <!-- 邀请卡：码与动作放最显眼位置，用户进来第一眼就能分享 -->
      <div class="inv-hero">
        <div class="inv-hero__title">邀请好友 一起赚</div>
        <div class="inv-hero__sub">好友注册即得奖励，完成首单再得一笔</div>

        <div v-if="state === 'loading'" class="skeleton inv-hero__skeleton" />
        <template v-else-if="state === 'ready'">
          <div class="inv-hero__code">
            <span class="inv-hero__code-label">我的邀请码</span>
            <span class="inv-hero__code-value num">{{ summary.code }}</span>
          </div>
          <div class="inv-hero__actions">
            <button type="button" class="inv-hero__btn" @click="copyCode">复制邀请码</button>
            <button type="button" class="inv-hero__btn inv-hero__btn--solid" @click="share">
              分享邀请链接
            </button>
          </div>
        </template>
        <div v-else class="inv-hero__error">
          邀请信息加载失败
          <button type="button" class="inv-hero__retry" @click="loadSummary">重试</button>
        </div>
      </div>

      <!-- 数据卡 -->
      <div class="card inv-stats">
        <div class="inv-stat">
          <div class="num inv-stat__n">{{ summary.invitedCount || 0 }}</div>
          <span>已邀请</span>
        </div>
        <div class="inv-stat">
          <div class="num inv-stat__n inv-stat__n--money">¥{{ yuan(summary.totalReward || 0) }}</div>
          <span>已到账</span>
        </div>
        <div class="inv-stat">
          <div class="num inv-stat__n">{{ summary.boundCount || 0 }}</div>
          <span>待发奖</span>
        </div>
      </div>

      <!-- 进度 -->
      <div class="card mt-12">
        <div class="row row--between">
          <span class="text-strong">奖励发放进度</span>
          <span class="text-aux">
            {{ summary.rewardedCount || 0 }} / {{ summary.invitedCount || 0 }} 人已到账
          </span>
        </div>
        <div class="inv-progress">
          <i :style="{ width: progressPercent + '%' }" />
        </div>
        <div class="text-aux mt-8">
          <template v-if="summary.dailyRemain === -1">今日奖励次数不限</template>
          <template v-else>今日还可获得 {{ summary.dailyRemain || 0 }} 次邀请奖励</template>
          <template v-if="summary.pendingReward > 0">
            · 待发放 ¥{{ yuan(summary.pendingReward) }}
          </template>
          <template v-if="summary.revokedReward > 0">
            · 已回退 ¥{{ yuan(summary.revokedReward) }}
          </template>
        </div>
      </div>

      <!-- 规则 -->
      <div v-if="summary.rules && summary.rules.length" class="card mt-12">
        <div class="card__title">
          <span>奖励规则</span>
          <small>奖励以余额形式实时发放</small>
        </div>
        <div v-for="r in summary.rules" :key="r.ruleKey" class="inv-rule">
          <div class="inv-rule__name">{{ r.name }}</div>
          <div class="inv-rule__desc">
            {{ r.triggerLabel }} · 你得
            <b>¥{{ yuan(r.inviterReward) }}</b>，好友得
            <b>¥{{ yuan(r.inviteeReward) }}</b>
          </div>
          <div class="inv-rule__limit">
            {{ r.dailyLimit > 0 ? `每日最多 ${r.dailyLimit} 次` : '每日不限' }} ·
            {{ r.totalLimit > 0 ? `累计最多 ${r.totalLimit} 次` : '累计不限' }}
          </div>
        </div>
      </div>

      <!-- 阶梯奖励进度 -->
      <div v-if="milestones.length" class="card mt-12">
        <div class="card__title">
          <span>邀请阶梯</span>
          <small>达标自动发放至钱包</small>
        </div>
        <div v-for="m in milestones" :key="m.id" class="inv-ms">
          <div class="row row--between">
            <span class="text-strong">{{ m.name }}</span>
            <span class="tag" :class="m.granted ? 'tag--success' : (m.achieved ? 'tag--warn' : 'tag--plain')">
              {{ m.granted ? '已到账' : (m.achieved ? '待发放' : '未解锁') }}
            </span>
          </div>
          <div class="text-aux mt-4">有效邀请 {{ m.currentCount }} / {{ m.threshold }} 人 · 奖励 ¥{{ yuan(m.reward) }}</div>
          <div class="inv-ms__bar">
            <i :style="{ width: Math.min(100, Math.round((m.currentCount || 0) / m.threshold * 100)) + '%' }" />
          </div>
        </div>
      </div>

      <!-- 邀请排行榜 -->
      <div v-if="ranking.length" class="card mt-12">
        <div class="card__title">
          <span>邀请排行</span>
          <small>按有效邀请人数</small>
        </div>
        <div v-for="r in ranking" :key="r.userId" class="inv-rank" :class="{ 'inv-rank--me': r.me }">
          <span class="inv-rank__no num">{{ r.rank }}</span>
          <span class="inv-rank__name">{{ r.nickname }}<b v-if="r.me">（我）</b></span>
          <span class="inv-rank__count num">{{ r.inviteCount }} 人</span>
        </div>
      </div>

      <!-- 记录 / 明细 -->
      <div class="inv-tabs" role="tablist">
        <button
          type="button"
          class="inv-tab"
          :class="{ 'inv-tab--on': tab === 'relations' }"
          role="tab"
          :aria-selected="tab === 'relations'"
          @click="switchTab('relations')"
        >
          邀请记录
          <span v-if="relations.length" class="inv-tab__n">{{ relations.length }}</span>
        </button>
        <button
          type="button"
          class="inv-tab"
          :class="{ 'inv-tab--on': tab === 'rewards' }"
          role="tab"
          :aria-selected="tab === 'rewards'"
          @click="switchTab('rewards')"
        >
          奖励明细
          <span v-if="rewards.length" class="inv-tab__n">{{ rewards.length }}</span>
        </button>
      </div>

      <div v-if="listState === 'loading'" class="mt-12">
        <div v-for="i in 3" :key="i" class="skeleton inv-row-skeleton" />
      </div>

      <div v-else-if="listState === 'error'" class="card mt-12 inv-state">
        <Icon name="alert" :size="28" color="#E5484D" />
        <div class="text-strong mt-8">列表加载失败</div>
        <div class="text-aux mt-4">{{ listError }}</div>
        <button class="btn btn--weak mt-8" :disabled="listLoading" @click="loadList">
          {{ listLoading ? '重试中…' : '重新加载' }}
        </button>
      </div>

      <template v-else-if="tab === 'relations'">
        <EmptyState
          v-if="!relations.length"
          icon="gift"
          title="还没有邀请好友"
          desc="把邀请码分享给好友，对方注册成功后奖励自动到账"
          action="复制邀请链接"
          @action="share"
        />
        <div v-for="r in relations" :key="r.id" class="card mt-12 inv-row">
          <div class="row row--between">
            <span class="text-strong">{{ r.inviteeName }}</span>
            <span class="tag" :class="tagOf(r.status)">{{ r.statusLabel }}</span>
          </div>
          <div class="text-aux mt-4">{{ fmtTime(r.createdAt) }} 注册</div>
          <div class="inv-row__money">
            你已得 <b>¥{{ yuan(r.inviterReward) }}</b>
            <span class="text-aux">· 好友得 ¥{{ yuan(r.inviteeReward) }}</span>
          </div>
          <div v-if="r.revokeReason" class="inv-row__note inv-row__note--revoke">
            回退原因：{{ r.revokeReason }}
          </div>
        </div>
      </template>

      <template v-else>
        <EmptyState
          v-if="!rewards.length"
          icon="wallet"
          title="暂无奖励记录"
          desc="好友注册或完成首单后，这里会显示每一笔奖励的状态"
          action="去邀请"
          @action="share"
        />
        <div v-for="r in rewards" :key="r.id" class="card mt-12 inv-row">
          <div class="row row--between">
            <span class="text-strong">{{ r.ruleName }}</span>
            <span class="tag" :class="tagOf(r.status)">{{ r.statusLabel }}</span>
          </div>
          <div class="inv-row__money">
            <b
              class="num"
              :class="{
                'inv-row__money--plus': r.status === 'GRANTED',
                'inv-row__money--minus': r.status === 'REVOKED'
              }"
            >
              {{ r.status === 'REVOKED' ? '-' : '+' }}¥{{ yuan(r.amount) }}
            </b>
            <span class="text-aux">{{ r.roleLabel }} · {{ r.friendName || '好友' }}</span>
          </div>
          <div class="text-aux mt-4">{{ fmtTime(r.grantAt || r.createdAt) }}</div>
          <div v-if="r.failReason" class="inv-row__note">{{ r.failReason }}</div>
          <div v-if="r.status === 'REVOKED' && r.revokedAmount != null" class="inv-row__note inv-row__note--revoke">
            实际扣回 ¥{{ yuan(r.revokedAmount) }}
          </div>
        </div>
      </template>

      <div class="inv-foot">
        奖励实时发放至钱包余额，可在「我的」查看<br />
        如发现异常邀请，平台有权撤销奖励
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import NavBar from '../components/NavBar.vue'
import Icon from '../components/Icon.vue'
import EmptyState from '../components/EmptyState.vue'
import { getInviteMilestones, getInviteRanking, getInviteRelations, getInviteRewards, getInviteSummary } from '../api'
import { toast } from '../api/http'
import { fmtTime, yuan } from '../utils/format'

const summary = ref({})
const relations = ref([])
const rewards = ref([])
const milestones = ref([])
const ranking = ref([])
const state = ref('loading') // loading / ready / error
const listState = ref('loading') // loading / ready / error
const listError = ref('')
const listLoading = ref(false)
const tab = ref('relations')

const progressPercent = computed(() => {
  const total = summary.value.invitedCount || 0
  const done = summary.value.rewardedCount || 0
  if (!total) return 0
  return Math.min(100, Math.round((done / total) * 100))
})

onMounted(async () => {
  await Promise.all([loadSummary(), loadList(), loadExtras()])
})

async function loadSummary() {
  state.value = 'loading'
  try {
    const r = await getInviteSummary()
    summary.value = r.data || {}
    state.value = 'ready'
  } catch (e) {
    state.value = 'error'
    toast(e?.message || '邀请信息加载失败', 'error')
  }
}

/** 记录与明细一次拉齐：数据量小，切 Tab 不再请求，交互更跟手 */
async function loadList() {
  listState.value = 'loading'
  listError.value = ''
  listLoading.value = true
  try {
    const [rel, rew] = await Promise.all([
      getInviteRelations({ pageNum: 1, pageSize: 100 }),
      getInviteRewards({})
    ])
    relations.value = rel.data?.list || []
    rewards.value = rew.data || []
    listState.value = 'ready'
  } catch (e) {
    listError.value = e?.message || '网络异常，请稍后重试'
    listState.value = 'error'
  } finally {
    listLoading.value = false
  }
}

/** 阶梯进度与排行榜属于增强信息，加载失败不影响主页面 */
async function loadExtras() {
  try {
    const [ms, rk] = await Promise.all([getInviteMilestones(), getInviteRanking(10)])
    milestones.value = ms.data || []
    ranking.value = rk.data || []
  } catch (e) {
    milestones.value = []
    ranking.value = []
  }
}

function switchTab(t) {
  tab.value = t
}

/** 完整邀请链接：后端只给相对路径，域名由前端拼，换部署地址不用改配置 */
function fullLink() {
  if (!summary.value.inviteLink) return ''
  return window.location.origin + summary.value.inviteLink
}

async function copyCode() {
  if (!summary.value.code) return
  await copyText(summary.value.code, '邀请码已复制')
}

async function share() {
  const url = fullLink()
  if (!url) {
    toast('邀请链接还没生成，请稍后重试', 'error')
    return
  }
  // 支持系统分享就调起，不支持则回落到复制链接
  if (navigator.share) {
    try {
      await navigator.share({
        title: '邀请有礼 · 数创星光外卖',
        text: `用我的邀请码 ${summary.value.code} 注册，你我都有奖励`,
        url
      })
      return
    } catch (e) {
      // 用户取消分享不算失败，静默回落
      if (e && e.name === 'AbortError') return
    }
  }
  await copyText(url, '邀请链接已复制')
}

async function copyText(text, tip) {
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text)
    } else {
      // 非安全上下文 / 旧 WebView 降级
      const ta = document.createElement('textarea')
      ta.value = text
      ta.style.position = 'fixed'
      ta.style.opacity = '0'
      document.body.appendChild(ta)
      ta.select()
      document.execCommand('copy')
      document.body.removeChild(ta)
    }
    toast(tip, 'success')
  } catch (e) {
    toast('复制失败，请长按手动复制', 'error')
  }
}

/** 状态色：到账成功、待处理警示、失败红色、其余中性 */
function tagOf(s) {
  if (s === 'REWARDED' || s === 'GRANTED') return 'tag--success'
  if (s === 'BOUND' || s === 'PENDING') return 'tag--warn'
  if (s === 'FAILED') return 'tag--error'
  return 'tag--plain'
}
</script>

<style scoped>
/* ---------------- 邀请卡 ---------------- */
.inv-hero {
  position: relative;
  padding: 18px 14px 14px;
  border-radius: var(--r-card);
  background: var(--brand-grad);
  color: #fff;
  box-shadow: var(--sh-brand);
  overflow: hidden;
}

/* 右上角装饰光斑：纯装饰，不参与布局 */
.inv-hero::after {
  content: '';
  position: absolute;
  top: -46px;
  right: -30px;
  width: 120px;
  height: 120px;
  border-radius: 50%;
  background: rgba(255, 255, 255, .18);
  pointer-events: none;
}

.inv-hero__title {
  font-size: 19px;
  font-weight: 600;
  letter-spacing: .5px;
}

.inv-hero__sub {
  margin-top: 5px;
  font-size: var(--fs-aux);
  opacity: .92;
}

.inv-hero__skeleton {
  height: 64px;
  margin-top: 14px;
  border-radius: 8px;
  background: rgba(255, 255, 255, .25);
}

.inv-hero__code {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-top: 14px;
  padding: 10px 12px;
  border-radius: 8px;
  background: rgba(255, 255, 255, .18);
  border: 1px dashed rgba(255, 255, 255, .5);
}

.inv-hero__code-label {
  font-size: 10px;
  opacity: .9;
}

.inv-hero__code-value {
  font-size: 22px;
  font-weight: 600;
  letter-spacing: 3px;
}

.inv-hero__actions {
  position: relative;
  z-index: 1;
  display: flex;
  gap: 8px;
  margin-top: 12px;
}

.inv-hero__btn {
  flex: 1;
  height: 36px;
  border-radius: 18px;
  border: 1px solid rgba(255, 255, 255, .7);
  background: rgba(255, 255, 255, .16);
  color: #fff;
  font-size: 12px;
  font-weight: 600;
}

.inv-hero__btn--solid {
  background: #fff;
  border-color: #fff;
  color: var(--brand-3);
}

.inv-hero__btn:active {
  opacity: .86;
}

.inv-hero__error {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 14px;
  font-size: 12px;
}

.inv-hero__retry {
  padding: 3px 10px;
  border-radius: 12px;
  background: rgba(255, 255, 255, .22);
  border: 1px solid rgba(255, 255, 255, .6);
  color: #fff;
  font-size: 11px;
}

/* ---------------- 数据卡 ---------------- */
.inv-stats {
  display: flex;
  margin-top: 10px;
}

.inv-stat {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
}

.inv-stat + .inv-stat {
  border-left: 1px solid var(--line);
}

.inv-stat span {
  font-size: var(--fs-aux);
  color: var(--t-3);
}

.inv-stat__n {
  font-size: 19px;
  font-weight: 600;
  color: var(--t-1);
}

.inv-stat__n--money {
  color: var(--c-price);
}

/* ---------------- 进度 ---------------- */
.inv-progress {
  height: 6px;
  margin-top: 10px;
  border-radius: 3px;
  background: var(--bg-sunken);
  overflow: hidden;
}

.inv-progress i {
  display: block;
  height: 100%;
  border-radius: 3px;
  background: var(--brand-grad);
  transition: width .3s ease;
}

/* ---------------- 规则 ---------------- */
.inv-rule {
  padding: 10px 0;
  border-top: 1px solid var(--line);
}

.inv-rule:first-of-type {
  border-top: none;
  padding-top: 2px;
}

.inv-rule__name {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--t-1);
}

.inv-rule__desc {
  margin-top: 4px;
  font-size: 12px;
  color: var(--t-2);
}

.inv-rule__desc b {
  color: var(--c-price);
}

.inv-rule__limit {
  margin-top: 3px;
  font-size: 11px;
  color: var(--t-3);
}

/* ---------------- Tabs ---------------- */
.inv-tabs {
  display: flex;
  gap: 8px;
  margin-top: 14px;
}

.inv-tab {
  flex: 1;
  height: 36px;
  border-radius: 8px;
  background: var(--bg-card);
  border: 1px solid var(--line-strong);
  font-size: var(--fs-body);
  color: var(--t-2);
}

.inv-tab--on {
  background: #fff2e8;
  border-color: #ffcfae;
  color: var(--brand-3);
  font-weight: 600;
}

.inv-tab__n {
  margin-left: 4px;
  font-size: 11px;
  opacity: .7;
}

/* ---------------- 列表 ---------------- */
.inv-row-skeleton {
  height: 78px;
  border-radius: 10px;
  margin-bottom: 8px;
}

.inv-row {
  padding: 12px;
}

.inv-row__money {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-top: 8px;
  font-size: 12px;
  color: var(--t-2);
}

.inv-row__money b {
  font-size: 15px;
  color: var(--t-1);
}

.inv-row__money--plus {
  color: var(--c-price);
}

.inv-row__money--minus {
  color: var(--t-3);
}

.inv-row__note {
  margin-top: 8px;
  padding: 7px 9px;
  border-radius: 6px;
  background: var(--bg-sunken);
  font-size: 11px;
  color: var(--t-2);
  line-height: 1.5;
}

.inv-row__note--revoke {
  background: #fdecec;
  color: #b23a3d;
}

.inv-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 30px 18px;
}

/* ---------------- 阶梯与排行 ---------------- */
.inv-ms {
  padding: 10px 0;
  border-top: 1px solid var(--line);
}

.inv-ms:first-of-type {
  border-top: none;
  padding-top: 2px;
}

.inv-ms__bar {
  height: 5px;
  margin-top: 8px;
  border-radius: 3px;
  background: var(--bg-sunken);
  overflow: hidden;
}

.inv-ms__bar i {
  display: block;
  height: 100%;
  border-radius: 3px;
  background: var(--brand-grad);
  transition: width .3s ease;
}

.inv-rank {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 0;
  border-top: 1px solid var(--line);
}

.inv-rank:first-of-type {
  border-top: none;
}

.inv-rank--me {
  margin: 0 -6px;
  padding: 9px 6px;
  border-radius: 6px;
  background: #fff7ec;
}

.inv-rank__no {
  flex: none;
  width: 22px;
  height: 22px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: var(--bg-sunken);
  font-size: 11px;
  color: var(--t-2);
}

.inv-rank--me .inv-rank__no {
  background: var(--brand-2);
  color: #fff;
}

.inv-rank__name {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  color: var(--t-1);
}

.inv-rank__name b {
  color: var(--brand-3);
}

.inv-rank__count {
  flex: none;
  font-size: 12px;
  color: var(--t-2);
}

.inv-foot {
  margin: 16px 0 8px;
  text-align: center;
  font-size: 11px;
  color: var(--t-3);
  line-height: 1.7;
}
</style>
