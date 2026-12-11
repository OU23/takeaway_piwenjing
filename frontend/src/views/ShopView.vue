<template>
  <div class="page page--notab" :class="{ 'page--subsidy': isRefinedShop }">
    <NavBar :brand="true" :title="shop.name || ''">
      <template #extra>
        <button
          class="shop-fav"
          :class="{ 'shop-fav--on': favorited }"
          :disabled="favLoading"
          :aria-label="favorited ? '取消收藏该店铺' : '收藏该店铺'"
          :aria-pressed="favorited"
          @click="onToggleFavorite"
        >
          <Icon name="heart" :size="18" :color="favorited ? '#F54319' : '#fff'" />
        </button>
      </template>
    </NavBar>

    <!-- 补贴门店专属：地址+搜索顶栏（仅104） -->
    <div v-if="isRefinedShop" class="shop-top">
      <button class="shop-top__loc" @click="onLocationTap">
        <Icon name="nearby" :size="16" color="currentColor" />
        <span class="ellipsis">{{ locationLabel }}</span>
        <Icon name="chevron" :size="12" color="currentColor" class="shop-top__chev" />
      </button>
      <button class="shop-top__search" aria-label="搜索店内商品" @click="onSearchTap">
        <Icon name="search" :size="18" color="currentColor" />
      </button>
    </div>

    <div v-if="!ready" style="padding: 12px">
      <div class="skeleton" style="height: 120px; border-radius: 10px" />
      <div class="skeleton mt-12" style="height: 260px; border-radius: 10px" />
    </div>

    <template v-else>
      <!-- 门店头图：补贴门店用红色促销 banner，其它门店保持原图 -->
      <div v-if="isRefinedShop" class="promo-hero">
        <div class="promo-hero__bg">
          <PhImage :image="shop.headerImg" :label="shop.name" />
        </div>
        <div class="promo-hero__mask"></div>
        <div class="promo-hero__content">
          <div class="promo-hero__brand">{{ shop.name }}</div>
          <div class="promo-hero__title">招牌爆款</div>
          <div class="promo-hero__sub">{{ heroDishName }}</div>
          <div class="promo-hero__badges">
            <span class="promo-hero__badge"><Icon name="clockFast" :size="12" /> 极速出餐</span>
            <span class="promo-hero__badge"><Icon name="nearby" :size="12" /> 到店自取</span>
            <span class="promo-hero__badge"><Icon name="truck" :size="12" /> 热饭到家</span>
          </div>
          <div class="promo-hero__strip">现点现做 · 热饭到家</div>
        </div>
      </div>
      <PhImage v-else class="shop-hero" :image="shop.headerImg" :label="shop.name" style="border-radius: 0" />

      <div class="page-body" :class="{ 'page-body--refined': isRefinedShop }" style="margin-top: -14px">
        <!-- 门店信息卡 -->
        <div class="card" :class="{ 'shop-card--refined': isRefinedShop }">
          <div v-if="isRefinedShop" class="shop-head--refined">
            <PhImage class="shop-head--refined__logo" :image="shop.logo" :label="shop.name" />
            <div class="shop-head--refined__main">
              <div class="row row--between">
                <div class="shop-name ellipsis">{{ shop.name }}</div>
                <span class="refine-open">{{ shop.statusLabel }}</span>
              </div>
              <div class="shop-head--refined__tags">
                <span class="refine-tag refine-tag--hot">即提门店</span>
                <span class="refine-tag refine-tag--blue">外卖</span>
                <span class="refine-tag refine-tag--green">新店</span>
              </div>
              <div class="shop-stats shop-stats--refined">
                <span class="text-warn"><Icon name="star" :size="11" color="#FF9500" /> {{ shop.rating }}</span>
                <span>已售 {{ shop.monthSales }}+</span>
                <span><Icon name="clockFast" :size="11" /> 约{{ shop.etaMinutes }}分钟</span>
                <span>热销榜第1名</span>
              </div>
            </div>
          </div>
          <div v-if="isRefinedShop" class="shop-card--refined__extra">
            <div v-if="shop.notice" class="shop-notice">
              <span class="tag tag--promo">公告</span>
              <span class="ellipsis">{{ shop.notice }}</span>
            </div>
            <div class="tag-list mt-8">
              <span v-for="(p, i) in promos" :key="'p' + i" class="tag tag--promo">{{ p }}</span>
              <span v-for="(t, i) in plainTags" :key="'t' + i" class="tag tag--plain">{{ t }}</span>
            </div>
          </div>
          <template v-else>
          <div class="row row--between">
            <div class="shop-name ellipsis">{{ shop.name }}</div>
            <span class="tag" :class="shop.status === 'OPEN' ? 'tag--success' : 'tag--plain'">
              {{ shop.statusLabel }}
            </span>
          </div>

          <div class="shop-stats">
            <span class="text-warn">
              <Icon name="star" :size="11" color="#FF9500" /> {{ shop.rating }}
            </span>
            <span>月售 {{ shop.monthSales }}</span>
            <span>起送 ¥{{ yuan(shop.minPrice) }}</span>
            <span>配送 ¥{{ yuan(shop.deliveryFee) }}</span>
            <span>{{ shop.distanceKm }}km</span>
          </div>

          <div class="shop-fees">
            <span><Icon name="clock" :size="11" /> {{ shop.openTime }}–{{ shop.closeTime }}</span>
            <span class="row flex-1 ellipsis" style="gap: 3px">
              <Icon name="nearby" :size="11" />
              {{ shop.address }}
            </span>
          </div>

          <div v-if="shop.notice" class="shop-notice">
            <span class="tag tag--promo">公告</span>
            <span class="ellipsis">{{ shop.notice }}</span>
          </div>

          <div ref="tagsEl" class="tag-list mt-8">
            <span v-for="(p, i) in promos" :key="'p' + i" class="tag tag--promo">{{ p }}</span>
            <span v-if="shop.pickupEnabled" class="tag tag--success">
              支持到店自取<template v-if="shop.pickupDiscount > 0"> · 减 ¥{{ yuan(shop.pickupDiscount) }}</template>
            </span>
            <span v-for="(t, i) in plainTags" :key="'t' + i" class="tag tag--plain">{{ t }}</span>
          </div>
          </template>
        </div>

        <!-- 补贴门店专属：配送方式切换 / 优惠券 / 会员卡 / Tab（仅104，位于信息卡与菜单之间） -->
        <template v-if="isRefinedShop">
          <div class="fulfill-switch">
            <button
              class="fulfill-switch__item"
              :class="{ 'fulfill-switch__item--on': fulfillMode === 'delivery' }"
              @click="fulfillMode = 'delivery'"
            >配送</button>
            <button
              class="fulfill-switch__item"
              :class="{ 'fulfill-switch__item--on': fulfillMode === 'pickup' }"
              @click="fulfillMode = 'pickup'"
            >自取</button>
            <span class="fulfill-switch__badge">更省不用等</span>
          </div>

          <div class="coupon-strip">
            <div class="coupon-strip__item">
              <span class="coupon-strip__label">超补</span>
              <span class="coupon-strip__amount">¥{{ subsidyAmount }}</span>
              <span class="coupon-strip__cond">满{{ subsidyThreshold }}可用</span>
              <span class="coupon-strip__taken">已领</span>
            </div>
            <div class="coupon-strip__item coupon-strip__item--alt">
              <span class="coupon-strip__amount">¥{{ subsidyAmount }}</span>
              <span class="coupon-strip__cond">满{{ storeThreshold }}可用</span>
              <span class="coupon-strip__note">门店加补{{ storeSubsidy }}元</span>
            </div>
            <button class="coupon-strip__more" @click="onCouponMore">更多›</button>
          </div>

          <div class="member-strip">
            <span class="member-strip__badge">超级膨胀卡</span>
            <span class="member-strip__text">再享9.8折 优惠可叠加</span>
            <button class="member-strip__btn" @click="onMemberTap">去开卡›</button>
          </div>

          <div class="shop-tabs">
            <button
              v-for="t in shopTabs"
              :key="t.key"
              class="shop-tabs__item"
              :class="{ 'shop-tabs__item--on': activeShopTab === t.key }"
              @click="activeShopTab = t.key"
            >{{ t.label }}<span v-if="t.suffix" class="shop-tabs__suffix">{{ t.suffix }}</span></button>
          </div>
        </template>

        <!-- 左分类 + 右商品 -->
        <div class="card mt-12">
          <div class="menu">
            <ul class="menu__left">
              <li
                v-for="c in categories"
                :key="c.id"
                class="menu__cat tap-card"
                :class="{ 'menu__cat--active': activeCat === c.id }"
                @click="scrollToCat(c.id)"
              >
                <span v-if="isRefinedShop" class="menu__cat-icon">{{ catIcon(c.name) }}</span>{{ c.name }}
                <i v-if="catCountMap[c.id]" class="menu__badge num">{{ catCountMap[c.id] }}</i>
              </li>
            </ul>

            <div ref="rightEl" class="menu__right" @scroll="onRightScroll">
              <div v-for="c in categories" :key="c.id" :ref="(el) => setSectionRef(c.id, el)" class="menu__section">
                <div class="menu__section-title">{{ c.name }}</div>
                <DishRow
                  v-for="d in dishesByCat[c.id] || []"
                  :key="d.id"
                  :dish="d"
                  :quantity="qtyByDish[d.id] || 0"
                  @plus="onPlus(d, $event)"
                  @minus="onMinus(d, $event)"
                  @spec="onOpenSpec(d)"
                />
              </div>
              <div class="text-aux" style="text-align: center; padding: 18px 0">
                — 已经到底了 —
              </div>
            </div>
          </div>
        </div>

        <!-- 透明厨房·品质看得见：加载中 / 失败重试 / 数据 -->
        <div v-if="qualityState === 'loading'" class="card mt-12 quality-card">
          <div class="card__title"><span>透明厨房 · 品质看得见</span></div>
          <div class="quality-skeleton">
            <div class="quality-skeleton__badge"></div>
            <div class="flex-1">
              <div class="quality-skeleton__line"></div>
              <div class="quality-skeleton__line quality-skeleton__line--short"></div>
            </div>
          </div>
        </div>

        <div v-else-if="qualityState === 'error'" class="card mt-12 quality-card">
          <div class="quality-empty">
            <div class="quality-empty__icon">!</div>
            <div class="text-aux">品质信息加载失败：{{ qualityError }}</div>
            <button class="btn btn--weak mt-8" @click="loadQuality">重试</button>
          </div>
        </div>

        <div v-else-if="qualityState === 'ready' && quality" class="card mt-12 quality-card">
          <div class="card__title">
            <span>透明厨房 · 品质看得见</span>
            <small>卫生评级 {{ quality.gradeLabel }}</small>
          </div>

          <div class="quality-grade">
            <div class="quality-grade__badge" :class="'quality-grade__badge--' + (quality.grade || 'C')">
              {{ quality.grade }}
            </div>
            <div class="flex-1" style="min-width: 0">
              <div class="text-strong">{{ quality.inspectOrg }}</div>
              <div class="text-aux mt-4">
                检查 {{ quality.inspectDate }} · 卫 {{ quality.hygieneScore }} / 环 {{ quality.envScore }} / 服 {{ quality.serviceScore }}
              </div>
              <div class="text-aux mt-4">{{ quality.promise }}</div>
            </div>
          </div>

          <!-- 后厨直播 -->
          <div v-if="quality.live" class="quality-live mt-12">
            <div class="row row--between">
              <span class="text-strong">后厨直播</span>
              <span class="quality-live__status" :class="{ 'quality-live__status--on': quality.live.status === 1 }">
                {{ quality.live.statusLabel }}
              </span>
            </div>
            <a v-if="quality.live.status === 1 && quality.live.streamUrl" :href="quality.live.streamUrl" target="_blank" rel="noopener" class="quality-live__link">
              查看实时画面 ›
            </a>
            <div v-else class="text-aux mt-4">{{ quality.live.streamUrl ? '当前未开播，稍后再来看看' : '暂未配置直播' }}</div>
          </div>

          <!-- 溯源码查询 -->
          <div class="quality-trace mt-12">
            <div class="text-strong">食材溯源</div>
            <div class="row mt-8" style="gap: 8px">
              <input v-model="traceCode" class="quality-trace__input flex-1" placeholder="输入批次号 / 检测报告编号" />
              <button class="btn btn--weak" :disabled="traceLoading" @click="doTraceQuery">{{ traceLoading ? '查询中…' : '查询' }}</button>
            </div>
            <div v-if="traceResult" class="quality-trace__result mt-8">
              <div class="text-strong">{{ traceResult.ingredient }} · {{ traceResult.origin }}</div>
              <div class="text-aux mt-4">{{ traceResult.supplier }} ｜ 批次 {{ traceResult.batchNo }} ｜ {{ traceResult.inspectResult }}</div>
            </div>
            <div v-else-if="traceError" class="quality-trace__error mt-8">
              {{ traceError }} <button class="link-btn" @click="doTraceQuery">重试</button>
            </div>
            <div v-else-if="traceQueried" class="text-aux mt-8">未查到该编码对应的食材记录</div>
          </div>

          <!-- 品质评价 -->
          <div class="quality-reviews mt-12">
            <div class="row row--between">
              <span class="text-strong">品质评价</span>
              <small class="text-aux">共 {{ quality.ratingSummary?.total || 0 }} 条 · 均分 {{ quality.ratingSummary?.avg || '-' }}</small>
            </div>
            <div v-for="r in quality.reviews || []" :key="r.id" class="quality-review">
              <div class="row row--between">
                <span>{{ '★'.repeat(r.rating || 0) }}<span class="quality-review__star-off">{{ '★'.repeat(5 - (r.rating || 0)) }}</span></span>
                <span class="text-aux">{{ r.nickname || '顾客' }}</span>
              </div>
              <div class="text-aux mt-4">{{ r.content }}</div>
            </div>
            <div v-if="!quality.reviews?.length" class="text-aux mt-8">暂无品质评价</div>

            <div class="quality-review-form mt-12">
              <div class="row" style="gap: 6px">
                <button
                  v-for="n in 5"
                  :key="n"
                  type="button"
                  class="quality-star"
                  :class="{ 'quality-star--on': n <= myRating }"
                  @click="myRating = n"
                >★</button>
                <span class="text-aux">{{ myRating ? myRating + ' 星' : '点击评分' }}</span>
              </div>
              <textarea v-model="myReview" class="quality-review-form__input mt-8" rows="2" placeholder="说说你的体验（选填）"></textarea>
              <button class="btn btn--weak mt-8" :disabled="reviewing || !myRating" @click="doSubmitReview">
                {{ reviewing ? '提交中…' : '提交评价' }}
              </button>
              <div v-if="reviewError" class="quality-review__error mt-8">
                {{ reviewError }} <button class="link-btn" @click="doSubmitReview">重试</button>
              </div>
              <div v-else-if="myRating && myRating <= 3" class="text-aux mt-8">低分评价将自动生成商家改进任务单</div>
            </div>
          </div>
        </div>
      </div>
    </template>

    <!-- 补贴门店专属：底部促销条（仅104） -->
    <div v-if="isRefinedShop" class="promo-strip">满8减7、满10减9、满15减12…加购越多，优惠越大！</div>

    <!-- 底部悬浮购物车栏 -->
    <div class="cart-bar">
      <div class="cart-bar__icon" :class="{ 'cart-bar__icon--empty': !totalQty }" ref="cartIconEl" @click="toggleCart">
        <Icon name="receipt" :size="21" color="#fff" />
        <i v-if="totalQty" class="cart-bar__badge num">{{ totalQty }}</i>
      </div>
      <div class="cart-bar__info" @click="toggleCart">
        <template v-if="totalQty">
          <div class="price"><span class="price__sym">¥</span>{{ yuan(itemAmount) }}</div>
          <div class="text-aux">另需配送费 ¥{{ yuan(shop.deliveryFee) }}</div>
        </template>
        <template v-else>
          <div class="text-aux" style="font-size: 13px">购物车是空的</div>
          <div class="text-aux">起送 ¥{{ yuan(shop.minPrice) }}</div>
        </template>
      </div>
      <button
        class="btn btn--primary cart-bar__btn"
        :disabled="!canCheckout"
        @click="goCheckout"
      >
        {{ checkoutLabel }}
      </button>
    </div>

    <!-- 购物车展开清单 -->
    <div v-if="cartOpen" class="mask" @click.self="cartOpen = false">
      <div class="sheet">
        <div class="sheet__head">
          <div>
            <div class="text-strong">已选商品</div>
            <div class="text-aux mt-4">{{ cart.shopName }}</div>
          </div>
          <button class="sheet__close" @click="cartOpen = false">
            <Icon name="close" :size="13" />
          </button>
        </div>
        <div class="sheet__body">
          <div v-for="l in cart.lines" :key="l.id" class="cart-line">
            <PhImage style="width: 44px; height: 44px" :image="l.dishImage" :label="l.dishName.slice(0, 2)" />
            <div class="flex-1">
              <div class="text-strong ellipsis">{{ l.dishName }}</div>
              <div v-if="l.specText" class="text-aux ellipsis">{{ l.specText }}</div>
            </div>
            <div style="text-align: right">
              <div class="price price--sm"><span class="price__sym">¥</span>{{ yuan(l.amount) }}</div>
              <Stepper
                class="mt-4"
                :quantity="l.quantity"
                @plus="changeLine(l, l.quantity + 1)"
                @minus="changeLine(l, l.quantity - 1)"
              />
            </div>
          </div>
        </div>
        <div class="sheet__foot row row--between">
          <button class="btn btn--weak btn--sm" @click="clearAll">清空购物车</button>
          <button class="btn btn--primary btn--sm" :disabled="!canCheckout" @click="goCheckout">
            {{ checkoutLabel }}
          </button>
        </div>
      </div>
    </div>

    <!-- 规格弹窗 -->
    <SpecSheet
      v-if="specDish"
      :dish="specDish"
      :initial-spec-ids="specInitial"
      @close="specDish = null"
      @confirm="onSpecConfirm"
    />
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import NavBar from '../components/NavBar.vue'
import Icon from '../components/Icon.vue'
import PhImage from '../components/PhImage.vue'
import DishRow from '../components/DishRow.vue'
import Stepper from '../components/Stepper.vue'
import SpecSheet from '../components/SpecSheet.vue'
import {
  addToCart, clearCart, getCart, getDish, getShopDetail, removeCartItem, updateCartItem,
  getShopQuality, queryTraceCode, submitQualityReview,
  getFavoriteStatus, toggleFavorite
} from '../api'
import { toast } from '../api/http'
import { yuan } from '../utils/format'
import { lockScroll, rafThrottle, unlockScroll } from '../utils/ui'
import { useAppStore } from '../store/app'

const route = useRoute()
const router = useRouter()
const app = useAppStore()

const shopId = route.params.shopId
// 补贴价门店（104 星光牛肉面）专属 UI，其它门店保持原样
const isRefinedShop = computed(() => String(shopId) === '104')
// 店铺收藏：状态以服务端为准（静默查询失败时保持未收藏，不打扰浏览）
const favorited = ref(false)
const favLoading = ref(false)

const fulfillMode = ref('delivery') // delivery / pickup，仅补贴门店展示切换
const activeShopTab = ref('menu') // 补贴门店 Tab：menu / review / merchant
const shopTabs = [
  { key: 'menu', label: '外卖' },
  { key: 'review', label: '点评', suffix: '100+' },
  { key: 'merchant', label: '商家' }
]
// 补贴门店分类栏图标：按名称关键词映射，无匹配用通用符号
function catIcon(name) {
  const n = String(name || '')
  if (/热销|推荐/.test(n)) return '🔥'
  if (/折扣|优惠|补贴/.test(n)) return '🏷'
  if (/买过|已购/.test(n)) return '🕘'
  if (/喜欢/.test(n)) return '💛'
  if (/面|粉|汤/.test(n)) return '🍜'
  if (/炒|锅/.test(n)) return '🍲'
  if (/套餐/.test(n)) return '🍱'
  if (/小菜|凉|卤/.test(n)) return '🥗'
  if (/饮|酒|水/.test(n)) return '🥤'
  return '·'
}
const shop = ref({})
const categories = ref([])
const dishes = ref([])
// ---- 补贴门店（104）展示用派生数据：优先真实字段，缺失项用可解释的兜底 ----
// 顶栏定位文案：取地址首段
const locationLabel = computed(() => {
  const a = String(shop.value.address || '').trim()
  return a ? (a.split(/[·\s]/)[0] || a) : '当前位置'
})
// 头图副标题：首个招牌菜名
const heroDishName = computed(() => {
  const hero = (dishes.value || []).find(d => /招牌|推荐/.test(d.name || '')) || dishes.value[0]
  return hero?.name ? `${hero.name} · 现点现做` : (shop.value.name || '')
})
// 优惠券金额：优先取划线价差额，无划线价时取门店满减数字
const subsidyAmount = computed(() => {
  const withOrigin = (dishes.value || []).filter(d => d.originPrice && d.originPrice > d.price)
  if (withOrigin.length) return yuan(Math.min(...withOrigin.map(d => d.originPrice - d.price)))
  const hit = String((shop.value.promotions || [])[0] || '').match(/(\d+)/)
  return hit ? hit[1] : '5'
})
const subsidyThreshold = computed(() => {
  const hit = String((shop.value.promotions || [])[0] || '').match(/满\s*¥?(\d+)/)
  return hit ? hit[1] : '20'
})
// 第二张券的门槛/加补：门店数据无对应字段，用固定展示值（仅UI演示）
const storeThreshold = '25'
const storeSubsidy = '6.5'

const cart = ref({ lines: [], itemAmount: 0, totalQuantity: 0 })
const ready = ref(false)
const cartOpen = ref(false)
const activeCat = ref(null)
const specDish = ref(null)
const specInitial = ref([])

// 透明厨房专区：loading / ready / error / unsupported
const quality = ref(null)
const qualityState = ref('loading')
const qualityError = ref('')
const traceCode = ref('')
const traceResult = ref(null)
const traceQueried = ref(false)
const traceLoading = ref(false)
const traceError = ref('')
const myRating = ref(0)
const myReview = ref('')
const reviewing = ref(false)
const reviewError = ref('')

/** 品质专区独立加载：失败不影响门店主链路，支持重试 */
async function loadQuality() {
  qualityState.value = 'loading'
  qualityError.value = ''
  try {
    const q = await getShopQuality(shopId)
    const data = q.data || null
    quality.value = data && data.certified ? data : null
    // 接口成功但非认证门店：专区不展示（保持 unsupported 语义，但无需打扰用户）
    qualityState.value = data && data.certified ? 'ready' : 'unsupported'
  } catch (e) {
    quality.value = null
    qualityError.value = e.message || '品质信息加载失败'
    qualityState.value = 'error'
  }
}

const rightEl = ref(null)
const cartIconEl = ref(null)
const sectionRefs = {}
let suppressSpy = false
let spyTimer = null

/* ------------------------------------------------------------------ */
/* 派生数据：一次计算，模板只做查表                                    */
/* ------------------------------------------------------------------ */
/*
 * 原实现把 dishesOf / qtyOf / catCount 直接写在模板里，每次渲染都要
 * 对全量菜品 + 全量购物车行做 filter + reduce，而 catCount 内部又嵌套
 * 调用 dishesOf 与 qtyOf —— 复杂度是 O(菜品数 × 购物车行数)。
 * 菜品上百条时，每点一次加购都会卡一下。这里统一预计算成字典。
 */
const dishesByCat = computed(() => {
  const map = Object.create(null)
  for (const d of dishes.value) {
    const key = d.categoryId
    if (!map[key]) map[key] = []
    map[key].push(d)
  }
  return map
})

const qtyByDish = computed(() => {
  const map = Object.create(null)
  for (const l of cart.value.lines || []) {
    map[l.dishId] = (map[l.dishId] || 0) + (l.quantity || 0)
  }
  return map
})

const catCountMap = computed(() => {
  const map = Object.create(null)
  for (const catId in dishesByCat.value) {
    let n = 0
    for (const d of dishesByCat.value[catId]) n += qtyByDish.value[d.id] || 0
    if (n) map[catId] = n
  }
  return map
})

/** 购物车总件数：以本地行为准，保证乐观更新后角标立刻变化 */
const totalQty = computed(() =>
  (cart.value.lines || []).reduce((sum, l) => sum + (l.quantity || 0), 0)
)

const itemAmount = computed(() => {
  const lines = cart.value.lines || []
  if (!lines.length) return 0
  return lines.reduce((sum, l) => sum + (l.amount || 0), 0)
})

const canCheckout = computed(() =>
  totalQty.value > 0 && itemAmount.value >= (shop.value.minPrice || 0)
)

const checkoutLabel = computed(() => {
  if (!totalQty.value) return `¥${yuan(shop.value.minPrice || 0)} 起送`
  const gap = (shop.value.minPrice || 0) - itemAmount.value
  return gap > 0 ? `差 ¥${yuan(gap)} 起送` : '去结算'
})

const promos = computed(() => shop.value.promotions || [])
const plainTags = computed(() =>
  (shop.value.tags || []).filter(t => !/满|减|支持到店自取/.test(t))
)

function setSectionRef(id, el) {
  if (el) sectionRefs[id] = el
}

/* ------------------------------------------------------------------ */
/* 左侧分类 ↔ 右侧滚动联动                                             */
/* ------------------------------------------------------------------ */
/*
 * 滚动时逐帧读取 el.offsetTop 会强制同步布局（layout thrashing），
 * 在低端安卓上直接表现为「滑动时左侧分类卡顿」。
 * 改为：数据就绪后测量一次各分组位置并缓存，滚动回调只查表 + rAF 节流。
 */
let sectionTops = []

function measureSections() {
  const container = rightEl.value
  if (!container) return
  const origin = container.getBoundingClientRect().top - container.scrollTop
  sectionTops = categories.value
    .map((c) => {
      const el = sectionRefs[c.id]
      if (!el) return null
      return { id: c.id, top: el.getBoundingClientRect().top - origin }
    })
    .filter(Boolean)
}

const onRightScroll = rafThrottle(() => {
  if (suppressSpy || !rightEl.value) return
  const y = rightEl.value.scrollTop + 12
  let current = sectionTops[0]?.id
  for (const s of sectionTops) {
    if (s.top <= y) current = s.id
    else break
  }
  if (current !== undefined && current !== activeCat.value) activeCat.value = current
})

function scrollToCat(catId) {
  activeCat.value = catId
  const hit = sectionTops.find((s) => s.id === catId)
  if (!hit || !rightEl.value) return
  suppressSpy = true
  rightEl.value.scrollTo({ top: Math.max(0, hit.top - 2), behavior: 'smooth' })
  if (spyTimer) clearTimeout(spyTimer)
  spyTimer = setTimeout(() => { suppressSpy = false }, 420)
}

/* ------------------------------------------------------------------ */
/* 购物车：本地乐观更新 + 串行同步                                     */
/* ------------------------------------------------------------------ */
/*
 * 原实现每次加减都要「发请求 → 再拉一次购物车」，用户点一下要等两个
 * 往返 UI 才变，弱网下像卡死；连点时请求还会乱序。
 * 现在：先改本地（立即响应），请求串行排队，最后静默校准一次。
 */
let syncChain = Promise.resolve()
let pendingSync = 0
let reconcileTimer = null
let tempLineId = -1
/**
 * 本地购物车版本号：每次乐观变更 +1。
 * 校准请求是异步的，回来时若版本号已变，说明用户在这期间又点了，
 * 这份结果是旧快照，必须丢弃，否则会把刚加进去的商品冲掉。
 */
let cartVersion = 0

function recalcTotals() {
  const lines = cart.value.lines || []
  cart.value.totalQuantity = lines.reduce((s, l) => s + (l.quantity || 0), 0)
  cart.value.itemAmount = lines.reduce((s, l) => s + (l.amount || 0), 0)
}

function enqueue(task) {
  pendingSync += 1
  syncChain = syncChain.then(async () => {
    try {
      await task()
    } catch (e) {
      /* 错误由请求拦截器统一提示 */
    } finally {
      pendingSync -= 1
      // 只有队列彻底清空才校准：请求还在飞时拉购物车，拿到的是中间态
      if (pendingSync === 0) scheduleReconcile()
    }
  })
  return syncChain
}

function scheduleReconcile() {
  if (reconcileTimer) clearTimeout(reconcileTimer)
  reconcileTimer = setTimeout(reconcile, 600)
}

/**
 * 用服务端真值校准本地购物车。
 * 注意：队列非空时直接返回，而不是「放弃校准」——
 * 剩余请求落地时 enqueue 的 finally 会重新排期，所以不会漏掉。
 * （早先的写法在这里 return 且不重试，弱网下临时行会永久残留。）
 */
async function reconcile() {
  reconcileTimer = null
  if (pendingSync > 0) return

  const version = cartVersion
  try {
    const c = await getCart(shopId)
    if (version !== cartVersion || pendingSync > 0) {
      // 校准期间用户又操作了，本次结果已过期
      scheduleReconcile()
      return
    }
    if (c?.data) {
      cart.value = c.data
      app.refreshCartCount()
    }
  } catch (e) {
    /* 校准失败不影响本地状态，下次操作会再校准 */
  }
}

/** 乐观加购：同商品同规格自动合并（与服务端规则一致） */
function optimisticAdd(dish, specText, unitPrice, quantity) {
  const lines = cart.value.lines || (cart.value.lines = [])
  const hit = lines.find((l) => l.dishId === dish.id && (l.specText || '') === (specText || ''))
  if (hit) {
    hit.quantity += quantity
    hit.amount = (hit.unitPrice || unitPrice) * hit.quantity
  } else {
    lines.push({
      id: tempLineId--,
      dishId: dish.id,
      dishName: dish.name,
      dishImage: dish.image,
      specText: specText || '',
      unitPrice,
      quantity,
      amount: unitPrice * quantity
    })
  }
  cartVersion += 1
  recalcTotals()
}

/** 乐观改量 / 删除 */
function optimisticChange(line, quantity) {
  const lines = cart.value.lines || []
  const idx = lines.findIndex((l) => l.id === line.id)
  if (idx < 0) return
  if (quantity <= 0) {
    lines.splice(idx, 1)
  } else {
    const l = lines[idx]
    l.quantity = quantity
    l.amount = (l.unitPrice || 0) * quantity
  }
  cartVersion += 1
  recalcTotals()
  if (!lines.length) cartOpen.value = false
}

/** 从规格 id 推导展示文案与单价（用于乐观占位行） */
function specInfoOf(dish, specIds) {
  const names = []
  let delta = 0
  for (const g of dish.specGroups || []) {
    for (const o of g.options || []) {
      if (specIds.includes(o.id)) {
        names.push(o.name)
        delta += o.priceDelta || 0
      }
    }
  }
  return { text: names.join(' / '), unitPrice: (dish.price || 0) + delta }
}

/* ------------------------------------------------------------------ */
/* 加购动效：商品飞入购物车（SRS 5.4.3 反馈规范）                       */
/* ------------------------------------------------------------------ */
function flyToCart(evt, label) {
  const from = evt?.currentTarget?.getBoundingClientRect?.()
  const to = cartIconEl.value?.getBoundingClientRect?.()
  if (!from || !to) return
  // 尊重系统「减弱动态效果」
  if (window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) return

  const size = 18
  const x0 = from.left + from.width / 2
  const y0 = from.top + from.height / 2
  const x1 = to.left + to.width / 2
  const y1 = to.top + to.height / 2
  const dx = x1 - x0
  const dy = y1 - y0

  const dot = document.createElement('div')
  dot.className = 'fly-dot'
  dot.textContent = label || ''
  dot.style.left = `${x0 - size / 2}px`
  dot.style.top = `${y0 - size / 2}px`
  document.body.appendChild(dot)

  const anim = dot.animate(
    [
      { transform: 'translate3d(0,0,0) scale(1)', opacity: 1, offset: 0 },
      // 中途抬高，模拟抛物线顶点
      { transform: `translate3d(${dx * 0.55}px, ${Math.min(dy, 0) - 90}px, 0) scale(.85)`, opacity: 1, offset: 0.5 },
      { transform: `translate3d(${dx}px, ${dy}px, 0) scale(.35)`, opacity: 0.15, offset: 1 }
    ],
    { duration: 560, easing: 'cubic-bezier(.32,.72,.28,1)' }
  )
  anim.onfinish = () => dot.remove()
  anim.oncancel = () => dot.remove()

  // 购物车图标被「砸」一下
  const icon = cartIconEl.value
  if (icon) {
    icon.classList.remove('cart-bar__icon--bump')
    // 强制重排，保证连续加购时动画能重复播放
    void icon.offsetWidth
    icon.classList.add('cart-bar__icon--bump')
    setTimeout(() => icon.classList.remove('cart-bar__icon--bump'), 320)
  }
}

/* ------------------------------------------------------------------ */
/* 数据加载                                                            */
/* ------------------------------------------------------------------ */
let locked = false

onMounted(async () => {
  try {
    const [d, c] = await Promise.all([
      getShopDetail(shopId), getCart(shopId)
    ])
    shop.value = d.data.shop
    categories.value = d.data.categories || []
    dishes.value = d.data.dishes || []
    cart.value = c.data || { lines: [] }
    activeCat.value = categories.value[0]?.id || null
    // 品质专区独立加载，失败不拖垮门店主链路
    loadQuality()
    loadFavoriteStatus()
  } finally {
    ready.value = true
  }
  await nextTick()
  measureSections()
  window.addEventListener('resize', measureSections)
})

/* ------------------------ 店铺收藏（SRS 5.2.9） ------------------------ */
async function loadFavoriteStatus() {
  try {
    const r = await getFavoriteStatus('SHOP', shopId)
    favorited.value = !!r?.data?.favorited
  } catch {
    // 静默失败：收藏状态是辅助信息，不该挡住门店浏览
    favorited.value = false
  }
}

async function onToggleFavorite() {
  if (favLoading.value) return
  favLoading.value = true
  try {
    const r = await toggleFavorite('SHOP', shopId)
    favorited.value = !!r?.data?.favorited
    toast(favorited.value ? '已收藏该店铺' : '已取消收藏', 'success')
  } catch (e) {
    toast(e?.message || '操作失败，请重试', 'error')
  } finally {
    favLoading.value = false
  }
}

/* 透明厨房：溯源码查询 / 评分提交 */
async function doTraceQuery() {
  if (!traceCode.value.trim() || traceLoading.value) return
  traceLoading.value = true
  traceError.value = ''
  traceQueried.value = false
  traceResult.value = null
  try {
    const r = await queryTraceCode(shopId, traceCode.value.trim())
    traceResult.value = r.data || null
    traceQueried.value = !traceResult.value  // 查无结果 → 空态文案
  } catch (e) {
    traceError.value = e.message || '查询失败，请稍后重试'  // 网络/服务异常 → 错误态+重试
    traceQueried.value = false
  } finally {
    traceLoading.value = false
  }
}

async function doSubmitReview() {
  if (!myRating.value || reviewing.value) return
  reviewing.value = true
  reviewError.value = ''
  try {
    await submitQualityReview(shopId, { rating: myRating.value, content: myReview.value.trim() })
    toast(myRating.value <= 3 ? '已提交，商家将收到改进任务' : '评价已提交', 'success')
    // 提交成功后才清空输入；失败则保留用户填写内容
    myRating.value = 0
    myReview.value = ''
    const r = await getShopQuality(shopId)
    if (r.data && r.data.certified) quality.value = r.data
  } catch (e) {
    reviewError.value = e.message || '提交失败，请重试'
  } finally {
    reviewing.value = false
  }
}

onBeforeUnmount(() => {
  window.removeEventListener('resize', measureSections)
  if (spyTimer) clearTimeout(spyTimer)
  if (reconcileTimer) clearTimeout(reconcileTimer)
  if (locked) unlockScroll()
})

/* 弹层打开时锁定背景滚动，避免滚动穿透 */
watch(
  () => cartOpen.value || !!specDish.value,
  (open) => {
    if (open && !locked) {
      lockScroll()
      locked = true
    } else if (!open && locked) {
      unlockScroll()
      locked = false
    }
  }
)

/* ------------------------------------------------------------------ */
/* 加购 / 减购                                                         */
/* ------------------------------------------------------------------ */
/** 打开规格弹窗：`+` 号与「选规格」标签共用同一入口，避免两处行为分叉 */
function onOpenSpec(dish) {
  if (dish.soldOut) return
  specDish.value = dish
  specInitial.value = []
}

async function onPlus(dish, evt) {
  if (dish.soldOut) return
  if (dish.hasSpec) {
    onOpenSpec(dish)
    return
  }
  // 先给动效反馈，再改状态：用户点下去就有回应
  flyToCart(evt, dish.name.slice(0, 1))
  // 立即响应，不等网络
  optimisticAdd(dish, '', dish.price, 1)
  enqueue(async () => {
    const r = await addToCart({ dishId: dish.id, specIds: [], quantity: 1 })
    // 没有未落地的本地行时，直接用返回的权威购物车替换
    if (r?.data && !(cart.value.lines || []).some((l) => l.id < 0)) {
      cart.value = r.data
      app.refreshCartCount()
    }
  })
}

/** 减购：优先减掉该商品最后一条购物车记录 */
async function onMinus(dish) {
  const lines = (cart.value.lines || []).filter((l) => l.dishId === dish.id)
  if (!lines.length) return
  changeLine(lines[lines.length - 1], lines[lines.length - 1].quantity - 1)
}

async function onSpecConfirm({ specIds, quantity }) {
  const dish = specDish.value
  if (!dish) return
  specDish.value = null

  const info = specInfoOf(dish, specIds)
  optimisticAdd(dish, info.text, info.unitPrice, quantity)

  enqueue(async () => {
    const r = await addToCart({ dishId: dish.id, specIds, quantity })
    if (r?.data && !(cart.value.lines || []).some((l) => l.id < 0)) {
      cart.value = r.data
      app.refreshCartCount()
    }
  })

  toast(`已加入「${dish.name}」×${quantity}`, 'success')

  // 后台刷新该菜品（拿最新规格默认值），不阻塞加购反馈
  enqueue(async () => {
    const d = await getDish(dish.id)
    const idx = dishes.value.findIndex((x) => x.id === dish.id)
    if (idx > -1 && d?.data) dishes.value.splice(idx, 1, d.data)
  })
}

function changeLine(line, quantity) {
  const isTemp = line.id < 0
  // 先在本地落定，UI 立即响应
  optimisticChange(line, quantity)

  if (isTemp) {
    /*
     * 这一行还没落地（服务端 id 未知）。
     * 不能只改本地：用户「点 + 后立刻点 -」时，加购请求仍在队列里，
     * 等它落地后服务端会多出一件，只靠校准会让商品「减了又回来」。
     * 正确做法是排到队尾，等加购完成后再定位真实行执行减 / 删。
     */
    enqueue(async () => {
      const c = await getCart(shopId)
      const real = (c?.data?.lines || []).find(
        (l) => l.dishId === line.dishId && (l.specText || '') === (line.specText || '')
      )
      if (!real) return
      if (quantity <= 0) await removeCartItem(real.id)
      else await updateCartItem(real.id, quantity)
    })
    return
  }

  enqueue(async () => {
    if (quantity <= 0) await removeCartItem(line.id)
    else await updateCartItem(line.id, quantity)
  })
}

/* ---- 补贴门店顶栏/优惠券/会员条的轻量交互（仅104可见） ---- */
function onLocationTap() {
  toast(`当前配送至：${locationLabel.value}`, 'info')
}
function onSearchTap() {
  toast('店内搜索即将开放', 'info')
}
function onCouponMore() {
  toast('更多优惠券即将开放', 'info')
}
function onMemberTap() {
  toast('会员卡开通即将开放', 'info')
}

async function clearAll() {
  cart.value = { ...cart.value, lines: [] }
  cartVersion += 1
  recalcTotals()
  cartOpen.value = false
  toast('购物车已清空')
  enqueue(async () => {
    await clearCart(shopId)
  })
}

function toggleCart() {
  if (!totalQty.value) {
    toast('购物车还是空的，先选点好吃的', 'info')
    return
  }
  cartOpen.value = !cartOpen.value
}

function goCheckout() {
  if (!canCheckout.value) {
    toast(`还差 ¥${yuan((shop.value.minPrice || 0) - itemAmount.value)} 起送`, 'error')
    return
  }
  router.push(`/checkout/${shopId}`)
}
</script>

<style scoped>
/* 店铺收藏按钮：NavBar extra 内，默认白描边图标，收藏后加浅底强调 */
.shop-fav {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border: none;
  border-radius: 50%;
  background: transparent;
  cursor: pointer;
}
.shop-fav--on {
  background: rgba(255, 255, 255, .22);
}
.shop-fav:disabled { opacity: .5; cursor: default; }

.shop-hero {
  width: 100%;
  height: 132px;
  border-radius: 0;
}

.shop-name {
  font-size: var(--fs-title-lg);
  font-weight: var(--fw-title);
  max-width: 70%;
}

.shop-stats,
.shop-fees {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: var(--fs-aux);
  color: var(--t-3);
  margin-top: 7px;
}

.shop-stats span {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

.shop-notice {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 8px;
  padding: 7px 8px;
  background: var(--bg-sunken);
  border-radius: var(--r-img);
  font-size: var(--fs-aux);
  color: var(--t-2);
}

/* ---------------- 左分类右商品 ---------------- */
.menu {
  display: flex;
  gap: 8px;
  height: 58vh;
  min-height: 380px;
}

.menu__left {
  width: 82px;
  flex-shrink: 0;
  overflow-y: auto;
  background: var(--bg-sunken);
  border-radius: var(--r-img);
}

.menu__cat {
  padding: 11px 6px;
  font-size: var(--fs-body);
  color: var(--t-2);
  text-align: center;
  position: relative;
}

.menu__cat--active {
  background: var(--bg-card);
  color: var(--brand-3);
  font-weight: var(--fw-title);
}

.menu__badge {
  position: absolute;
  top: 6px;
  right: 6px;
  min-width: 14px;
  height: 14px;
  border-radius: 7px;
  background: var(--c-price);
  color: #fff;
  font-size: 9px;
  line-height: 14px;
  text-align: center;
}

.menu__right {
  flex: 1;
  overflow-y: auto;
  padding-left: 4px;
}
/*
 * 补贴门店遮挡修复：
 * 整页风格头部新增地址栏/banner/优惠券/会员条/Tab 约 250px，
 * 首条商品 top 已达 710px，而固定促销条+购物车从 721px 起，
 * 继续用 58vh 内部滚动会让首屏商品被压住且够不着。
 * 统一改为页面整体滚动、menu 自适应高度，所有尺寸下商品均可完整触达。
 */
.page--subsidy .menu { height: auto; min-height: 0; }
.page--subsidy .menu__left,
.page--subsidy .menu__right { overflow-y: visible; }
.page--subsidy .menu__right { padding-bottom: 8px; }
.page--subsidy.page { padding-bottom: 118px; }

/*
 * 右侧分组标题做成「通栏色带」而不是普通文字：
 * 左菜单项已经是「热销/主食/小食」，若右栏标题也是白底纯文字，
 * 两者吸顶后并排同高会被误读成重复渲染。用浅灰底 + 小字号 + 品牌竖条，
 * 让右侧读起来是「分组分隔条」，左侧读起来是「导航」。
 */
.menu__section-title {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: var(--fs-aux);
  font-weight: var(--fw-title);
  color: var(--t-2);
  letter-spacing: .04em;
  padding: 4px 8px;
  margin-bottom: 2px;
  border-radius: var(--r-tag);
  background: var(--bg-sunken);
  position: sticky;
  top: 0;
  z-index: 2;
}

.menu__section-title::before {
  content: '';
  width: 2px;
  height: 9px;
  border-radius: 1px;
  background: var(--brand-3);
  flex-shrink: 0;
}

/* ---------------- 购物车栏 ---------------- */
.cart-bar {
  position: fixed;
  left: 50%;
  transform: translateX(-50%);
  bottom: 0;
  width: 100%;
  max-width: var(--app-max);
  height: calc(58px + env(safe-area-inset-bottom, 0px));
  padding-bottom: env(safe-area-inset-bottom, 0px);
  background: #23262C;
  display: flex;
  align-items: center;
  gap: 10px;
  padding-left: 14px;
  padding-right: 10px;
  z-index: 35;
}

.cart-bar__icon {
  width: 46px;
  height: 46px;
  border-radius: 50%;
  background: var(--brand-grad);
  display: flex;
  align-items: center;
  justify-content: center;
  position: relative;
  flex-shrink: 0;
  box-shadow: var(--sh-brand);
}

.cart-bar__icon--empty {
  background: #3A3F47;
  box-shadow: none;
}

.cart-bar__badge {
  position: absolute;
  top: -3px;
  right: -4px;
  min-width: 17px;
  height: 17px;
  padding: 0 4px;
  border-radius: 9px;
  background: var(--c-error);
  color: #fff;
  font-size: 10px;
  line-height: 17px;
  text-align: center;
}

.cart-bar__info {
  flex: 1;
  min-width: 0;
  color: #fff;
}

.cart-bar__info .text-aux {
  color: rgba(255, 255, 255, .6);
}

.cart-bar__btn {
  height: 40px;
  min-width: 100px;
  flex-shrink: 0;
}

/* ---------------- 购物车行 ---------------- */
.cart-line {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 0;
}

.cart-line + .cart-line {
  border-top: 1px solid var(--line);
}

/* 透明厨房专区 */
.quality-grade {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px;
  background: linear-gradient(135deg, #f0faf6, #f7fbf5);
  border-radius: 10px;
}
/* 加载骨架 / 空态 / 错误态 */
.quality-skeleton { display: flex; align-items: center; gap: 12px; padding: 10px; }
.quality-skeleton__badge { flex: none; width: 46px; height: 46px; border-radius: 10px; background: #ebedf0; }
.quality-skeleton__line { height: 12px; border-radius: 6px; background: #ebedf0; margin-bottom: 8px; animation: q-pulse 1.4s ease-in-out infinite; }
.quality-skeleton__line--short { width: 60%; margin-bottom: 0; }
@keyframes q-pulse { 0%,100% { opacity: 1 } 50% { opacity: .45 } }
.quality-empty { display: flex; flex-direction: column; align-items: center; gap: 10px; padding: 20px; text-align: center; }
.quality-empty__icon { width: 36px; height: 36px; border-radius: 50%; background: #fff1f0; color: #f56c6c; display: flex; align-items: center; justify-content: center; font-size: 20px; font-weight: 700; }
.quality-trace__error, .quality-review__error { padding: 8px 10px; border-radius: 6px; background: #fff1f0; color: #c0392b; font-size: 12px; }
.link-btn { border: none; background: none; color: #1677ff; padding: 0 2px; cursor: pointer; font-size: inherit; }
.quality-grade__badge {
  flex: none;
  width: 46px;
  height: 46px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  font-weight: 800;
  color: #fff;
  background: #12bfa0;
}
.quality-grade__badge--b { background: #f5a623; }
.quality-grade__badge--c { background: #969799; }
.quality-live, .quality-trace, .quality-reviews {
  padding-top: 12px;
  border-top: 1px solid var(--line);
}
.quality-live__status {
  font-size: 12px;
  padding: 2px 8px;
  border-radius: 10px;
  background: #f2f3f5;
  color: #646566;
}
.quality-live__status--on { background: #e8f8f2; color: #0f8a78; }
.quality-live__link { display: block; margin-top: 6px; color: #1677ff; font-size: 13px; }
.quality-trace__input {
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 8px 10px;
  font-size: 13px;
  background: #fff;
}
.quality-trace__result {
  padding: 10px;
  border-radius: 8px;
  background: #f7f8fa;
}
.quality-review { padding: 10px 0; border-bottom: 1px solid var(--line); }
.quality-review__star-off { color: #dcdee0; }
.quality-star {
  border: none;
  background: none;
  font-size: 24px;
  line-height: 1;
  padding: 0 2px;
  color: #dcdee0;
}
.quality-star--on { color: #ffb03a; }
.quality-review-form__input {
  width: 100%;
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 8px 10px;
  font-size: 13px;
  resize: vertical;
  background: #fff;
}

/* ---------- 补贴门店专属 UI（v-if 仅104渲染，其它门店无这些DOM） ---------- */
.fulfill-switch {
  display: flex; align-items: center; gap: 0; margin: 10px 12px 0;
  background: #fff; border-radius: 20px; padding: 3px;
  box-shadow: 0 2px 10px rgba(0,0,0,.06); position: relative;
}
.fulfill-switch__item {
  flex: 0 0 84px; text-align: center; padding: 7px 0; border: none;
  background: transparent; border-radius: 16px; font-size: 14px; font-weight: 600;
  color: var(--t-2); cursor: pointer;
}
.fulfill-switch__item--on {
  background: linear-gradient(135deg, #ffb84d, #ff8a1f); color: #fff;
  box-shadow: 0 2px 6px rgba(255,138,31,.3);
}
.fulfill-switch__badge {
  position: absolute; right: 10px; top: -8px; font-size: 9px;
  background: #f54319; color: #fff; padding: 2px 6px; border-radius: 8px;
}
.menu__cat-icon { display: inline-block; margin-right: 4px; font-size: 12px; }
.promo-strip {
  position: fixed; left: 0; right: 0; bottom: 62px; z-index: 20;
  background: linear-gradient(90deg, #ff5b3d, #e8380d); color: #fff;
  font-size: 11px; text-align: center; padding: 5px 8px;
}

/* ================= 补贴门店整页风格（全部限定 page--subsidy，其它门店无这些DOM） ================= */
.page--subsidy .shop-top {
  display: flex; align-items: center; gap: 8px;
  padding: 6px 12px; background: #fff;
}
.page--subsidy .shop-top__loc {
  display: flex; align-items: center; gap: 3px; flex: 1; min-width: 0;
  border: none; background: transparent; padding: 4px 0;
  font-size: 14px; font-weight: 600; color: var(--t-1); text-align: left;
}
.page--subsidy .shop-top__chev { transform: rotate(90deg); color: var(--t-3); }
.page--subsidy .shop-top__search {
  width: 32px; height: 32px; flex: none; display: flex; align-items: center; justify-content: center;
  border: none; background: transparent; color: var(--t-2);
}

.page--subsidy .promo-hero {
  position: relative; height: 188px; overflow: hidden; background: #b8231a;
}
.page--subsidy .promo-hero__bg,
.page--subsidy .promo-hero__bg :deep(.ph),
.page--subsidy .promo-hero__bg :deep(.ph__img) { position: absolute; inset: 0; width: 100%; height: 100%; }
.page--subsidy .promo-hero__bg :deep(.ph__img) { object-position: center 30%; }
.page--subsidy .promo-hero__mask {
  position: absolute; inset: 0;
  background: linear-gradient(100deg, rgba(150,18,10,.92) 0%, rgba(168,24,14,.72) 48%, rgba(160,20,10,.12) 100%);
}
.page--subsidy .promo-hero__content { position: absolute; inset: 0; padding: 16px 14px; color: #fff; }
.page--subsidy .promo-hero__brand { font-size: 14px; font-weight: 700; opacity: .9; letter-spacing: 2px; }
.page--subsidy .promo-hero__title {
  font-size: 40px; font-weight: 900; letter-spacing: 2px; line-height: 1.15; margin-top: 6px;
  text-shadow: 0 2px 0 #8c130c, 0 4px 10px rgba(0,0,0,.3);
}
.page--subsidy .promo-hero__sub { font-size: 15px; font-weight: 600; margin-top: 2px; color: #ffe9b0; }
.page--subsidy .promo-hero__badges { display: flex; gap: 6px; margin-top: 12px; flex-wrap: wrap; }
.page--subsidy .promo-hero__badge {
  display: inline-flex; align-items: center; gap: 2px;
  background: rgba(0,0,0,.28); border: 1px solid rgba(255,255,255,.35);
  border-radius: 10px; padding: 2px 7px; font-size: 10px;
}
.page--subsidy .promo-hero__strip {
  display: inline-block; margin-top: 12px; padding: 3px 9px;
  background: linear-gradient(90deg, #ffd447, #ff9f1a); color: #7a2a00;
  border-radius: 11px; font-size: 11px; font-weight: 700;
}

.page--subsidy .page-body--refined { margin-top: -10px !important; }
.page--subsidy .shop-card--refined { padding: 12px; }
.page--subsidy .shop-head--refined { display: flex; gap: 10px; align-items: flex-start; }
.page--subsidy .shop-head--refined__logo { width: 64px; height: 64px; flex: none; border-radius: 8px; }
.page--subsidy .shop-head--refined__main { flex: 1; min-width: 0; }
.page--subsidy .shop-head--refined__main .shop-name { font-size: 18px; max-width: none; }
.page--subsidy .refine-open { font-size: 11px; color: #0f9d76; }
.page--subsidy .shop-head--refined__tags { display: flex; gap: 5px; margin-top: 5px; }
.page--subsidy .refine-tag { font-size: 10px; padding: 1px 5px; border-radius: 3px; }
.page--subsidy .refine-tag--hot { background: #fff1e8; color: #f54319; }
.page--subsidy .refine-tag--blue { background: #eaf4ff; color: #1677ff; }
.page--subsidy .refine-tag--green { background: #eaf8f1; color: #0f9d76; }
.page--subsidy .shop-stats--refined { gap: 12px; margin-top: 8px; font-size: 11px; }
.page--subsidy .shop-card--refined__extra { margin-top: 10px; }

.page--subsidy .fulfill-switch { margin: 10px 0 0; }
.page--subsidy .coupon-strip {
  display: flex; align-items: stretch; gap: 6px; margin-top: 10px;
  background: #fff5f2; border-radius: 8px; padding: 8px;
}
.page--subsidy .coupon-strip__item {
  display: flex; align-items: center; flex-wrap: wrap; gap: 3px;
  background: #fff; border: 1px solid #ffd6c8; border-radius: 6px;
  padding: 5px 7px; flex: 1; min-width: 0;
}
.page--subsidy .coupon-strip__item--alt { border-color: #ffe0b2; }
.page--subsidy .coupon-strip__label {
  font-size: 9px; color: #fff; background: #f54319; border-radius: 3px; padding: 1px 3px;
}
.page--subsidy .coupon-strip__amount { font-size: 16px; font-weight: 800; color: #f54319; }
.page--subsidy .coupon-strip__cond { font-size: 10px; color: var(--t-3); }
.page--subsidy .coupon-strip__taken { font-size: 9px; color: #999; margin-left: auto; }
.page--subsidy .coupon-strip__note { font-size: 9px; color: #e08a1a; width: 100%; }
.page--subsidy .coupon-strip__more {
  border: none; background: transparent; color: #f54319; font-size: 11px; white-space: nowrap; padding: 0 2px;
}

.page--subsidy .member-strip {
  display: flex; align-items: center; gap: 7px; margin-top: 8px;
  background: linear-gradient(90deg, #fff6e2, #ffefd0); border-radius: 8px; padding: 7px 9px;
}
.page--subsidy .member-strip__badge {
  font-size: 10px; font-weight: 700; color: #fff;
  background: linear-gradient(90deg, #8a5a2b, #c9964f); border-radius: 4px; padding: 2px 6px;
}
.page--subsidy .member-strip__text { flex: 1; font-size: 11px; color: #8a5a2b; }
.page--subsidy .member-strip__btn { border: none; background: transparent; color: #a8722f; font-size: 11px; }

.page--subsidy .shop-tabs {
  display: flex; gap: 22px; align-items: center; margin-top: 12px;
  background: #fff; border-radius: 8px 8px 0 0; padding: 10px 12px 6px;
}
.page--subsidy .shop-tabs__item {
  position: relative; border: none; background: transparent;
  font-size: 15px; color: var(--t-2); padding: 4px 0 8px;
}
.page--subsidy .shop-tabs__item--on { color: #f54319; font-weight: 700; }
.page--subsidy .shop-tabs__item--on::after {
  content: ''; position: absolute; left: 50%; bottom: 2px; transform: translateX(-50%);
  width: 18px; height: 3px; border-radius: 2px; background: #f54319;
}
.page--subsidy .shop-tabs__suffix { font-size: 10px; color: var(--t-3); margin-left: 2px; }
</style>
