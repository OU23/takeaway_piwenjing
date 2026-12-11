<template>
  <div class="page page--notab">
    <NavBar title="我的评价" />
    <div class="page-body">
      <div v-if="loading">
        <div v-for="i in 3" :key="i" class="skeleton mt-12" style="height: 110px; border-radius: 10px" />
      </div>

      <template v-else>
        <div v-if="!list.length" class="empty">
          <Icon name="star" :size="30" color="#C4C7CE" />
          <div class="text-aux mt-8">还没有评价，去订单里评价一下吧</div>
        </div>

        <div v-for="r in list" :key="r.id" class="card mt-12 review">
          <!-- 评价对象：门店 + 订单号 + 评价时间 -->
          <div class="row row--between">
            <div class="review__subject">
              <span class="text-strong">{{ r.shopName }}</span>
              <span v-if="r.orderNo" class="review__order">订单 {{ r.orderNo }}</span>
            </div>
            <span class="text-aux">{{ fmtTime(r.createdAt) }}</span>
          </div>

          <!-- 核心观点：星级 + 文字评价 -->
          <div class="stars mt-4">
            <Icon
              v-for="i in 5"
              :key="i"
              name="star"
              :size="16"
              :color="i <= r.rating ? '#FF9500' : '#DADDE2'"
            />
            <span class="review__score">{{ r.rating }}.0</span>
          </div>
          <div v-if="r.content" class="text-desc mt-8 review__content">{{ r.content }}</div>

          <!-- 依据：晒图 -->
          <div v-if="r.images && r.images.length" class="imgs mt-8">
            <img
              v-for="(u, i) in r.images"
              :key="i"
              :src="u"
              class="thumb"
              :alt="`${r.shopName} 的第 ${i + 1} 张评价图`"
            />
          </div>

          <!-- 结论：商家回复 + 回复时间 -->
          <div v-if="r.reply" class="reply mt-8">
            <div class="reply__head">
              <span>商家回复</span>
              <span v-if="r.replyAt" class="reply__time">{{ fmtTime(r.replyAt) }}</span>
            </div>
            <div class="reply__text">{{ r.reply }}</div>
          </div>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import NavBar from '../components/NavBar.vue'
import Icon from '../components/Icon.vue'
import { listMyReviews } from '../api'
import { fmtTime } from '../utils/format'

const loading = ref(true)
const list = ref([])

onMounted(async () => {
  try {
    const r = await listMyReviews()
    list.value = r.data || []
  } catch (e) {
    list.value = []
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.stars {
  display: flex;
  align-items: center;
  gap: 3px;
}
.imgs {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.thumb {
  width: 76px;
  height: 76px;
  border-radius: 8px;
  object-fit: cover;
  border: 1px solid #ebedf0;
  background: #f7f8fa;
}
.reply {
  background: #fff7ed;
  border-radius: 8px;
  padding: 8px 10px;
  font-size: 13px;
  color: #a15c00;
}
.empty {
  text-align: center;
  padding: 60px 0;
}

/* 评价对象：店名为主线，订单号作补充信息，避免与店名抢视觉层级 */
.review__subject {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}
.review__order {
  font-size: var(--fs-aux);
  color: var(--t-3);
  white-space: nowrap;
}

/* 核心观点：星级后补一个数值，避免只靠数星星判断分数 */
.review__score {
  margin-left: 4px;
  font-size: var(--fs-aux);
  color: #ff9500;
  font-weight: var(--fw-title);
}
.review__content {
  line-height: 1.6;
}

/* 结论：回复人与回复时间分行，读起来是「谁、何时、说了什么」 */
.reply__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-weight: var(--fw-title);
}
.reply__time {
  font-size: var(--fs-aux);
  font-weight: 400;
  color: #c08a3c;
}
.reply__text {
  margin-top: 4px;
  line-height: 1.6;
}
</style>
