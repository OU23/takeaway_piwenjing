<template>
  <div>
    <div class="page-head">
      <div>
        <h2>邀请有礼</h2>
        <div class="sub">规则配置 · 关系风控 · 奖励明细；改规则只影响之后新产生的奖励</div>
      </div>
      <button class="btn" @click="loadAll">刷新</button>
    </div>

    <div v-if="error" class="notice">{{ error }}</div>
    <div v-if="tip" class="tip-ok">{{ tip }}</div>

    <!-- 统计卡 -->
    <div class="stat-grid">
      <div class="card stat">
        <div class="stat__n">{{ stats.totalRelations || 0 }}</div>
        <div class="stat__l">邀请关系</div>
      </div>
      <div class="card stat">
        <div class="stat__n">{{ stats.rewardedCount || 0 }}</div>
        <div class="stat__l">已发奖</div>
      </div>
      <div class="card stat">
        <div class="stat__n">{{ stats.boundCount || 0 }}</div>
        <div class="stat__l">待发奖</div>
      </div>
      <div class="card stat">
        <div class="stat__n stat__n--danger">{{ stats.revokedCount || 0 }}</div>
        <div class="stat__l">已回退</div>
      </div>
      <div class="card stat">
        <div class="stat__n stat__n--money">¥{{ money(stats.grantedAmount) }}</div>
        <div class="stat__l">发放总额</div>
      </div>
      <div class="card stat">
        <div class="stat__n">¥{{ money(stats.revokedAmount) }}</div>
        <div class="stat__l">已扣回</div>
      </div>
      <div class="card stat">
        <div class="stat__n">{{ stats.todayRelations || 0 }}</div>
        <div class="stat__l">今日新增</div>
      </div>
      <div class="card stat">
        <div class="stat__n stat__n--danger">{{ stats.failedCount || 0 }}</div>
        <div class="stat__l">失败待处理</div>
      </div>
    </div>

    <!-- Tab -->
    <div class="tabs">
      <button class="tab" :class="{ active: tab === 'rules' }" @click="tab = 'rules'">规则配置</button>
      <button class="tab" :class="{ active: tab === 'relations' }" @click="tab = 'relations'">邀请关系</button>
      <button class="tab" :class="{ active: tab === 'rewards' }" @click="tab = 'rewards'">奖励明细</button>
    </div>

    <!-- 规则配置 -->
    <div v-if="tab === 'rules'" class="card">
      <div v-if="!rules.length" class="empty">暂无规则</div>
      <table v-else class="tbl">
        <thead>
          <tr>
            <th>规则</th>
            <th>触发</th>
            <th>邀请人（元）</th>
            <th>好友（元）</th>
            <th>每日上限</th>
            <th>累计上限</th>
            <th>状态</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in rules" :key="r.id">
            <td>
              <div class="text-strong">{{ r.name }}</div>
              <div class="muted num">{{ r.ruleKey }}</div>
            </td>
            <td>{{ r.triggerLabel }}</td>
            <td><input v-model.number="r.inviterYuan" class="input input--sm num" type="number" min="0" step="0.01" /></td>
            <td><input v-model.number="r.inviteeYuan" class="input input--sm num" type="number" min="0" step="0.01" /></td>
            <td><input v-model.number="r.dailyLimit" class="input input--sm num" type="number" min="0" /></td>
            <td><input v-model.number="r.totalLimit" class="input input--sm num" type="number" min="0" /></td>
            <td>
              <button class="btn btn--sm" :class="r.enabled ? 'btn--primary' : ''" @click="r.enabled = !r.enabled">
                {{ r.enabled ? '已启用' : '已停用' }}
              </button>
            </td>
            <td>
              <button class="btn btn--primary btn--sm" :disabled="savingId === r.id" @click="saveRule(r)">
                {{ savingId === r.id ? '保存中…' : '保存' }}
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <p class="muted mt-12">
        上限填 0 表示不限；单笔奖励上限 1000 元。修改只影响之后的新奖励，不回溯已发记录。
      </p>

      <div class="ms-admin">
        <div class="ms-admin__title">阶梯奖励配置</div>
        <table class="tbl">
          <thead>
            <tr>
              <th>阶梯</th>
              <th>邀请人数</th>
              <th>奖励（元）</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="m in milestones" :key="m.id">
              <td>{{ m.name }}</td>
              <td><input v-model.number="m.threshold" class="input input--sm num" type="number" min="1" /></td>
              <td><input v-model.number="m.rewardYuan" class="input input--sm num" type="number" min="0" step="0.01" /></td>
              <td>
                <button class="btn btn--sm" :class="m.enabled ? 'btn--primary' : ''" @click="m.enabled = !m.enabled">
                  {{ m.enabled ? '已启用' : '已停用' }}
                </button>
              </td>
              <td><button class="btn btn--primary btn--sm" @click="saveMilestone(m)">保存</button></td>
            </tr>
            <tr v-if="!milestones.length"><td colspan="5" class="empty">暂无阶梯配置</td></tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- 邀请关系 -->
    <div v-else-if="tab === 'relations'" class="card">
      <div class="filters">
        <input
          v-model="relKeyword"
          class="input"
          placeholder="搜索昵称或邀请码"
          @keyup.enter="loadRelations"
        />
        <select v-model="relStatus" class="select" @change="loadRelations">
          <option value="ALL">全部状态</option>
          <option value="BOUND">待发放</option>
          <option value="REWARDED">已发放</option>
          <option value="REVOKED">已回退</option>
        </select>
        <button class="btn btn--sm" @click="loadRelations">查询</button>
      </div>
      <table class="tbl">
        <thead>
          <tr>
            <th>邀请人</th>
            <th>被邀请人</th>
            <th>邀请码</th>
            <th>注册 IP</th>
            <th>绑定来源</th>
            <th>状态</th>
            <th>奖励合计（元）</th>
            <th>绑定时间</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in relations" :key="r.id">
            <td>{{ r.inviterName }}</td>
            <td>{{ r.inviteeName }}</td>
            <td class="num">{{ r.inviteCode }}</td>
            <td class="num muted">
              {{ r.registerIp || '—' }}
              <span v-if="r.registerIp && ipCounts[r.registerIp] > 1" class="risk-tag">
                同IP×{{ ipCounts[r.registerIp] }}
              </span>
            </td>
            <td>{{ r.bindSource === 'MANUAL' ? '补绑' : '注册时' }}</td>
            <td><span class="tag" :class="tagOf(r.status)">{{ r.statusLabel }}</span></td>
            <td class="num">{{ money((r.inviterReward || 0) + (r.inviteeReward || 0)) }}</td>
            <td class="muted">{{ fmtClock(r.createdAt) }}</td>
            <td>
              <button v-if="r.status !== 'REVOKED'" class="btn btn--sm btn--danger" @click="openRevoke(r)">
                违规回退
              </button>
              <span v-else class="muted">{{ r.revokeReason || '已回退' }}</span>
            </td>
          </tr>
          <tr v-if="!relations.length"><td colspan="9" class="empty">暂无邀请关系</td></tr>
        </tbody>
      </table>
    </div>

    <!-- 奖励明细 -->
    <div v-else class="card">
      <div class="filters">
        <select v-model="rewStatus" class="select" @change="loadRewards">
          <option value="ALL">全部状态</option>
          <option value="GRANTED">已到账</option>
          <option value="FAILED">发放失败</option>
          <option value="SKIPPED">已跳过</option>
          <option value="REVOKED">已回退</option>
          <option value="PENDING">处理中</option>
        </select>
        <select v-model="rewRule" class="select" @change="loadRewards">
          <option value="ALL">全部规则</option>
          <option value="REGISTER_REWARD">好友注册奖励</option>
          <option value="FIRST_ORDER_REWARD">好友首单奖励</option>
        </select>
        <button class="btn btn--sm" @click="loadRewards">查询</button>
      </div>
      <table class="tbl">
        <thead>
          <tr>
            <th>用户</th>
            <th>角色</th>
            <th>规则</th>
            <th>金额（元）</th>
            <th>状态</th>
            <th>原因</th>
            <th>时间</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in rewards" :key="r.id">
            <td>{{ r.userName }}</td>
            <td>{{ r.role === 'INVITER' ? '邀请人' : '好友' }}</td>
            <td>{{ r.ruleName }}</td>
            <td class="num">{{ money(r.amount) }}</td>
            <td><span class="tag" :class="tagOf(r.status)">{{ r.statusLabel }}</span></td>
            <td class="muted ellipsis" style="max-width: 220px">
              {{ r.status === 'REVOKED' && r.revokedAmount != null
                ? `已扣回 ${money(r.revokedAmount)} 元`
                : (r.failReason || '—') }}
            </td>
            <td class="muted">{{ fmtClock(r.grantAt || r.createdAt) }}</td>
            <td>
              <button
                v-if="r.status === 'FAILED'"
                class="btn btn--sm btn--primary"
                :disabled="retryingId === r.id"
                @click="retry(r)"
              >
                {{ retryingId === r.id ? '重试中…' : '重试' }}
              </button>
              <span v-else class="muted">—</span>
            </td>
          </tr>
          <tr v-if="!rewards.length"><td colspan="8" class="empty">暂无奖励记录</td></tr>
        </tbody>
      </table>
    </div>

    <!-- 违规回退弹层：必须填原因，便于审计 -->
    <div v-if="revokeTarget" class="mask" @click.self="closeRevoke">
      <div class="drawer">
        <div class="drawer__head">
          <b>违规回退</b>
          <button class="btn btn--ghost btn--sm" @click="closeRevoke">关闭</button>
        </div>
        <div class="drawer__body">
          <p class="muted">
            将回退关系「{{ revokeTarget.inviterName }} → {{ revokeTarget.inviteeName }}」，
            已发放的奖励按双方当前余额逐笔扣回；余额不足时扣至 0，并记录实际扣回金额。
          </p>
          <div class="kv">
            <dt>回退原因</dt>
            <dd>
              <input v-model="revokeReason" class="input" maxlength="128" placeholder="如：批量小号 / 虚假注册" />
            </dd>
          </div>
          <button class="btn btn--danger btn-block mt-16" :disabled="revoking" @click="doRevoke">
            {{ revoking ? '处理中…' : '确认回退' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { adminApi } from '../api/admin'

const tab = ref('rules')
const error = ref('')
const tip = ref('')

const stats = ref({})
const rules = ref([])
const relations = ref([])
const rewards = ref([])
const milestones = ref([])

const relStatus = ref('ALL')
const relKeyword = ref('')
const rewStatus = ref('ALL')
const rewRule = ref('ALL')

/** 当前页同 IP 聚集计数：运营可一眼看出批量注册痕迹 */
const ipCounts = computed(() => {
  const m = {}
  for (const r of relations.value) {
    const ip = r.registerIp
    if (ip) m[ip] = (m[ip] || 0) + 1
  }
  return m
})

const savingId = ref(null)
const retryingId = ref(null)
const revokeTarget = ref(null)
const revokeReason = ref('')
const revoking = ref(false)

onMounted(loadAll)

async function loadAll() {
  error.value = ''
  await Promise.all([loadStats(), loadRules(), loadRelations(), loadRewards(), loadMilestones()])
}

async function loadStats() {
  try {
    const r = await adminApi.inviteStats()
    stats.value = r.data || {}
  } catch (e) {
    error.value = e.message || '统计加载失败'
  }
}

async function loadRules() {
  try {
    const r = await adminApi.inviteRules()
    // 分转元编辑，保存时再转回去，运营不用自己换算
    rules.value = (r.data || []).map((x) => ({
      ...x,
      inviterYuan: (x.inviterReward || 0) / 100,
      inviteeYuan: (x.inviteeReward || 0) / 100
    }))
  } catch (e) {
    error.value = e.message || '规则加载失败'
  }
}

async function loadMilestones() {
  try {
    const r = await adminApi.inviteMilestones()
    milestones.value = (r.data || []).map((x) => ({ ...x, rewardYuan: (x.reward || 0) / 100 }))
  } catch (e) {
    error.value = e.message || '阶梯配置加载失败'
  }
}

async function saveMilestone(m) {
  try {
    await adminApi.updateInviteMilestone(m.id, {
      name: m.name,
      threshold: Number(m.threshold) || 1,
      reward: Math.round((Number(m.rewardYuan) || 0) * 100),
      enabled: m.enabled ? 1 : 0
    })
    tip.value = `「${m.name}」已保存，后续新达标按新配置执行`
    setTimeout(() => { tip.value = '' }, 3000)
    await loadMilestones()
  } catch (e) {
    error.value = e.message || '阶梯保存失败'
  }
}

async function loadRelations() {
  try {
    const r = await adminApi.inviteRelations({
      status: relStatus.value,
      keyword: relKeyword.value.trim() || undefined,
      pageNum: 1,
      pageSize: 50
    })
    relations.value = r.data?.list || []
  } catch (e) {
    error.value = e.message || '邀请关系加载失败'
  }
}

async function loadRewards() {
  try {
    const r = await adminApi.inviteRewards({
      status: rewStatus.value,
      ruleKey: rewRule.value,
      pageNum: 1,
      pageSize: 50
    })
    rewards.value = r.data?.list || []
  } catch (e) {
    error.value = e.message || '奖励明细加载失败'
  }
}

async function saveRule(r) {
  savingId.value = r.id
  error.value = ''
  tip.value = ''
  try {
    await adminApi.updateInviteRule(r.id, {
      name: r.name,
      inviterReward: Math.round((Number(r.inviterYuan) || 0) * 100),
      inviteeReward: Math.round((Number(r.inviteeYuan) || 0) * 100),
      dailyLimit: Number(r.dailyLimit) || 0,
      totalLimit: Number(r.totalLimit) || 0,
      enabled: r.enabled ? 1 : 0
    })
    tip.value = `「${r.name}」已保存，新触发的奖励按新规则执行`
    setTimeout(() => { tip.value = '' }, 3000)
    await loadRules()
  } catch (e) {
    error.value = e.message || '保存失败'
  } finally {
    savingId.value = null
  }
}

function openRevoke(r) {
  revokeTarget.value = r
  revokeReason.value = ''
}

function closeRevoke() {
  if (revoking.value) return
  revokeTarget.value = null
  revokeReason.value = ''
}

async function doRevoke() {
  const reason = revokeReason.value.trim()
  if (!reason) {
    error.value = '请填写回退原因'
    return
  }
  revoking.value = true
  error.value = ''
  try {
    const r = await adminApi.revokeInviteRelation(revokeTarget.value.id, reason)
    const d = r.data || {}
    tip.value = d.alreadyRevoked
      ? '该关系此前已回退，本次未重复扣款'
      : `已回退 ${d.revokedCount} 笔，实际扣回 ¥${money(d.revokedAmount)}`
    setTimeout(() => { tip.value = '' }, 4000)
    revokeTarget.value = null
    revokeReason.value = ''
    await Promise.all([loadStats(), loadRelations(), loadRewards()])
  } catch (e) {
    error.value = e.message || '回退失败'
  } finally {
    revoking.value = false
  }
}

async function retry(r) {
  retryingId.value = r.id
  error.value = ''
  try {
    await adminApi.retryInviteReward(r.id)
    tip.value = `已重试并发放 ¥${money(r.amount)}`
    setTimeout(() => { tip.value = '' }, 3000)
    await Promise.all([loadStats(), loadRewards()])
  } catch (e) {
    error.value = e.message || '重试失败'
  } finally {
    retryingId.value = null
  }
}

function money(fen) {
  return ((fen || 0) / 100).toFixed(2)
}

function tagOf(s) {
  if (s === 'REWARDED' || s === 'GRANTED') return 'tag--success'
  if (s === 'BOUND' || s === 'PENDING') return 'tag--warn'
  if (s === 'FAILED') return 'tag--danger'
  return 'tag--info'
}

function fmtClock(v) {
  if (!v) return '—'
  const d = new Date(v)
  if (Number.isNaN(d.getTime())) return '—'
  const p = (n) => String(n).padStart(2, '0')
  return `${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}
</script>

<style scoped>
.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.stat {
  padding: 14px 16px;
}

.stat__n {
  font-size: 22px;
  font-weight: 600;
  color: var(--text-1);
}

.stat__n--money {
  color: var(--price);
}

.stat__n--danger {
  color: var(--danger);
}

.stat__l {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-3);
}

.tabs {
  display: flex;
  gap: 6px;
  margin-bottom: 12px;
}

.tab {
  padding: 8px 16px;
  border-radius: 8px;
  border: 1px solid var(--line-strong);
  background: var(--panel);
  color: var(--text-2);
  font-size: 13px;
}

.tab.active {
  background: var(--primary-weak);
  border-color: #ffd9bd;
  color: #d85a00;
  font-weight: 600;
}

.filters {
  display: flex;
  align-items: center;
  gap: 10px;
  padding-bottom: 12px;
  margin-bottom: 4px;
  border-bottom: 1px solid var(--line);
}

.filters .input {
  width: 240px;
}

.input--sm {
  width: 90px;
  height: 32px;
  padding: 0 8px;
}

.risk-tag {
  display: inline-block;
  margin-left: 4px;
  padding: 1px 4px;
  border-radius: 3px;
  background: #fdecec;
  color: #b23a3d;
  font-size: 10px;
  white-space: nowrap;
}

.ms-admin {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid var(--line);
}

.ms-admin__title {
  margin-bottom: 10px;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-1);
}

.tip-ok {
  margin-bottom: 12px;
  padding: 10px 14px;
  border-radius: 8px;
  background: var(--success-weak);
  border: 1px solid #b9ebdf;
  color: #0e8c77;
  font-size: 13px;
}

@media (max-width: 1100px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
