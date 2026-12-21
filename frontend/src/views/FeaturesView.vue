<template>
  <div class="page page--notab features-page">
    <NavBar title="功能介绍" />

    <header class="features-hero">
      <div class="features-hero__inner">
        <span class="features-hero__eyebrow">数创星光外卖 · 功能全景</span>
        <h1 class="features-hero__title">从点餐到售后，一站完成</h1>
        <p class="features-hero__desc">
          面向顾客、商家与运营人员的完整外卖原型：浏览门店、下单支付、订单履约、邀请增长、客服帮助与后台管理。
        </p>
        <div class="features-hero__actions">
          <button type="button" class="btn btn--ghost btn--sm" @click="router.push('/')">开始点餐</button>
          <button type="button" class="btn btn--weak btn--sm" @click="router.push('/login')">登录账号</button>
        </div>
      </div>
    </header>

    <main class="features-main">
      <section class="features-intro">
        <h2>核心能力</h2>
        <p>按使用目标划分，每个模块都给出用途、适用场景与关键亮点，便于快速了解系统能力边界。</p>
      </section>

      <section class="features-grid" aria-label="功能模块列表">
        <article v-for="f in features" :key="f.name" class="feature-card">
          <div class="feature-card__head">
            <span class="feature-card__icon" :style="{ background: f.color }">
              <Icon :name="f.icon" :size="20" color="#fff" />
            </span>
            <div class="feature-card__heading">
              <h3>{{ f.name }}</h3>
              <span class="feature-card__tag">{{ f.tag }}</span>
            </div>
          </div>

          <div class="feature-card__block">
            <span class="feature-card__label">用途说明</span>
            <p class="feature-card__text">{{ f.purpose }}</p>
          </div>

          <div class="feature-card__block">
            <span class="feature-card__label">适用场景</span>
            <p class="feature-card__text">{{ f.scene }}</p>
          </div>

          <div class="feature-card__block feature-card__block--last">
            <span class="feature-card__label">简要亮点</span>
            <ul class="feature-card__list">
              <li v-for="h in f.highlights" :key="h">{{ h }}</li>
            </ul>
          </div>
        </article>
      </section>

      <section class="features-foot">
        <div>
          <strong>需要进一步了解？</strong>
          <p>可以直接进入帮助中心查看常见问题，或联系在线客服。</p>
        </div>
        <button type="button" class="btn btn--primary btn--sm" @click="router.push('/service')">查看帮助中心</button>
      </section>
    </main>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'
import NavBar from '../components/NavBar.vue'
import Icon from '../components/Icon.vue'

defineOptions({ name: 'FeaturesView' })

const router = useRouter()

const features = [
  {
    name: '门店浏览与搜索',
    icon: 'store',
    tag: '顾客端',
    color: 'linear-gradient(135deg, #FFB03A, #FF7A1A)',
    purpose: '按分类、评分、销量、距离浏览门店，查看详情、菜单、营业状态与配送信息。',
    scene: '用户首次进入、午晚餐选店、想找附近门店或特定品类时。',
    highlights: ['分类金刚区与关键词搜索', '综合/距离/评分/销量四种排序', '门店详情含菜品、评价与资质信息']
  },
  {
    name: '购物车与下单支付',
    icon: 'wallet',
    tag: '顾客端',
    color: 'linear-gradient(135deg, #F5381F, #FF7A1A)',
    purpose: '把菜品加入购物车，支持规格选择、数量调整、配送/自取切换与订单试算。',
    scene: '选好菜品准备结算、对比配送费与自取优惠时。',
    highlights: ['购物车按门店聚合', '结算前实时试算金额与优惠', '支付结果页可回查订单']
  },
  {
    name: '订单履约与配送',
    icon: 'truck',
    tag: '交易闭环',
    color: 'linear-gradient(135deg, #3A6BF0, #6C8CFF)',
    purpose: '跟踪订单状态，支持催单、取消、确认收货、到店自取核销与评价入口。',
    scene: '下单后查看进度、骑手配送中、到店取餐或完成后评价。',
    highlights: ['状态机驱动全链路', '配送与自取双履约方式', '订单分组计数与历史回看']
  },
  {
    name: '邀请有礼',
    icon: 'gift',
    tag: '增长',
    color: 'linear-gradient(135deg, #FF9500, #F5481F)',
    purpose: '生成邀请码或链接，记录邀请关系，按规则发放注册奖励、首单奖励与阶梯奖励。',
    scene: '老用户拉新、活动推广、查看邀请进度与奖励明细。',
    highlights: ['邀请码/链接一键复制', '注册、首单、阶梯三类奖励', '排行榜、同 IP 风控与违规回退']
  },
  {
    name: '外卖考试',
    icon: 'check',
    tag: '学习',
    color: 'linear-gradient(135deg, #12BFA0, #3A6BF0)',
    purpose: '通过单选答题检验对外卖流程、优惠规则和售后入口的理解，提交后自动评分并留档。',
    scene: '新人熟悉系统、功能上线后自查、运营或商家培训验收。',
    highlights: ['5 道固定题自动评分', '未答按 0 分并二次确认', '成绩记录与逐题明细回看']
  },
  {
    name: '客服与帮助',
    icon: 'service',
    tag: '服务',
    color: 'linear-gradient(135deg, #12BFA0, #0F9A78)',
    purpose: '提供帮助中心、在线客服会话与意见反馈，用户可查询答案或直接联系人工。',
    scene: '遇到退款、配送、账号问题，或想给产品提建议时。',
    highlights: ['FAQ 搜索与分类筛选', '在线咨询与人工回复', '反馈提交与处理状态跟踪']
  },
  {
    name: '账号与安全',
    icon: 'shield',
    tag: '账户',
    color: 'linear-gradient(135deg, #5C6169, #17181A)',
    purpose: '支持密码/短信登录、找回账号、第三方登录、退出登录与个性化设置。',
    scene: '首次登录、忘记密码、更换设备或管理账户偏好时。',
    highlights: ['手机号 + 验证码找回账号', 'OAuth 授权码第三方登录框架', '设置页集中管理外观、通知与账户安全']
  },
  {
    name: '收藏与评价',
    icon: 'heart',
    tag: '顾客端',
    color: 'linear-gradient(135deg, #F5381F, #FF7A1A)',
    purpose: '收藏常去门店与菜品，订单完成后发表评价，形成个人消费记录。',
    scene: '复购固定门店、分享用餐体验、回看历史评价时。',
    highlights: ['一键收藏/取消收藏', '收藏列表快速进店', '评价与星级沉淀']
  },
  {
    name: '商家与运营后台',
    icon: 'chart',
    tag: '管理端',
    color: 'linear-gradient(135deg, #6C8CFF, #3A6BF0)',
    purpose: '商家维护门店与菜品，运营查看数据、推进订单状态、处理客服会话与风控。',
    scene: '商家日常经营、平台运营监控、客服介入与违规处置。',
    highlights: ['商家端菜品与订单管理', '运营数据看板与状态推进', '邀请规则配置、奖励明细与回退']
  }
]
</script>

<style scoped>
.features-page {
  background: var(--bg-page);
}

.features-hero {
  background: var(--brand-head);
  color: #fff;
  padding: 26px 20px 30px;
}

.features-hero__inner {
  max-width: 1080px;
  margin: 0 auto;
}

.features-hero__eyebrow {
  display: inline-block;
  padding: 3px 8px;
  border: 1px solid rgba(255, 255, 255, .4);
  border-radius: var(--r-tag);
  font-size: 11px;
  letter-spacing: .04em;
}

.features-hero__title {
  margin: 10px 0 6px;
  font-size: 22px;
  font-weight: 700;
  line-height: 1.3;
}

.features-hero__desc {
  max-width: 620px;
  margin: 0;
  font-size: 13px;
  line-height: 1.7;
  color: rgba(255, 255, 255, .88);
}

.features-hero__actions {
  display: flex;
  gap: 10px;
  margin-top: 16px;
}

.features-hero__actions .btn--ghost {
  background: #fff;
  border-color: #fff;
  color: var(--brand-2);
}

.features-hero__actions .btn--weak {
  background: rgba(255, 255, 255, .16);
  border-color: rgba(255, 255, 255, .5);
  color: #fff;
}

.features-main {
  max-width: 1080px;
  margin: 0 auto;
  padding: 18px 16px 36px;
}

.features-intro h2 {
  margin: 0;
  font-size: var(--fs-title-lg);
  font-weight: var(--fw-title);
}

.features-intro p {
  margin: 6px 0 16px;
  font-size: var(--fs-body);
  line-height: 1.7;
  color: var(--t-2);
}

.features-grid {
  display: grid;
  grid-template-columns: 1fr;
  gap: 12px;
}

.feature-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px;
  background: var(--bg-card);
  border: 1px solid var(--line);
  border-radius: var(--r-card);
  box-shadow: var(--sh-light);
}

.feature-card__head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.feature-card__icon {
  flex: 0 0 38px;
  width: 38px;
  height: 38px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--r-btn);
}

.feature-card__heading {
  min-width: 0;
  flex: 1;
}

.feature-card h3 {
  margin: 0;
  font-size: var(--fs-title);
  font-weight: var(--fw-title);
  color: var(--t-1);
}

.feature-card__tag {
  display: inline-block;
  margin-top: 3px;
  padding: 1px 5px;
  border-radius: var(--r-tag);
  background: var(--bg-sunken);
  color: var(--t-2);
  font-size: 10px;
}

.feature-card__block {
  padding-top: 9px;
  border-top: 1px solid var(--line);
}

.feature-card__block--last {
  padding-bottom: 2px;
}

.feature-card__label {
  display: block;
  margin-bottom: 4px;
  font-size: 11px;
  font-weight: var(--fw-title);
  color: var(--brand-2);
}

.feature-card__text {
  margin: 0;
  font-size: var(--fs-body);
  line-height: 1.65;
  color: var(--t-2);
}

.feature-card__list {
  margin: 0;
  padding-left: 16px;
  font-size: var(--fs-body);
  line-height: 1.7;
  color: var(--t-2);
}

.feature-card__list li::marker {
  color: var(--brand-2);
}

.features-foot {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 12px;
  margin-top: 18px;
  padding: 16px;
  background: var(--bg-card);
  border: 1px solid var(--line);
  border-radius: var(--r-card);
}

.features-foot strong {
  font-size: var(--fs-title);
}

.features-foot p {
  margin: 5px 0 0;
  font-size: var(--fs-body);
  line-height: 1.6;
  color: var(--t-2);
}

@media (min-width: 720px) {
  .features-hero {
    padding: 34px 28px 38px;
  }

  .features-hero__title {
    font-size: 28px;
  }

  .features-main {
    padding: 24px 28px 48px;
  }

  .features-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 16px;
  }

  .feature-card {
    padding: 18px;
  }

  .features-foot {
    flex-direction: row;
    align-items: center;
    justify-content: space-between;
  }
}

@media (min-width: 1080px) {
  .features-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
</style>
