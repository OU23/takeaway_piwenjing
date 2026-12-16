<template>
  <div class="app-shell" :class="{ 'app-shell--wide': route.meta.wide }">
    <router-view v-slot="{ Component }">
      <transition name="page">
        <keep-alive :include="cachedViews">
          <component :is="Component" />
        </keep-alive>
      </transition>
    </router-view>

    <TabBar v-if="showTab" />

    <!-- 全局提示 -->
    <transition-group name="toast" tag="div" class="toast-host">
      <div v-for="t in toastState.list" :key="t.id" class="toast" :class="'toast--' + t.type">
        {{ t.msg }}
      </div>
    </transition-group>

    <!-- 应用内确认弹层（替代 window.confirm） -->
    <ConfirmDialog />
  </div>
</template>

<script setup>
import { computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import TabBar from './components/TabBar.vue'
import ConfirmDialog from './components/ConfirmDialog.vue'
import { toastState } from './api/http'
import { useAppStore } from './store/app'

const route = useRoute()
const app = useAppStore()

/**
 * 底部导航的显示条件。
 *
 * 不能只依赖 route.meta.tab：首次导航未 resolve、catch-all 重定向、
 * 或后续有人调整路由声明时，合并后的 meta 可能暂时为空，
 * TabBar 会被整块 v-if 掉，首页看起来就是「没有菜单」。
 * 这里用规范路径做二次兜底，保证五个主入口始终可达。
 */
const TAB_PATHS = new Set(['/', '/nearby', '/orders', '/messages', '/mine'])
const showTab = computed(() => !!route.meta.tab || TAB_PATHS.has(route.path))

/**
 * 只缓存「浏览型」tab 页：
 * 首页/附近返回时保留滚动位置与已加载数据，避免每次切 tab 都重新请求 + 重新渲染；
 * 订单/消息/我的属于「每次都要最新」的页面，不缓存。
 */
const cachedViews = ['HomeView', 'NearbyView']

onMounted(() => {
  app.bootstrap()
})
</script>

<style scoped>
.toast-host {
  position: fixed;
  top: calc(18% + env(safe-area-inset-top, 0px));
  left: 50%;
  transform: translateX(-50%);
  z-index: 200;
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: center;
  pointer-events: none;
  width: max-content;
  max-width: 78vw;
}

.toast {
  padding: 9px 16px;
  border-radius: var(--r-btn);
  background: rgba(23, 24, 26, .88);
  color: #fff;
  font-size: var(--fs-body);
  box-shadow: var(--sh-float);
  text-align: center;
  line-height: 1.45;
}

.toast--error {
  background: rgba(229, 72, 77, .94);
}

.toast--success {
  background: rgba(18, 191, 160, .94);
}

.toast-enter-active,
.toast-leave-active {
  /* 只过渡合成属性，避免 all 触发额外样式计算 */
  transition: opacity .2s ease, transform .2s ease;
}

.toast-enter-from,
.toast-leave-to {
  opacity: 0;
  transform: translateY(-8px);
}
</style>
