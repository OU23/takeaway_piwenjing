import http from './http'
import { getApiBase } from './base'

/* -------------------------------- 账号认证 --------------------------------
 * 四个接口都带 silent：登录/注册失败要在表单上就地提示，
 * 会话恢复失败属于预期分支（未登录），都不该弹全局 toast。
 */
export const registerAccount = (data) => http.post('/auth/register', data, { silent: true })
export const loginAccount = (data) => http.post('/auth/login', data, { silent: true })
export const getSession = () => http.get('/auth/me', { silent: true })
export const logoutAccount = () => http.post('/auth/logout', null, { silent: true })

/* ------------------------------ 第三方登录 ------------------------------ */
// 可用渠道：未配置的 ready=false，前端显示「待配置」
export const getOAuthProviders = () => http.get('/auth/oauth/providers', { silent: true })
// 回调页用一次性 ticket 换本系统令牌
export const exchangeOAuthTicket = (ticket) =>
  http.post('/auth/oauth/exchange', { ticket }, { silent: true })
// 发起授权是浏览器整页跳转（不是 XHR）；带上前端来源，供后端回调后跳回正确地址
export const oauthAuthorizeUrl = (provider) => {
  const base = `${getApiBase()}/auth/oauth/${encodeURIComponent(provider)}/authorize`
  const frontend = typeof window === 'undefined' ? '' : window.location.origin
  return frontend ? `${base}?frontend=${encodeURIComponent(frontend)}` : base
}

/* ------------------------------ 找回账号 ------------------------------ */
// 手机号 + 验证码 → 脱敏账号 + 一次性凭证；验证码校验通过即作废
export const lookupAccount = (data) => http.post('/auth/recover/lookup', data, { silent: true })
// 用凭证重置密码：凭证一次性、5 分钟有效
export const resetPasswordByTicket = (data) =>
  http.post('/auth/recover/reset', data, { silent: true })

/* 手机验证码登录：发码与校验同样走 silent，错误就地提示 */
export const sendSmsCode = (phone) => http.post('/auth/sms/code', { phone }, { silent: true })
export const loginBySms = (data) => http.post('/auth/sms/login', data, { silent: true })

/* ------------------------------ 首页 / 门店 ------------------------------ */
export const getHome = () => http.get('/home')
export const getCategories = () => http.get('/categories')
export const listShops = (params) => http.get('/shops', { params })
export const getShopDetail = (shopId) => http.get(`/shops/${shopId}`)
// 透明厨房·品质看得见（仅认证门店有数据，非认证门店返回 certified=false）
export const getShopQuality = (shopId) => http.get(`/shops/${shopId}/quality`, { silent: true })
export const queryTraceCode = (shopId, code) => http.get(`/shops/${shopId}/quality/trace`, { params: { code } })
export const getQualityReviews = (shopId) => http.get(`/shops/${shopId}/quality/reviews`)
export const submitQualityReview = (shopId, data) => http.post(`/shops/${shopId}/quality/reviews`, data)
export const getDish = (dishId) => http.get(`/dishes/${dishId}`)
export const getDict = () => http.get('/meta/dict')

/* -------------------------------- 购物车 -------------------------------- */
export const getCart = (shopId) => http.get('/cart', { params: { shopId } })
export const getCartCount = () => http.get('/cart/count')
export const addToCart = (data) => http.post('/cart/items', data)
export const updateCartItem = (itemId, quantity) => http.put(`/cart/items/${itemId}`, { quantity })
export const removeCartItem = (itemId) => http.delete(`/cart/items/${itemId}`)
export const clearCart = (shopId) => http.delete('/cart', { params: { shopId } })

/* --------------------------------- 订单 --------------------------------- */
export const previewOrder = (data) => http.post('/orders/preview', data)
export const submitOrder = (data, idemKey) =>
  http.post('/orders', data, idemKey ? { headers: { 'Idempotency-Key': idemKey } } : undefined)
export const listOrders = (params) => http.get('/orders', { params })
export const getOrderGroupCount = () => http.get('/orders/group-count')
export const getOrderDetail = (orderNo) => http.get(`/orders/${orderNo}`)
export const cancelOrder = (orderNo, reason) =>
  http.post(`/orders/${orderNo}/cancel`, null, { params: { reason } })
export const urgeOrder = (orderNo) => http.post(`/orders/${orderNo}/urge`)
export const confirmOrder = (orderNo) => http.post(`/orders/${orderNo}/confirm`)
export const pickupOrder = (orderNo) => http.post(`/orders/${orderNo}/pickup`)

/* --------------------------------- 支付 --------------------------------- */
// 注意：/pay/notify 回调接口仅渠道服务器可调（需验签），前端禁止调用（S1 修复）
export const getPayChannels = () => http.get('/pay/channels')
export const prepay = (data) => http.post('/pay/prepay', data)
export const getPaymentByOrder = (orderNo) => http.get(`/pay/order/${orderNo}`)
// 支付宝沙箱轮询兜底：后端向支付宝发起 alipay.trade.query，返回 WAIT / SUCCESS
export const queryAlipay = (payNo) => http.get(`/pay/alipay/query/${payNo}`, { silent: true })

/* -------------------------------- 用户中心 -------------------------------- */
export const getUserProfile = () => http.get('/user/profile')
export const listAddresses = () => http.get('/user/addresses')
export const addAddress = (data) => http.post('/user/addresses', data)
export const updateAddress = (id, data) => http.put(`/user/addresses/${id}`, data)
export const deleteAddress = (id) => http.delete(`/user/addresses/${id}`)
export const setDefaultAddress = (id) => http.put(`/user/addresses/${id}/default`)

/* 头像上传 / 绑定（C 端用户）：silent 交给页面自己提示，便于做"失败点击头像重试" */
export const uploadAvatar = (file) => {
  const fd = new FormData()
  fd.append('file', file)
  return http.post('/user/upload', fd, {
    params: { biz: 'avatar' },
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 60000,
    silent: true
  })
}
export const bindAvatar = (objectKey) =>
  http.post('/user/avatar', null, { params: { objectKey }, silent: true })

/* ------------------------------ 偏好设置 ------------------------------
 * 全部 silent：设置同步失败不打断页面流程，store 会静默降级为本地模式，
 * 设置页在需要时（如重置失败）再自行提示。
 */
export const getUserSettings = () => http.get('/user/settings', { silent: true })
// 补丁为「分组.键」扁平键值，如 { 'appearance.theme': 'dark' }
export const updateUserSettings = (patch) => http.put('/user/settings', patch, { silent: true })
export const resetUserSettings = () => http.delete('/user/settings', { silent: true })

/* -------------------------------- 评价 -------------------------------- */
export const createReview = (data) => http.post('/reviews', data)
export const listMyReviews = () => http.get('/reviews/mine')
export const getOrderReview = (orderNo) => http.get(`/reviews/order/${orderNo}`, { silent: true })
export const listShopReviews = (shopId) => http.get(`/reviews/shop/${shopId}`)
export const uploadReviewImage = (file) => {
  const fd = new FormData()
  fd.append('file', file)
  return http.post('/user/upload', fd, {
    params: { biz: 'review' },
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 60000,
    silent: true
  })
}

/* -------------------------------- 收藏 -------------------------------- */
export const listFavorites = () => http.get('/favorites')
// 切换收藏：已收藏则取消、未收藏则新增；返回切换后的 favorited 状态
export const toggleFavorite = (targetType, targetId) =>
  http.post('/favorites/toggle', { targetType, targetId })
// 单个目标状态查询，静默：未登录/接口失败不应打断页面渲染
export const getFavoriteStatus = (targetType, targetId) =>
  http.get('/favorites/status', { params: { targetType, targetId }, silent: true })

/* ------------------------------ 客服与帮助 ------------------------------ */
// FAQ 是公开内容：未登录也能看，只有会话与反馈需要登录
export const getHelpFaqs = (params) => http.get('/help/faqs', { params })
// 反馈提交失败要落在表单上，silent 避免与表单错误重复提示
export const submitFeedback = (data) => http.post('/feedback', data, { silent: true })
// 我的反馈是页面次要信息：失败时不打断帮助内容，静默处理
export const listMyFeedback = () => http.get('/feedback/mine', { silent: true })
// 客服会话：没有时服务端自动创建并写入欢迎语，返回最近 50 条消息
export const getCsConversation = () => http.get('/cs/conversation')
// 发消息返回「用户消息 + 智能客服应答」，前端直接追加，不必等轮询
export const sendCsMessage = (content) => http.post('/cs/messages', { content }, { silent: true })
// 5 秒一次的增量轮询：必须静默，否则网络抖动会反复弹 toast
export const pollCsMessages = (afterId) =>
  http.get('/cs/messages', { params: { afterId }, silent: true })

/* ------------------------------ 邀请有礼 ------------------------------ */
// 首次调用会自动生成邀请码
export const getInviteSummary = () => http.get('/invite/summary')
export const getInviteRelations = (params) => http.get('/invite/relations', { params })
export const getInviteRewards = (params) => http.get('/invite/rewards', { params })

/* 外卖考试 */
export const getExamQuestions = () => http.get('/exam/questions')
export const submitExam = (answers) => http.post('/exam/submit', { answers })
export const getExamResult = () => http.get('/exam/result', { silent: true })
export const getExamRecords = () => http.get('/exam/records', { silent: true })
// 阶梯奖励进度与邀请排行榜
export const getInviteMilestones = () => http.get('/invite/milestones', { silent: true })
export const getInviteRanking = (limit = 10) =>
  http.get('/invite/ranking', { params: { limit }, silent: true })
// 补绑失败要在页面上就地说明原因，silent 避免与内联提示重复
export const bindInviteCode = (code) => http.post('/invite/bind', { code }, { silent: true })
// 注册页实时校验邀请码（公开接口，不返回邀请人敏感信息）
export const validateInviteCode = (code) =>
  http.get('/invite/validate', { params: { code }, silent: true })

/* ------------------------------ 运营后台 ------------------------------ */
// M14 修复：用户端 H5 移除后台管理能力（/admin 路由与接口），运营后台统一走 admin-web
