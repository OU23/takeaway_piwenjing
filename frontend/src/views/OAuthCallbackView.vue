<template>
  <div class="page page--notab">
    <NavBar title="授权登录" />
    <div class="page-body oauth-cb">
      <div v-if="state === 'loading'" class="oauth-cb__box">
        <span class="oauth-cb__spin" aria-hidden="true" />
        <div class="text-strong mt-12">正在完成授权登录…</div>
        <div class="text-aux mt-4">正在为你建立登录状态，请稍候</div>
      </div>

      <div v-else class="oauth-cb__box">
        <Icon name="alert" :size="34" color="#E5484D" />
        <div class="text-strong mt-12">授权登录失败</div>
        <div class="text-aux mt-4">{{ errorMsg }}</div>
        <button type="button" class="btn btn--primary mt-12" @click="backToLogin">返回登录</button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import NavBar from '../components/NavBar.vue'
import Icon from '../components/Icon.vue'
import { exchangeOAuthTicket } from '../api'
import { useAuthStore } from '../store/auth'
import { safeRedirect } from '../utils/nav'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const state = ref('loading') // loading / error
const errorMsg = ref('')

onMounted(async () => {
  const ticket = String(route.query.ticket || '')
  const err = String(route.query.error || '')

  if (err) {
    state.value = 'error'
    errorMsg.value = err
    return
  }
  if (!ticket) {
    state.value = 'error'
    errorMsg.value = '缺少授权凭证，请重新发起登录'
    return
  }

  try {
    const r = await exchangeOAuthTicket(ticket)
    // 与普通登录同一套会话落地：令牌 + 用户快照 + Pinia
    auth.apply(r.data)
    router.replace(safeRedirect(route.query.redirect))
  } catch (e) {
    state.value = 'error'
    errorMsg.value = e?.message || '授权凭证无效或已过期，请重新登录'
  }
})

function backToLogin() {
  router.replace('/login')
}
</script>

<style scoped>
.oauth-cb {
  display: flex;
  justify-content: center;
  padding-top: 56px;
}

.oauth-cb__box {
  width: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 36px 20px;
}

.oauth-cb__spin {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  border: 3px solid #ffe0cc;
  border-top-color: var(--brand-2);
  animation: oauth-spin .8s linear infinite;
}

@keyframes oauth-spin {
  to { transform: rotate(360deg); }
}
</style>
