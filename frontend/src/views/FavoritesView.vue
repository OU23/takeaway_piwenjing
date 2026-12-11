<template>
  <div class="page page--notab">
    <NavBar title="我的收藏" />
    <div class="page-body">
      <!-- 加载态：骨架屏，与「我的评价」一致 -->
      <div v-if="state === 'loading'">
        <div v-for="i in 3" :key="i" class="skeleton mt-12" style="height: 88px; border-radius: 10px" />
      </div>

      <!-- 错误态：说明原因 + 重试，不残留旧数据误导 -->
      <div v-else-if="state === 'error'" class="card mt-12 fav-state">
        <Icon name="alert" :size="30" color="#E24B4A" />
        <div class="text-strong mt-8">收藏加载失败</div>
        <div class="text-aux mt-4">{{ errorMsg }}</div>
        <button class="btn btn--weak mt-8" :disabled="loading" @click="load">
          {{ loading ? '重试中…' : '重新加载' }}
        </button>
      </div>

      <!-- 空态：给出明确去向 -->
      <EmptyState
        v-else-if="state === 'empty'"
        icon="heart"
        title="还没有收藏"
        desc="收藏喜欢的店铺和商品，下次进来更快找到"
        action="去逛逛"
        @action="$router.push('/')"
      />

      <!-- 数据态 -->
      <template v-else>
        <div class="fav-tip">共 {{ list.length }} 项 · 点右侧爱心可取消收藏</div>
        <div v-for="f in list" :key="f.id" class="card mt-12 fav-item">
          <PhImage class="fav-item__img" :image="f.targetImg" :label="f.targetName" />
          <div class="fav-item__main">
            <div class="row" style="gap: 6px">
              <span class="tag tag--plain">{{ f.targetType === 'SHOP' ? '店铺' : '商品' }}</span>
              <span class="text-strong ellipsis">{{ f.targetName }}</span>
            </div>
            <div class="text-aux mt-4">收藏于 {{ fmtTime(f.createdAt) }}</div>
          </div>
          <button
            class="fav-item__unfav"
            :disabled="busyIds.has(f.id)"
            :aria-label="`取消收藏 ${f.targetName}`"
            @click="onUnfavorite(f)"
          >
            <Icon name="heart" :size="20" :color="busyIds.has(f.id) ? '#C4C7CE' : '#F54319'" />
          </button>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import NavBar from '../components/NavBar.vue'
import Icon from '../components/Icon.vue'
import PhImage from '../components/PhImage.vue'
import EmptyState from '../components/EmptyState.vue'
import { listFavorites, toggleFavorite } from '../api'
import { toast } from '../api/http'
import { fmtTime } from '../utils/format'

const list = ref([])
const state = ref('loading') // loading / error / empty / ready
const errorMsg = ref('')
const loading = ref(false)
const busyIds = ref(new Set())

// 收藏状态以服务端为准：每次进入页面都重新拉取，不依赖本地缓存，
// 因此刷新、卸载重装后看到的都是真实结果。
onMounted(load)

async function load() {
  state.value = 'loading'
  errorMsg.value = ''
  loading.value = true
  try {
    const r = await listFavorites()
    list.value = r.data || []
    state.value = list.value.length ? 'ready' : 'empty'
  } catch (e) {
    list.value = []
    errorMsg.value = e?.message || '网络异常，请稍后重试'
    state.value = 'error'
  } finally {
    loading.value = false
  }
}

async function onUnfavorite(f) {
  if (busyIds.value.has(f.id)) return
  const ids = new Set(busyIds.value)
  ids.add(f.id)
  busyIds.value = ids
  try {
    await toggleFavorite(f.targetType, f.targetId)
    // 取消后从列表移除；若刚好删空则切空态，不显示"共 0 项"的假数据区
    list.value = list.value.filter((x) => x.id !== f.id)
    if (!list.value.length) state.value = 'empty'
    toast('已取消收藏', 'success')
  } catch (e) {
    // 失败时列表保持原样，用户可重试
    toast(e?.message || '取消收藏失败，请重试', 'error')
  } finally {
    const next = new Set(busyIds.value)
    next.delete(f.id)
    busyIds.value = next
  }
}
</script>

<style scoped>
.fav-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 36px 18px;
}
.fav-tip {
  padding: 12px 2px 0;
  font-size: var(--fs-aux);
  color: var(--t-3);
}
.fav-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px;
}
.fav-item__img {
  width: 64px;
  height: 64px;
  flex: none;
  border-radius: 8px;
}
.fav-item__main {
  flex: 1;
  min-width: 0;
}
.fav-item__unfav {
  flex: none;
  width: 36px;
  height: 36px;
  border: none;
  border-radius: 50%;
  background: var(--bg-sunken);
  display: grid;
  place-items: center;
  cursor: pointer;
}
.fav-item__unfav:disabled {
  opacity: .5;
  cursor: default;
}
</style>
