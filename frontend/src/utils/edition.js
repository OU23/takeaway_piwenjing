/**
 * 构建期应用版本：
 * - 默认（vite build）→ 用户端
 * - `vite build --mode rider`（读取 .env.rider）→ 独立配送端 App
 */
export const IS_RIDER_EDITION = import.meta.env.VITE_APP_EDITION === 'rider'

/** 页面/窗口标题：独立配送端带明确后缀 */
export const APP_TITLE = IS_RIDER_EDITION ? '数创星光外卖 · 配送端' : '数创星光外卖'
