<template>
  <AuthLayout slogan="忘记账号也不慌，验证手机号就能找回来">
    <div class="auth__mark" aria-hidden="true">星</div>
    <h1 class="auth__title">{{ title }}</h1>
    <p v-if="subtitle" class="auth__sub">{{ subtitle }}</p>

    <!-- 步骤 1：手机号 + 短信验证码 -->
    <form v-if="step === 'verify'" class="auth-form" novalidate @submit.prevent="onLookup">
      <div class="afld" :class="{ 'afld--err': !!errors.phone }">
        <label class="afld__label" for="fg-phone">注册手机号</label>
        <input
          id="fg-phone"
          v-model="form.phone"
          class="afld__input"
          type="tel"
          inputmode="numeric"
          maxlength="11"
          placeholder="请输入注册时使用的手机号"
          autocomplete="tel"
          @input="errors.phone = ''"
        />
        <p v-if="errors.phone" class="afld__err" role="alert">{{ errors.phone }}</p>
      </div>

      <div class="afld" :class="{ 'afld--err': !!errors.code }">
        <label class="afld__label" for="fg-code">短信验证码</label>
        <div class="fg-code">
          <input
            id="fg-code"
            v-model="form.code"
            class="afld__input fg-code__input"
            type="text"
            inputmode="numeric"
            maxlength="6"
            placeholder="6 位验证码"
            autocomplete="one-time-code"
            @input="errors.code = ''"
          />
          <button
            type="button"
            class="fg-code__send"
            :disabled="counting > 0 || sending"
            @click="onSendCode"
          >
            {{ counting > 0 ? `${counting}s 后重发` : (sending ? '发送中…' : '获取验证码') }}
          </button>
        </div>
        <p v-if="devCode" class="fg-hint">演示验证码 <b>{{ devCode }}</b>（模拟下发，不会真实发短信）</p>
        <p v-if="errors.code" class="afld__err" role="alert">{{ errors.code }}</p>
      </div>

      <p v-if="formError" class="lp-formerr" role="alert">{{ formError }}</p>

      <button class="btn btn--primary btn--block" type="submit" :disabled="loading">
        {{ loading ? '核验中…' : '找回账号' }}
      </button>
    </form>

    <!-- 步骤 2：展示脱敏账号 -->
    <div v-else-if="step === 'account'" class="fg-block">
      <div class="fg-account">
        <div class="fg-account__row">
          <span class="fg-account__label">用户名</span>
          <b class="fg-account__value">{{ result.usernameMasked }}</b>
        </div>
        <div v-if="result.emailMasked" class="fg-account__row">
          <span class="fg-account__label">邮箱</span>
          <b class="fg-account__value">{{ result.emailMasked }}</b>
        </div>
        <div class="fg-account__row">
          <span class="fg-account__label">手机号</span>
          <b class="fg-account__value">{{ result.phoneMasked }}</b>
        </div>
      </div>

      <p class="fg-tip">
        {{ result.hasPassword ? '想起账号了吗？如需更换密码，可以直接设置新密码。' : '该账号尚未设置密码，建议现在设置一个，方便下次登录。' }}
      </p>

      <button class="btn btn--primary btn--block" type="button" @click="step = 'reset'">
        {{ result.hasPassword ? '重置密码' : '设置密码' }}
      </button>
    </div>

    <!-- 步骤 3：设置新密码 -->
    <form v-else-if="step === 'reset'" class="auth-form" novalidate @submit.prevent="onReset">
      <div class="afld" :class="{ 'afld--err': !!errors.password }">
        <label class="afld__label" for="fg-pwd">新密码</label>
        <input
          id="fg-pwd"
          v-model="form.password"
          class="afld__input"
          type="password"
          placeholder="8-64 位，需同时包含字母和数字"
          autocomplete="new-password"
          @input="errors.password = ''"
        />
        <p v-if="errors.password" class="afld__err" role="alert">{{ errors.password }}</p>
      </div>

      <div class="afld" :class="{ 'afld--err': !!errors.confirm }">
        <label class="afld__label" for="fg-confirm">确认新密码</label>
        <input
          id="fg-confirm"
          v-model="form.confirm"
          class="afld__input"
          type="password"
          placeholder="再次输入新密码"
          autocomplete="new-password"
          @input="errors.confirm = ''"
        />
        <p v-if="errors.confirm" class="afld__err" role="alert">{{ errors.confirm }}</p>
      </div>

      <p v-if="formError" class="lp-formerr" role="alert">{{ formError }}</p>

      <button class="btn btn--primary btn--block" type="submit" :disabled="loading">
        {{ loading ? '保存中…' : '保存新密码' }}
      </button>
      <button class="btn btn--ghost btn--block mt-12" type="button" :disabled="loading" @click="step = 'account'">
        返回上一步
      </button>
    </form>

    <!-- 步骤 4：完成 -->
    <div v-else class="fg-block fg-done">
      <div class="fg-done__icon" aria-hidden="true">✓</div>
      <p class="fg-done__title">密码已更新</p>
      <p class="fg-done__desc">请使用新密码重新登录</p>
      <button class="btn btn--primary btn--block" type="button" @click="goLogin">去登录</button>
    </div>

    <div class="fg-links">
      <button type="button" @click="goLogin">返回登录</button>
      <span class="fg-links__sep" aria-hidden="true">·</span>
      <button type="button" @click="goRegister">注册新账号</button>
    </div>
  </AuthLayout>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import AuthLayout from '../components/AuthLayout.vue'
import { lookupAccount, resetPasswordByTicket } from '../api'
import { toast } from '../api/http'
import { useSmsCode } from '../composables/useSmsCode'
import { validateConfirm, validatePassword, validatePhone, validateSmsCode } from '../utils/validate'
import '../styles/auth.css'

const router = useRouter()

/** verify 验证手机号 → account 展示脱敏账号 → reset 设置新密码 → done */
const step = ref('verify')
const form = reactive({ phone: '', code: '', password: '', confirm: '' })
const errors = reactive({ phone: '', code: '', password: '', confirm: '' })
const formError = ref('')
const loading = ref(false)
const result = ref({})

const title = computed(() => ({
  verify: '找回账号',
  account: '找到你的账号',
  reset: '设置新密码',
  done: '设置完成'
}[step.value]))

const subtitle = computed(() => ({
  verify: '输入注册手机号并完成短信验证，即可查看账号',
  account: '为保护隐私，账号信息已部分隐藏',
  reset: '新密码需 8-64 位，且同时包含字母和数字',
  done: ''
}[step.value]))

const { counting, sending, devCode, send } = useSmsCode(
  () => form.phone,
  (field, msg) => {
    if (field === 'phone') errors.phone = msg
    else formError.value = msg
  }
)

async function onSendCode() {
  errors.phone = ''
  const ok = await send()
  if (ok) errors.code = ''
}

async function onLookup() {
  formError.value = ''
  errors.phone = validatePhone(form.phone)
  errors.code = validateSmsCode(form.code)
  if (errors.phone || errors.code) return

  loading.value = true
  try {
    const r = await lookupAccount({ phone: form.phone.trim(), code: form.code.trim() })
    result.value = r.data || {}
    step.value = 'account'
  } catch (e) {
    formError.value = e?.message || '核验失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

async function onReset() {
  formError.value = ''
  errors.password = validatePassword(form.password)
  errors.confirm = validateConfirm(form.confirm, form.password)
  if (errors.password || errors.confirm) return

  loading.value = true
  try {
    await resetPasswordByTicket({ ticket: result.value.ticket, newPassword: form.password })
    step.value = 'done'
    toast('密码已更新，请重新登录', 'success')
  } catch (e) {
    formError.value = e?.message || '保存失败，请稍后重试'
    // 凭证过期或已使用：提示后回到第一步重新验证，避免用户卡在原地
    if (/凭证/.test(e?.message || '')) {
      setTimeout(() => { step.value = 'verify' }, 1200)
    }
  } finally {
    loading.value = false
  }
}

function goLogin() {
  router.replace('/login')
}

function goRegister() {
  router.replace('/register')
}
</script>

<style scoped>
/* 验证码输入 + 发送按钮同一行 */
.fg-code {
  display: flex;
  gap: 8px;
  align-items: stretch;
}

.fg-code__input {
  flex: 1;
  min-width: 0;
}

.fg-code__send {
  flex: none;
  padding: 0 12px;
  border-radius: var(--r-btn);
  border: 1px solid #ffd9b8;
  background: #fff7ec;
  color: var(--brand-3);
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}

.fg-code__send:disabled {
  opacity: .6;
}

.fg-hint {
  margin-top: 6px;
  font-size: 11px;
  color: var(--t-3);
}

.fg-hint b {
  color: var(--brand-3);
  letter-spacing: 1px;
}

/* 结果块 */
.fg-block {
  margin-top: 4px;
}

.fg-account {
  border: 1px solid var(--line-strong);
  border-radius: var(--r-card);
  background: var(--bg-card);
  overflow: hidden;
}

.fg-account__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  border-top: 1px solid var(--line);
}

.fg-account__row:first-child {
  border-top: none;
}

.fg-account__label {
  font-size: 12px;
  color: var(--t-3);
}

.fg-account__value {
  font-size: 14px;
  color: var(--t-1);
  letter-spacing: .5px;
}

.fg-tip {
  margin: 12px 0 4px;
  font-size: 12px;
  color: var(--t-2);
  line-height: 1.6;
}

/* 完成态 */
.fg-done {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 20px 0 8px;
}

.fg-done__icon {
  width: 52px;
  height: 52px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  background: #e6f9f4;
  color: var(--c-success);
  font-size: 26px;
  font-weight: 600;
}

.fg-done__title {
  margin-top: 12px;
  font-size: 16px;
  font-weight: 600;
  color: var(--t-1);
}

.fg-done__desc {
  margin-top: 6px;
  font-size: 12px;
  color: var(--t-3);
}

.fg-done .btn {
  margin-top: 18px;
}

/* 底部辅助链接：与登录页保持一致的弱化处理 */
.fg-links {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-top: 18px;
}

.fg-links button {
  font-size: 12px;
  color: var(--brand-3);
}

.fg-links__sep {
  font-size: 12px;
  color: var(--t-3);
}
</style>
