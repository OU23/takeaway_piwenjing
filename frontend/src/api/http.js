import axios from 'axios'
import { reactive } from 'vue'
import { getApiBase } from './base'
import { getToken, notifySessionExpired } from '../utils/session'
import { getRiderToken, notifyRiderSessionExpired } from '../utils/rider'

/**
 * 全局提示（由 App.vue 渲染）
 * 必须是响应式对象：普通对象 push 不会触发模板更新，提示会静默丢失。
 */
export const toastState = reactive({ list: [] })

export function toast(msg, type = 'info', duration = 2000) {
  const id = Date.now() + Math.random()
  toastState.list.push({ id, msg, type })
  // 最多同时展示 3 条，避免连续失败时刷屏挡住页面
  if (toastState.list.length > 3) toastState.list.splice(0, toastState.list.length - 3)
  setTimeout(() => {
    const i = toastState.list.findIndex(t => t.id === id)
    if (i > -1) toastState.list.splice(i, 1)
  }, duration)
}

/** 业务错误码：未登录 / 令牌失效（四端统一，后端见 common/ErrorCode.UNAUTHORIZED） */
export const CODE_UNAUTHORIZED = 11001

/**
 * 兼容码：早期商家 / 后台 / 骑手端抛的是 401。
 * 后端已统一为 11001，这里仍认 401，避免前端先上线、后端未重启时被踢成「只弹 toast 不跳登录」。
 */
export const CODE_UNAUTHORIZED_LEGACY = 401

/** 是否属于「未登录 / 令牌失效」 */
export function isUnauthorizedCode(code) {
  return code === CODE_UNAUTHORIZED || code === CODE_UNAUTHORIZED_LEGACY
}

/** 骑手接口统一挂在 /rider 下（见 api/rider.js），据路径判定该清哪一套令牌 */
function isRiderRequest(config) {
  return typeof config?.url === 'string' && config.url.startsWith('/rider')
}

/** 带业务码的请求异常，调用方可据此把错误落到具体字段上 */
export class ApiError extends Error {
  constructor(message, code) {
    super(message)
    this.name = 'ApiError'
    this.code = code
  }
}

const http = axios.create({
  // 具体值在请求拦截器中按「Web / App」动态解析（见 api/base.js）
  baseURL: getApiBase(),
  timeout: 15000
})

// 每次请求都重新解析，保证用户在 App 内改完服务器地址后立即生效
http.interceptors.request.use((config) => {
  config.baseURL = getApiBase()
  // 骑手端：登录后签发的签名令牌（与用户端令牌受众隔离）
  const riderToken = getRiderToken()
  if (riderToken) config.headers['X-Rider-Token'] = riderToken
  else delete config.headers['X-Rider-Token']
  // 用户端：登录后签发的签名令牌；未登录时不带任何身份头（后端自行处理匿名浏览）
  const token = getToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  } else {
    delete config.headers.Authorization
  }
  return config
})

http.interceptors.response.use(
  (resp) => {
    const body = resp.data
    if (body && typeof body.code !== 'undefined' && body.code !== 0) {
      const code = body.code
      const message = body.message || '请求失败'

      // 令牌失效：按接口归属清对应的会话并跳登录页，不弹 toast（跳转本身就是反馈）
      // 骑手与用户是两套令牌：骑手过期不能把用户踢下线，反之亦然
      if (isUnauthorizedCode(code)) {
        if (isRiderRequest(resp.config)) notifyRiderSessionExpired()
        else notifySessionExpired()
        return Promise.reject(new ApiError(message, code))
      }
      // silent：调用方自己把错误渲染到表单上，避免 toast 与内联提示重复
      if (!resp.config?.silent) {
        toast(message, 'error')
      }
      return Promise.reject(new ApiError(message, code))
    }
    return body
  },
  (err) => {
    // 调用方主动取消（如路由切换）不提示
    if (axios.isCancel(err)) return Promise.reject(err)

    // 传输层 401（网关 / 反向代理直接拦截）与业务码同等对待，否则只弹 toast 不跳登录
    const respData = err?.response?.data
    if (err?.response?.status === 401 || isUnauthorizedCode(respData?.code)) {
      if (isRiderRequest(err.config)) notifyRiderSessionExpired()
      else notifySessionExpired()
      const m = respData?.message || '登录状态已失效，请重新登录'
      return Promise.reject(new ApiError(m, respData?.code ?? err?.response?.status))
    }

    const silent = err?.config?.silent
    let msg = err?.response?.data?.message || err.message || '网络异常'
    if (err.code === 'ERR_NETWORK') {
      msg = `无法连接后端（${getApiBase()}），请在「我的 → 服务器地址」检查地址与网络`
    }
    if (!silent) toast(msg, 'error')
    return Promise.reject(new ApiError(msg, err?.response?.data?.code))
  }
)

export default http
