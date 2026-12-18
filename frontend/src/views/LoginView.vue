<template>
  <AuthLayout class="login-page" slogan="本地好味，半小时送到">
    <!-- 手机端顶部栏：返回 / Language / 帮助 -->
    <div class="lp-top">
      <button type="button" class="lp-top__back" aria-label="返回" @click="onSkip">
        <Icon name="back" :size="24" />
      </button>
      <div class="lp-top__right">
        <button type="button" class="lp-top__lang" @click="onLanguage">
          <span class="lp-top__lang-icon">A</span> Language
          <Icon name="chevron" :size="12" />
        </button>
        <button type="button" class="lp-top__help" @click="onHelp">
          <Icon name="info" :size="16" /> 帮助
        </button>
      </div>
    </div>

    <h1 class="lp-title">登录体验完整功能</h1>
    <p class="lp-sub">未注册的手机号验证通过后将自动注册</p>

    <!-- ---------------- 验证码登录（默认） ---------------- -->
    <form
      v-if="mode === 'sms'"
      id="login-panel-sms"
      class="lp-form"
      novalidate
      @submit.prevent="onSubmit"
    >
      <div class="lp-phone" :class="{ 'lp-phone--err': !!errors.phone }">
        <button type="button" class="lp-phone__prefix" @click="onCountry">
          +86 <Icon name="chevron" :size="12" />
        </button>
        <input
          id="login-phone"
          ref="phoneEl"
          v-model="form.phone"
          class="lp-phone__input"
          type="tel"
          name="tel"
          inputmode="numeric"
          maxlength="11"
          placeholder="请输入手机号"
          autocomplete="tel"
          enterkeyhint="next"
          :aria-invalid="!!errors.phone"
          :aria-describedby="errors.phone ? 'login-phone-err' : null"
          @blur="onBlur('phone')"
          @input="onInput('phone')"
        />
      </div>
      <p v-if="errors.phone" id="login-phone-err" class="lp-err" role="alert">
        {{ errors.phone }}
      </p>

      <!-- 切换登录方式：与参考图一致的蓝色文字链 -->
      <button type="button" class="lp-switch" @click="switchMode('password')">
        <span class="lp-switch__icon" aria-hidden="true">⇄</span> 密码登录
      </button>

      <!-- 发码后展开验证码输入与登录按钮，保持完整登录链路 -->
      <template v-if="codeSent">
        <div class="lp-phone lp-phone--code" :class="{ 'lp-phone--err': !!errors.code }">
          <input
            id="login-code"
            ref="codeEl"
            v-model="form.code"
            class="lp-phone__input"
            type="text"
            name="one-time-code"
            inputmode="numeric"
            maxlength="6"
            placeholder="请输入验证码"
            autocomplete="one-time-code"
            enterkeyhint="go"
            :aria-invalid="!!errors.code"
            :aria-describedby="errors.code ? 'login-code-err' : null"
            @blur="onBlur('code')"
            @input="onInput('code')"
          />
          <button
            type="button"
            class="lp-phone__resend"
            :disabled="counting > 0 || sending"
            @click="onSendCode"
          >
            {{ counting > 0 ? counting + 's' : '重发' }}
          </button>
        </div>
        <p v-if="errors.code" id="login-code-err" class="lp-err" role="alert">
          {{ errors.code }}
        </p>
        <p v-else-if="devCode" class="lp-hint">
          演示验证码 <b>{{ devCode }}</b>（模拟下发，不会真实发短信）
        </p>
      </template>

      <button
        type="button"
        class="lp-primary"
        :class="{ 'lp-primary--active': phoneValid }"
        :disabled="counting > 0 || sending"
        :aria-busy="sending"
        @click="onSendCode"
      >
        {{ sending ? '发送中…' : counting > 0 ? counting + 's 后重发' : '获取验证码' }}
      </button>

      <label class="lp-agree" :class="{ 'lp-agree--err': !!errors.agree }">
        <input
          v-model="form.agree"
          type="checkbox"
          name="agree"
          :aria-invalid="!!errors.agree"
          :aria-describedby="errors.agree ? 'login-agree-err' : null"
          @change="onAgreeChange"
        />
        <span>
          已阅读并同意
          <a href="#/login" @click.prevent="onTerms">用户协议</a> 和
          <a href="#/login" @click.prevent="onPrivacy">隐私政策</a> 及
          <a href="#/login" @click.prevent="onOperator">运营商服务协议</a>，运营商将对你的手机号进行验证
        </span>
      </label>
      <p v-if="errors.agree" id="login-agree-err" class="lp-err" role="alert">
        {{ errors.agree }}
      </p>

      <p v-if="formError" class="lp-formerr" role="alert">{{ formError }}</p>

      <button
        v-if="codeSent"
        class="lp-primary lp-primary--active lp-submit"
        type="submit"
        :disabled="auth.pending"
        :aria-busy="auth.pending"
      >
        {{ auth.pending ? '登录中…' : '登录' }}
      </button>
    </form>

    <!-- ---------------- 密码登录 ---------------- -->
    <form
      v-else
      id="login-panel-password"
      class="lp-form"
      novalidate
      @submit.prevent="onSubmit"
    >
      <div class="lp-phone" :class="{ 'lp-phone--err': !!errors.account }">
        <input
          id="login-account"
          ref="accountEl"
          v-model="form.account"
          class="lp-phone__input"
          type="text"
          name="username"
          placeholder="请输入用户名或邮箱"
          autocomplete="username"
          autocapitalize="none"
          autocorrect="off"
          spellcheck="false"
          enterkeyhint="next"
          :aria-invalid="!!errors.account"
          :aria-describedby="errors.account ? 'login-account-err' : null"
          @blur="onBlur('account')"
          @input="onInput('account')"
        />
      </div>
      <p v-if="errors.account" id="login-account-err" class="lp-err" role="alert">
        {{ errors.account }}
      </p>

      <div class="lp-phone" :class="{ 'lp-phone--err': !!errors.password }">
        <input
          id="login-password"
          ref="passwordEl"
          v-model="form.password"
          class="lp-phone__input"
          :type="showPassword ? 'text' : 'password'"
          name="password"
          placeholder="请输入密码"
          autocomplete="current-password"
          enterkeyhint="go"
          :aria-invalid="!!errors.password"
          :aria-describedby="errors.password ? 'login-password-err' : null"
          @blur="onBlur('password')"
          @input="onInput('password')"
        />
        <button
          type="button"
          class="lp-phone__resend"
          :aria-label="showPassword ? '隐藏密码' : '显示密码'"
          @click="showPassword = !showPassword"
        >
          {{ showPassword ? '隐藏' : '显示' }}
        </button>
      </div>
      <p v-if="errors.password" id="login-password-err" class="lp-err" role="alert">
        {{ errors.password }}
      </p>

      <button type="button" class="lp-switch" @click="switchMode('sms')">
        <span class="lp-switch__icon" aria-hidden="true">⇄</span> 验证码登录
      </button>

      <label class="lp-agree" :class="{ 'lp-agree--err': !!errors.agree }">
        <input
          v-model="form.agree"
          type="checkbox"
          name="agree"
          :aria-invalid="!!errors.agree"
          :aria-describedby="errors.agree ? 'login-password-agree-err' : null"
          @change="onAgreeChange"
        />
        <span>
          已阅读并同意
          <a href="#/login" @click.prevent="onTerms">用户协议</a> 和
          <a href="#/login" @click.prevent="onPrivacy">隐私政策</a> 及
          <a href="#/login" @click.prevent="onOperator">运营商服务协议</a>，运营商将对你的手机号进行验证
        </span>
      </label>
      <p v-if="errors.agree" id="login-password-agree-err" class="lp-err" role="alert">
        {{ errors.agree }}
      </p>

      <p v-if="formError" class="lp-formerr" role="alert">{{ formError }}</p>

      <button
        class="lp-primary lp-primary--active lp-submit"
        type="submit"
        :disabled="auth.pending"
        :aria-busy="auth.pending"
      >
        {{ auth.pending ? '登录中…' : '登录' }}
      </button>
    </form>

    <!-- 底部第三方/辅助入口 -->
    <div class="lp-bottom">
      <button type="button" @click="onWechat">
        <span class="lp-bottom__wechat" aria-hidden="true">●</span> 微信登录
      </button>
      <button type="button" @click="onOtherLogin">其他登录方式</button>
      <button type="button" @click="onForgot">找回账号</button>
      <button type="button" @click="onFeatures">功能介绍</button>
    </div>

    <!-- 被「操作中途登录态失效」跳转而来：说明去向与失败影响 -->
    <div v-if="redirectTarget" class="auth__guide">
      <p class="auth__guide-title">登录成功后将返回继续刚才的操作</p>
      <p class="auth__guide-sub">
        登录失败不会清空您已填写的修改，可重试；也可以先返回，稍后再登录
      </p>
      <button type="button" class="btn btn--ghost btn--sm btn--block" @click="backToOrigin">
        返回上一页继续
      </button>
    </div>

    <!-- 登录失败对话框 -->
    <div v-if="failDialog" class="dlg-mask" @click.self="closeFailDialog">
      <div class="dlg" role="alertdialog" aria-modal="true" aria-labelledby="dlg-title" aria-describedby="dlg-desc">
        <h2 id="dlg-title" class="dlg__title">本次登录未成功</h2>
        <p id="dlg-desc" class="dlg__desc">您的修改已自动暂存，不会丢失。可直接重试登录，或返回上一页查看暂存内容。</p>
        <div class="dlg__actions">
          <button type="button" class="btn btn--primary btn--block" :disabled="auth.pending" @click="retryLogin">
            {{ auth.pending ? '登录中…' : '重试登录' }}
          </button>
          <button type="button" class="btn btn--ghost btn--block" @click="backToOrigin">返回上一页继续</button>
        </div>
      </div>
    </div>

    <p class="lp-demo">演示账号 <b>demo</b> · 密码 <b>demo1234</b> · 验证码 <b>8888</b></p>

    <!-- 其他登录方式：底部弹层。演示环境只开放一键体验，第三方登录明确标注待接入，不做假跳转 -->
    <div v-if="otherOpen" class="lp-mask" @click.self="otherOpen = false">
      <div class="lp-sheet" role="dialog" aria-modal="true" aria-label="其他登录方式">
        <div class="lp-sheet__handle" aria-hidden="true" />
        <div class="lp-sheet__head">
          <span class="lp-sheet__title">其他登录方式</span>
          <button type="button" class="lp-sheet__close" aria-label="关闭" @click="otherOpen = false">
            <Icon name="close" :size="13" />
          </button>
        </div>

        <button type="button" class="lp-oauth lp-oauth--primary" :disabled="demoLoading" @click="onDemoLogin">
          <span class="lp-oauth__icon" aria-hidden="true">星</span>
          <span class="lp-oauth__main">
            <span class="lp-oauth__name">{{ demoLoading ? '登录中…' : '一键体验登录' }}</span>
            <span class="lp-oauth__desc">使用演示账号进入，体验完整功能</span>
          </span>
          <Icon name="chevron" :size="13" color="#C4C7CE" />
        </button>

        <!-- 平台账号登录：来自后端配置，未配置的显示「待配置」，不给出假入口 -->
        <template v-if="providers.length">
          <div class="lp-sheet__section">平台账号登录</div>
          <button
            v-for="p in providers"
            :key="p.key"
            type="button"
            class="lp-oauth"
            :class="{ 'lp-oauth--disabled': !p.ready }"
            @click="onProvider(p)"
          >
            <span class="lp-oauth__icon lp-oauth__icon--platform" aria-hidden="true">{{ p.name.slice(0, 1) }}</span>
            <span class="lp-oauth__main">
              <span class="lp-oauth__name">{{ p.name }}</span>
              <span class="lp-oauth__desc">{{ p.ready ? '授权后自动登录' : (p.reason || '缺少授权参数') }}</span>
            </span>
            <span v-if="!p.ready" class="lp-oauth__soon">待配置</span>
            <Icon v-else name="chevron" :size="13" color="#C4C7CE" />
          </button>
        </template>

        <button type="button" class="lp-oauth" @click="onWechat">
          <span class="lp-oauth__icon lp-oauth__icon--wechat" aria-hidden="true">微</span>
          <span class="lp-oauth__main">
            <span class="lp-oauth__name">微信登录</span>
            <span class="lp-oauth__desc">需接入微信开放平台</span>
          </span>
          <span class="lp-oauth__soon">待接入</span>
        </button>

        <button type="button" class="lp-oauth" @click="onQQ">
          <span class="lp-oauth__icon lp-oauth__icon--qq" aria-hidden="true">Q</span>
          <span class="lp-oauth__main">
            <span class="lp-oauth__name">QQ 登录</span>
            <span class="lp-oauth__desc">需接入 QQ 互联应用</span>
          </span>
          <span class="lp-oauth__soon">待接入</span>
        </button>

        <button type="button" class="lp-oauth" @click="onApple">
          <span class="lp-oauth__icon lp-oauth__icon--apple" aria-hidden="true">A</span>
          <span class="lp-oauth__main">
            <span class="lp-oauth__name">Apple 登录</span>
            <span class="lp-oauth__desc">需 iOS 应用与开发者账号</span>
          </span>
          <span class="lp-oauth__soon">待接入</span>
        </button>

        <p v-if="demoError" class="lp-sheet__err" role="alert">{{ demoError }}</p>
        <p class="lp-sheet__tip">
          演示环境仅开放「一键体验登录」；微信、QQ 与 Apple 登录需要第三方资质与回调域名。
        </p>
      </div>
    </div>
  </AuthLayout>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AuthLayout from '../components/AuthLayout.vue'
import Icon from '../components/Icon.vue'
import { useAuthStore } from '../store/auth'
import { toast } from '../api/http'
import { getOAuthProviders, oauthAuthorizeUrl } from '../api'
import { useSmsCode } from '../composables/useSmsCode'
import { safeRedirect } from '../utils/nav'
import { clearDraft, loadDraft, saveDraft } from '../utils/draft'
import {
  validateAccount,
  validatePassword,
  validatePhone,
  validateSmsCode
} from '../utils/validate'
import '../styles/auth.css'

const route = useRoute()
const router = useRouter()

/** 其他登录方式弹层：一键体验走真实登录接口，平台账号走 OAuth，微信/QQ/Apple 待接入 */
const otherOpen = ref(false)
const demoLoading = ref(false)
const demoError = ref('')
const providers = ref([])
const providersLoading = ref(false)
const auth = useAuthStore()

// 参考图默认展示验证码登录；密码登录通过蓝色文字链切换
const mode = ref('sms')
const codeSent = ref(false)

const form = reactive({ account: '', password: '', phone: '', code: '', agree: false })
const errors = reactive({ account: '', password: '', phone: '', code: '', agree: '' })
const touched = reactive({ account: false, password: false, phone: false, code: false, agree: false })
const formError = ref('')
/** 登录失败对话框可见性：告知未成功 + 暂存不丢，并给出两条出路 */
const failDialog = ref(false)
/** 登录表单自身的暂存键：失败时保存，刷新后回填 */
const LOGIN_DRAFT_KEY = 'login-form'
const showPassword = ref(false)

const accountEl = ref(null)
const passwordEl = ref(null)
const phoneEl = ref(null)
const codeEl = ref(null)

/* 发码与重发倒计时（与注册页共用同一套逻辑） */
const { counting, sending, devCode, send, clearDevCode } = useSmsCode(
  () => form.phone,
  (field, message) => {
    if (field === 'phone') {
      touched.phone = true
      errors.phone = message
      phoneEl.value?.focus()
    } else {
      formError.value = message
    }
  }
)

const phoneValid = computed(() => !validatePhone(form.phone))

/** 跳转来源（登录成功后要回去的站内路径）；为空表示用户主动来的登录页 */
const redirectTarget = computed(() => {
  const r = route.query.redirect
  return typeof r === 'string' && r.startsWith('/') && !r.startsWith('//') ? r : ''
})

/* ----------------------- 登录失败：暂存与恢复 ----------------------- */

onMounted(() => {
  const saved = loadDraft(LOGIN_DRAFT_KEY)
  if (!saved) return
  if (saved.mode === 'password' || saved.mode === 'sms') mode.value = saved.mode
  if (typeof saved.account === 'string' && saved.account) form.account = saved.account
  if (typeof saved.phone === 'string' && saved.phone) form.phone = saved.phone
  clearDraft(LOGIN_DRAFT_KEY)
})

function markLoginFailed() {
  saveDraft(LOGIN_DRAFT_KEY, {
    mode: mode.value,
    account: form.account,
    phone: form.phone
  })
  failDialog.value = true
}

function retryLogin() {
  failDialog.value = false
  onSubmit()
}

function closeFailDialog() {
  failDialog.value = false
}

function backToOrigin() {
  if (window.history.length > 1) router.back()
  else router.replace(safeRedirect(redirectTarget.value))
}

function onSkip() {
  if (redirectTarget.value) backToOrigin()
  else router.replace('/')
}

function validateField(key) {
  switch (key) {
    case 'account':
      return validateAccount(form.account)
    case 'password':
      return validatePassword(form.password)
    case 'phone':
      return validatePhone(form.phone)
    case 'code':
      return validateSmsCode(form.code)
    default:
      return ''
  }
}

function onBlur(key) {
  touched[key] = true
  errors[key] = validateField(key)
}

/** 协议勾选：勾上立刻清错，取消且此前已提示过则重新报错 */
function onAgreeChange() {
  formError.value = ''
  if (form.agree) {
    errors.agree = ''
  } else if (touched.agree) {
    errors.agree = '请先阅读并勾选同意用户协议与隐私政策'
  }
}

function onInput(key) {
  formError.value = ''
  if (key === 'phone') {
    clearDevCode()
    codeSent.value = false
  }
  if (touched[key]) errors[key] = validateField(key)
}

function switchMode(next) {
  if (mode.value === next) return
  mode.value = next
  formError.value = ''
  Object.keys(errors).forEach((k) => { errors[k] = '' })
  nextTick(() => {
    if (next === 'sms') phoneEl.value?.focus()
    else accountEl.value?.focus()
  })
}

function focusFirstInvalid(keys) {
  for (const k of keys) {
    if (!errors[k]) continue
    const el = { account: accountEl, password: passwordEl, phone: phoneEl, code: codeEl }[k]
    el.value?.focus()
    return
  }
  if (errors.agree) {
    document.querySelector('.lp-agree input')?.focus()
  }
}

/* ------------------------------ 发送验证码 ------------------------------ */
async function onSendCode() {
  formError.value = ''
  // 参考图行为：手机号不合法时用浮层提示，不进入倒计时
  const msg = validatePhone(form.phone)
  if (msg) {
    touched.phone = true
    errors.phone = msg
    toast(msg, 'error')
    phoneEl.value?.focus()
    return
  }
  const ok = await send()
  if (!ok) return
  codeSent.value = true
  errors.code = ''
  await nextTick()
  codeEl.value?.focus()
}

/* ------------- 参考图顶部栏与底部入口：均为演示占位，不做假跳转 ------------- */
function onLanguage() {
  toast('语言切换为演示占位，正式版本需接入多语言包', 'info')
}
function onHelp() {
  toast('帮助中心为演示占位，正式版本需接入帮助文档', 'info')
}
function onCountry() {
  toast('当前仅支持中国大陆 +86 手机号', 'info')
}
function onWechat() {
  toast('微信登录为演示占位，正式版本需接入微信开放平台', 'info')
}
function onOtherLogin() {
  demoError.value = ''
  otherOpen.value = true
  // 每次打开都重新拉一次：后端配好 OAuth 后，不必刷新整页就能从「待配置」变可点
  loadProviders(true)
}

/** 渠道列表来自后端配置：未配置的显示「待配置」，不给出假入口 */
async function loadProviders(force = false) {
  if (providersLoading.value) return
  if (!force && providers.value.length) return
  providersLoading.value = true
  try {
    const r = await getOAuthProviders()
    providers.value = r.data || []
  } catch (e) {
    providers.value = []
  } finally {
    providersLoading.value = false
  }
}

/** 平台账号登录：整页跳转到后端发起授权，后端 302 到平台 */
function onProvider(p) {
  if (!p.ready) {
    toast(`${p.name}登录尚未配置：${p.reason || '缺少授权参数'}`, 'info')
    return
  }
  window.location.href = oauthAuthorizeUrl(p.key)
}
function onQQ() {
  toast('QQ 登录需接入 QQ 互联（Connect）应用与回调域名', 'info')
}
function onApple() {
  toast('Apple 登录需 iOS 应用与开发者账号，当前环境不可用', 'info')
}
/** 一键体验：走真实登录接口，成功后与普通登录同一跳转逻辑 */
async function onDemoLogin() {
  if (demoLoading.value) return
  demoLoading.value = true
  demoError.value = ''
  try {
    await auth.login('demo', 'demo1234')
    otherOpen.value = false
    toast('已使用演示账号登录', 'success')
    router.replace(safeRedirect(route.query.redirect))
  } catch (e) {
    // 失败留在弹层里说明，用户可以直接改用密码登录
    demoError.value = e?.message || '演示账号登录失败，请改用密码登录'
  } finally {
    demoLoading.value = false
  }
}
function onForgot() {
  router.push('/forgot')
}
function onFeatures() {
  router.push('/features')
}
function onTerms() {
  toast('用户协议为演示占位，正式版本需接入法务文本', 'info')
}
function onPrivacy() {
  toast('隐私政策为演示占位，正式版本需接入法务文本', 'info')
}
function onOperator() {
  toast('运营商服务协议为演示占位，正式版本需接入法务文本', 'info')
}

/* -------------------------------- 提交 -------------------------------- */
async function onSubmit() {
  formError.value = ''

  if (mode.value === 'password') {
    touched.account = true
    touched.password = true
    touched.agree = true
    errors.account = validateAccount(form.account)
    errors.password = validatePassword(form.password)
    errors.agree = form.agree ? '' : '请先阅读并勾选同意用户协议与隐私政策'
    if (errors.account || errors.password || errors.agree) {
      focusFirstInvalid(['account', 'password'])
      return
    }
    try {
      await auth.login(form.account, form.password)
      clearDraft(LOGIN_DRAFT_KEY)
      toast(`欢迎回来，${auth.displayName}`, 'success')
      router.replace(safeRedirect(route.query.redirect))
    } catch (e) {
      formError.value = e?.message || '登录失败，请稍后重试'
      markLoginFailed()
    }
    return
  }

  touched.phone = true
  touched.code = true
  touched.agree = true
  errors.phone = validatePhone(form.phone)
  errors.code = validateSmsCode(form.code)
  errors.agree = form.agree ? '' : '请先阅读并勾选同意用户协议与隐私政策'
  if (errors.phone || errors.code || errors.agree) {
    focusFirstInvalid(['phone', 'code'])
    return
  }
  try {
    await auth.loginSms(form.phone.trim(), form.code.trim())
    clearDraft(LOGIN_DRAFT_KEY)
    toast(`欢迎回来，${auth.displayName}`, 'success')
    router.replace(safeRedirect(route.query.redirect))
  } catch (e) {
    if (e?.code === 11009 || e?.code === 11007 || e?.code === 11008) {
      errors.code = e.message
      codeEl.value?.focus()
    } else {
      formError.value = e?.message || '登录失败，请稍后重试'
    }
    markLoginFailed()
  }
}
</script>

<style scoped>
/* ---------------- 手机端参考图风格：仅作用于 LoginView，不影响注册页 ---------------- */
.login-page :deep(.auth__main) {
  min-width: 0;
  width: 100%;
  box-sizing: border-box;
  padding: 0;
  justify-content: flex-start;
  align-items: flex-start;
  min-height: 100vh;
  min-height: 100dvh;
}
.login-page :deep(.auth__card) {
  width: calc(100% - 48px);
  max-width: none;
  box-sizing: border-box;
  margin: 0 24px 40px;
  padding: 0;
}
@media (min-width: 900px) {
  .login-page :deep(.auth__main) {
    padding: 40px 20px;
    justify-content: center;
    align-items: center;
  }
  .login-page :deep(.auth__card) {
    width: 100%;
    max-width: 380px;
    margin: 0;
  }
}

.lp-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 56px;
  margin: 0 0 26px;
  padding: 0;
}
.lp-top__back,
.lp-top__lang,
.lp-top__help {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  border: none;
  background: transparent;
  color: var(--t-1);
  font-size: 14px;
  cursor: pointer;
  padding: 6px;
}
.lp-top__right { display: flex; align-items: center; gap: 10px; }
.lp-top__lang-icon {
  display: inline-grid;
  place-items: center;
  width: 16px;
  height: 16px;
  border: 1px solid currentColor;
  border-radius: 3px;
  font-size: 10px;
  font-weight: 700;
}
@media (min-width: 900px) { .lp-top { display: none; } }

.lp-title {
  margin: 0;
  font-size: 26px;
  line-height: 1.3;
  font-weight: 800;
  color: #1a1a1a;
  letter-spacing: -.4px;
}
.lp-sub {
  margin: 8px 0 0;
  font-size: 14px;
  color: #9a9a9a;
}
.lp-form { margin-top: 34px; }

.lp-phone {
  display: flex;
  align-items: center;
  height: 52px;
  padding: 0 16px;
  border-radius: 26px;
  background: #f6f6f6;
  border: 1px solid transparent;
}
.lp-phone + .lp-phone { margin-top: 14px; }
.lp-phone--err { border-color: #e24b4a; background: #fff6f6; }
.lp-phone__prefix {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  flex: none;
  padding: 0 12px 0 0;
  margin-right: 12px;
  border: none;
  border-right: 1px solid #d8d8d8;
  background: transparent;
  color: #1a1a1a;
  font-size: 16px;
  font-weight: 600;
  cursor: pointer;
}
.lp-phone__input {
  flex: 1;
  min-width: 0;
  border: none;
  outline: none;
  background: transparent;
  font-size: 16px;
  color: #1a1a1a;
}
.lp-phone__input::placeholder { color: #b5b5b5; }
.lp-phone__resend {
  flex: none;
  border: none;
  background: transparent;
  color: #1677ff;
  font-size: 13px;
  padding: 4px 0 4px 8px;
  cursor: pointer;
}
.lp-phone__resend:disabled { color: #b5b5b5; }

.lp-switch {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin: 16px 0 26px;
  padding: 0;
  border: none;
  background: transparent;
  color: #1677ff;
  font-size: 14px;
  cursor: pointer;
}
.lp-switch__icon { font-size: 16px; line-height: 1; }

.lp-primary {
  width: 100%;
  height: 50px;
  border: none;
  border-radius: 25px;
  background: #fff3c4;
  color: #a99a6b;
  font-size: 16px;
  font-weight: 600;
  cursor: pointer;
}
.lp-primary--active { background: #ffe082; color: #6f6023; }
.lp-primary:disabled { cursor: default; opacity: .85; }
.lp-submit { margin-top: 14px; }

.lp-agree {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  margin-top: 20px;
  font-size: 12px;
  line-height: 1.65;
  color: #8a8a8a;
}
.lp-agree input {
  width: 15px;
  height: 15px;
  margin-top: 2px;
  flex: none;
  accent-color: #1677ff;
}
.lp-agree a { color: #1677ff; }
.lp-agree--err { color: #e24b4a; }

.lp-err { margin: 8px 2px 0; color: #e24b4a; font-size: 12px; }
.lp-hint { margin: 8px 2px 0; color: #9a9a9a; font-size: 12px; }
.lp-hint b { color: #e8380d; }
.lp-formerr {
  margin: 12px 0 0;
  padding: 10px 12px;
  border-radius: 8px;
  background: #fff1f0;
  color: #c0392b;
  font-size: 13px;
}

.lp-bottom {
  display: flex;
  gap: 10px;
  margin-top: 58px;
}
.lp-bottom button {
  flex: 1;
  min-width: 0;
  height: 44px;
  border: none;
  border-radius: 22px;
  background: #f6f6f6;
  color: #4a4a4a;
  font-size: 13px;
  cursor: pointer;
  white-space: nowrap;
}
.lp-bottom__wechat { color: #09bb07; font-size: 14px; }
@media (min-width: 900px) { .lp-bottom { display: none; } }

.lp-demo {
  margin: 24px 0 0;
  text-align: center;
  color: #b5b5b5;
  font-size: 11px;
}

/* 登录失败对话框：居中模态，遮罩点击可关闭 */
.dlg-mask {
  position: fixed;
  inset: 0;
  z-index: 60;
  background: rgba(0, 0, 0, 0.45);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
}
.dlg {
  width: 100%;
  max-width: 320px;
  background: #fff;
  border-radius: 14px;
  padding: 20px 18px 16px;
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.22);
}
.dlg__title { margin: 0; font-size: 16px; font-weight: 700; color: #3a2a18; }
.dlg__desc { margin: 8px 0 0; font-size: 13px; line-height: 1.7; color: #8a6a3a; }
.dlg__actions { margin-top: 16px; display: flex; flex-direction: column; gap: 10px; }

.auth__guide {
  margin-top: 14px;
  padding: 12px 14px;
  border-radius: 10px;
  background: rgba(255, 150, 0, 0.08);
  border: 1px solid rgba(255, 150, 0, 0.24);
}
.auth__guide-title { font-size: 14px; font-weight: 600; color: #8a4b00; }
.auth__guide-sub { margin-top: 4px; font-size: 12px; line-height: 1.6; color: #a5620f; }
.auth__guide .btn { margin-top: 10px; }
/* ---------------- 其他登录方式弹层 ---------------- */
.lp-mask {
  position: fixed;
  inset: 0;
  z-index: 60;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background: rgba(23, 24, 26, .45);
}

.lp-sheet {
  width: 100%;
  max-width: 480px;
  max-height: 84vh;
  overflow-y: auto;
  padding: 6px 16px calc(18px + env(safe-area-inset-bottom, 0px));
  background: var(--bg-card);
  border-radius: 14px 14px 0 0;
  animation: lp-sheet-in .22s ease;
}

.lp-sheet__section {
  margin: 14px 0 0;
  font-size: 11px;
  color: var(--t-3);
}

@keyframes lp-sheet-in {
  from { transform: translateY(100%); }
  to { transform: translateY(0); }
}

.lp-sheet__handle {
  width: 36px;
  height: 4px;
  margin: 6px auto 10px;
  border-radius: 2px;
  background: var(--line-strong);
}

.lp-sheet__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.lp-sheet__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--t-1);
}

.lp-sheet__close {
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: var(--bg-sunken);
}

.lp-oauth {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 10px;
  padding: 11px 12px;
  border: 1px solid var(--line-strong);
  border-radius: 10px;
  background: var(--bg-card);
  text-align: left;
}

.lp-oauth--primary {
  border-color: #ffcfae;
  background: #fff7ec;
}

.lp-oauth:disabled {
  opacity: .65;
}

.lp-oauth__icon {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  display: grid;
  place-items: center;
  background: var(--brand-grad);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
}

.lp-oauth__icon--wechat {
  background: #07c160;
  font-size: 12px;
}

.lp-oauth__icon--qq {
  background: #12b7f5;
  font-size: 14px;
}

.lp-oauth__icon--platform {
  background: var(--t-2);
  font-size: 13px;
}

.lp-oauth--disabled {
  opacity: .65;
}

.lp-oauth__icon--apple {
  background: #17181a;
  font-size: 14px;
}

.lp-oauth__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.lp-oauth__name {
  font-size: 13px;
  font-weight: 600;
  color: var(--t-1);
}

.lp-oauth__desc {
  font-size: 11px;
  color: var(--t-3);
}

.lp-oauth__soon {
  flex: none;
  padding: 2px 6px;
  border-radius: 3px;
  background: var(--bg-sunken);
  font-size: 10px;
  color: var(--t-3);
}

.lp-sheet__err {
  margin-top: 10px;
  font-size: 12px;
  color: var(--c-error);
}

.lp-sheet__tip {
  margin-top: 12px;
  font-size: 11px;
  color: var(--t-3);
  line-height: 1.65;
}
</style>
