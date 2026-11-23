<template>
  <div class="dish" :class="{ 'dish--out': dish.soldOut }">
    <PhImage class="dish__img" :image="dish.image" :label="dish.name.slice(0, 2)" />
    <div class="dish__main">
      <div class="dish__name ellipsis">{{ dish.name }}</div>
      <div v-if="dish.description" class="dish__desc clamp-2">{{ dish.description }}</div>
      <div class="dish__meta">
        <span>月售 {{ dish.monthSales }}</span>
        <template v-if="dish.tags && dish.tags.length">
          <span v-for="t in dish.tags" :key="t" class="tag tag--pill" :class="tagClass(t)">{{ t }}</span>
        </template>
      </div>
      <div class="row row--between mt-4">
        <div>
          <span class="price"><span class="price__sym">¥</span>{{ yuan(dish.price) }}</span>
          <span v-if="dish.originPrice" class="origin-price">¥{{ yuan(dish.originPrice) }}</span>
        </div>
        <div class="dish__act">
          <span v-if="dish.soldOut" class="dish__out">已售完</span>
          <Stepper
            v-else
            :quantity="quantity"
            @plus="$emit('plus', $event)"
            @minus="$emit('minus', $event)"
          />
          <span
            v-if="dish.hasSpec && !dish.soldOut"
            class="dish__spec"
            role="button"
            tabindex="0"
            aria-label="选规格"
            @click.stop="$emit('spec')"
            @keydown.enter.prevent="$emit('spec')"
            @keydown.space.prevent="$emit('spec')"
          >选规格</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import PhImage from './PhImage.vue'
import Stepper from './Stepper.vue'
import { yuan } from '../utils/format'

defineProps({
  dish: { type: Object, required: true },
  quantity: { type: Number, default: 0 }
})

defineEmits(['plus', 'minus', 'spec'])

/** 标签语义配色：招牌金 / 热销红 / 新品蓝 / 其它默认 */
function tagClass(t) {
  const s = String(t)
  if (/招牌|推荐|经典/.test(s)) return 'tag--gold'
  if (/热销|爆款|限时|特惠/.test(s)) return 'tag--hot'
  if (/新品|新上/.test(s)) return 'tag--new'
  return 'tag--default'
}
</script>

<style scoped>
.dish {
  display: flex;
  gap: 10px;
  padding: 12px 0;
}

.dish + .dish {
  border-top: 1px solid var(--line);
}

.dish--out .dish__name,
.dish--out .dish__desc {
  color: var(--t-3);
}

.dish__img {
  width: 74px;
  height: 74px;
  flex-shrink: 0;
}

.dish__main {
  flex: 1;
  min-width: 0;
}

.dish__name {
  font-size: var(--fs-title);
  font-weight: var(--fw-title);
}

.dish__desc {
  font-size: var(--fs-aux);
  color: var(--t-3);
  margin-top: 3px;
  line-height: 1.35;
}

.dish__meta {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: var(--fs-aux);
  color: var(--t-3);
  margin-top: 4px;
}

.dish__act {
  display: flex;
  /* 竖向排列：步进器在上，「选规格」提示在下，避免绝对定位溢出到卡片外被裁切 */
  flex-direction: column;
  align-items: flex-end;
  gap: 3px;
}

.dish__spec {
  font-size: 10px;
  line-height: 1.2;
  color: var(--t-3);
  white-space: nowrap;
}

.dish__out {
  font-size: var(--fs-aux);
  color: var(--t-3);
  border: 1px solid var(--line-strong);
  border-radius: var(--r-tag);
  padding: 2px 6px;
}

/* ---------- 精致胶囊风：价格与标签（局部覆盖全局类，不影响其它页面） ---------- */
.dish .price {
  font-size: 19px;
  font-weight: 800;
  letter-spacing: -0.3px;
  line-height: 1;
}
.dish .price__sym {
  font-size: 12px;
  font-weight: 700;
  margin-right: 1px;
  position: relative;
  top: -1px;
}
.dish .origin-price {
  font-size: 11px;
  color: #b8bcc4;
  margin-left: 6px;
}

/* 标签：圆角胶囊 + 语义描边配色 */
.dish .tag--pill {
  height: 17px;
  padding: 0 7px;
  border-radius: 9px;
  border: 1px solid transparent;
  font-weight: 600;
  letter-spacing: 0.2px;
}
.dish .tag--gold {
  background: #fff8e8;
  color: #b7791f;
  border-color: #f3dda6;
}
.dish .tag--hot {
  background: #fff1ec;
  color: #d4380d;
  border-color: #ffc4ae;
}
.dish .tag--new {
  background: #eaf4ff;
  color: #0958d9;
  border-color: #a9cbff;
}
.dish .tag--default {
  background: var(--bg-page, #f5f6f8);
  color: var(--t-3);
  border-color: var(--line);
}
</style>
