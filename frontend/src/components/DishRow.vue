<template>
  <div class="dish" :class="{ 'dish--out': dish.soldOut, 'dish--refined': isRefined }">
    <div class="dish__img-wrap">
      <PhImage class="dish__img" :image="dish.image" :label="dish.name.slice(0, 2)" />
      <span v-if="isRefined && dish.originPrice" class="dish__corner">爆品一口价</span>
    </div>
    <div class="dish__main">
      <div class="dish__name ellipsis">
        <span v-if="isRefined" class="tag tag--外卖">外卖</span>{{ dish.name }}
      </div>
      <div v-if="dish.description" class="dish__desc clamp-2">{{ dish.description }}</div>
      <div class="dish__meta">
        <span>月售 {{ dish.monthSales }}</span>
        <template v-if="dish.tags && dish.tags.length">
          <span v-for="t in dish.tags" :key="t" class="tag" :class="isRefined ? ['tag--pill', tagClass(t)] : 'tag--promo'">{{ t }}</span>
        </template>
        <template v-if="isRefined && dish.originPrice">
          <span class="tag tag--deal">一口价 {{ discountLabel }}</span>
        </template>
      </div>
      <div class="row row--between mt-4">
        <div>
          <template v-if="isRefined">
            <span class="price"><span class="price__sym">¥</span>{{ yuan(dish.price) }}</span>
            <span v-if="subsidy" class="subsidy-tag">已补¥{{ subsidy }}</span>
            <span v-if="dish.originPrice" class="origin-price">¥{{ yuan(dish.originPrice) }}</span>
          </template>
          <template v-else>
            <span class="price"><span class="price__sym">¥</span>{{ yuan(dish.price) }}</span>
            <span v-if="dish.originPrice" class="origin-price">¥{{ yuan(dish.originPrice) }}</span>
          </template>
        </div>
        <div class="dish__act">
          <span v-if="dish.soldOut" class="dish__out">已售完</span>
          <template v-else-if="isRefined">
            <button class="dish__grab" @click.stop="dish.hasSpec ? $emit('spec') : $emit('plus', 1)">
              去抢购
            </button>
          </template>
          <template v-else>
            <Stepper
              :quantity="quantity"
              @plus="$emit('plus', $event)"
              @minus="$emit('minus', $event)"
            />
            <span
              v-if="dish.hasSpec"
              class="dish__spec"
              role="button"
              tabindex="0"
              aria-label="选规格"
              @click.stop="$emit('spec')"
              @keydown.enter.prevent="$emit('spec')"
              @keydown.space.prevent="$emit('spec')"
            >选规格</span>
          </template>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import PhImage from './PhImage.vue'
import Stepper from './Stepper.vue'
import { yuan } from '../utils/format'

const props = defineProps({
  dish: { type: Object, required: true },
  quantity: { type: Number, default: 0 }
})

// 补贴价风格目前仅对星光牛肉面（门店 104）生效，其它门店保持原有通用样式
const REFINED_SHOP_ID = 104
const isRefined = computed(() => String(props.dish.shopId) === String(REFINED_SHOP_ID))

// 补贴额 = 划线价 - 现价（分→元），无划线价时不显示
const subsidy = computed(() => {
  if (!props.dish.originPrice || props.dish.originPrice <= props.dish.price) return ''
  return yuan(props.dish.originPrice - props.dish.price)
})
// 折扣：现价/原价 → 「6.3折」样式标签
const discountLabel = computed(() => {
  if (!props.dish.originPrice || !props.dish.price) return ''
  const d = (props.dish.price / props.dish.originPrice * 10).toFixed(1)
  return `${d}折限1件`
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
.dish.dish--refined .price {
  font-size: 19px;
  font-weight: 800;
  letter-spacing: -0.3px;
  line-height: 1;
}
.dish.dish--refined .price__sym {
  font-size: 12px;
  font-weight: 700;
  margin-right: 1px;
  position: relative;
  top: -1px;
}
.dish.dish--refined .origin-price {
  font-size: 11px;
  color: #b8bcc4;
  margin-left: 6px;
}

/* 标签：圆角胶囊 + 语义描边配色 */
.dish.dish--refined .tag--pill {
  height: 17px;
  padding: 0 7px;
  border-radius: 9px;
  border: 1px solid transparent;
  font-weight: 600;
  letter-spacing: 0.2px;
}
.dish.dish--refined .tag--gold {
  background: #fff8e8;
  color: #b7791f;
  border-color: #f3dda6;
}
.dish.dish--refined .tag--hot {
  background: #fff1ec;
  color: #d4380d;
  border-color: #ffc4ae;
}
.dish.dish--refined .tag--new {
  background: #eaf4ff;
  color: #0958d9;
  border-color: #a9cbff;
}
.dish.dish--refined .tag--default {
  background: var(--bg-page, #f5f6f8);
  color: var(--t-3);
  border-color: var(--line);
}

/* ---------- 补贴价风格（104专属，全部限定 dish--refined） ---------- */
.dish.dish--refined .dish__img-wrap { position: relative; flex: none; }
.dish.dish--refined .dish__corner {
  position: absolute; left: 0; top: 0;
  background: linear-gradient(135deg, #ff5b3d, #e8380d);
  color: #fff; font-size: 10px; font-weight: 700;
  padding: 2px 5px; border-radius: 6px 0 6px 0;
  white-space: nowrap;
}
.dish.dish--refined .tag--外卖 {
  background: #fff3e8; color: #ff6a00; border: 1px solid #ffd0a6;
  padding: 0 4px; height: 15px; margin-right: 4px; vertical-align: middle;
}
.dish.dish--refined .tag--deal {
  background: #fff; color: #f54319; border-color: #ffb99e;
}
.dish.dish--refined .subsidy-tag {
  display: inline-block; margin-left: 6px; padding: 1px 5px;
  background: linear-gradient(135deg, #ff7a45, #f54319); color: #fff;
  border-radius: 8px; font-size: 10px; font-weight: 600;
  vertical-align: middle;
}
.dish.dish--refined .dish__grab {
  border: none; border-radius: 14px; padding: 5px 12px;
  background: linear-gradient(135deg, #ff5b3d, #e8380d); color: #fff;
  font-size: 12px; font-weight: 700; cursor: pointer;
  box-shadow: 0 2px 6px rgba(232, 56, 13, .25);
}
.dish.dish--refined .dish__grab:active { transform: scale(.96); }
</style>
