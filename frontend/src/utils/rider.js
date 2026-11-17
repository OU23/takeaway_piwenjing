/**
 * 骑手端登录态（与用户端 session.js 隔离）。
 * token 原型即 rider.id，放在请求头 X-Rider-Token。
 */
const KEY = 'xg_rider_token'

export function getRiderToken() {
  try {
    return localStorage.getItem(KEY) || ''
  } catch (e) {
    return ''
  }
}

export function setRiderToken(token) {
  try {
    if (token) localStorage.setItem(KEY, String(token))
    else localStorage.removeItem(KEY)
  } catch (e) {
    /* 隐私模式忽略 */
  }
}

export function clearRiderToken() {
  setRiderToken('')
}

/* ---------------------------- 骑手会话失效广播 ---------------------------- */

let expiredHandler = null

/**
 * 由 main.js 注册（同 utils/session.js 的做法，避免 http → router 循环引用）。
 * 骑手与用户用的是两套令牌，失效时必须各清各的，不能互相踢下线。
 */
export function onRiderSessionExpired(fn) {
  expiredHandler = fn
}

export function notifyRiderSessionExpired() {
  if (expiredHandler) expiredHandler()
}
