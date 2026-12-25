# APK 归档目录

本目录集中存放「数创星光外卖」Android Debug APK，按端分目录、按构建日期归档，文件名带内容哈希前 8 位，便于追溯与校验。

## 命名规则

```
apk/<edition>/xingguang-delivery-<edition>-debug-<YYYYMMDD>[-<variant>]-<sha256前8位>.apk
```

| 字段 | 取值 | 说明 |
|---|---|---|
| `edition` | `user` / `rider` | 用户端（`com.xingguang.delivery`）/ 独立配送端（`com.xingguang.delivery.rider`） |
| `buildType` | `debug` | 当前仅归档 Debug 包 |
| `YYYYMMDD` | 构建日期 | 例如 `20261224` |
| `variant` | 可选 | 同一天有多次修复/诊断构建时保留原阶段标记（`diagnose` / `fixbase` / `mixedcontent` / `nearby-fix`） |
| `sha256前8位` | 文件内容哈希 | 与 `SHA256SUMS.txt` 中的完整 SHA-256 对应，便于防重与核对 |

## 校验方式

```bash
cd apk
sha256sum -c SHA256SUMS.txt

# 可选：包信息与签名校验
aapt dump badging user/xingguang-delivery-user-debug-20261224-6b75cff9.apk
apksigner verify --verbose user/xingguang-delivery-user-debug-20261224-6b75cff9.apk
```

## 归档清单（2026-12-16 ～ 2026-12-24）

| 构建日期 | 端 | 归档文件 | 包名 | 大小（字节） | SHA-256（前 12 位） | 原文件名 / 说明 |
|---|---|---|---|---|---|---|
| 2026-12-16 | user | `user/xingguang-delivery-user-debug-20261216-7222e2d3.apk` | `com.xingguang.delivery` | 4,551,747 | `7222e2d37977` | 原 `xingguang-delivery-debug-20261216.apk`；页面源 `https://localhost`，`allowMixedContent=false` |
| 2026-12-16 | user | `user/xingguang-delivery-user-debug-20261216-nearby-fix-87c3070f.apk` | `com.xingguang.delivery` | 4,551,747 | `87c3070f1151` | 原 `...-20261216-nearby-fix.apk`；附近页加载失败态修复后构建 |
| 2026-12-16 | user | `user/xingguang-delivery-user-debug-20261216-fixbase-3c97c490.apk` | `com.xingguang.delivery` | 4,551,747 | `3c97c49011fa` | 原 `...-20261216-fixbase.apk`；`isNative()` 增加 Origin 兜底后构建 |
| 2026-12-16 | user | `user/xingguang-delivery-user-debug-20261216-mixedcontent-4b92fd4f.apk` | `com.xingguang.delivery` | 4,551,747 | `4b92fd4f79e3` | 原 `...-20261216-mixedcontent.apk`；开启 `allowMixedContent=true` 的尝试方案（Android 14 下仍被拦截） |
| 2026-12-16 | user | `user/xingguang-delivery-user-debug-20261216-diagnose-9c3c1efe.apk` | `com.xingguang.delivery` | 4,551,747 | `9c3c1efea4b5` | 原 `...-20261216-diagnose.apk`；混合内容问题诊断用包 |
| 2026-12-22 | user | `user/xingguang-delivery-user-debug-20261222-5ef870c1.apk` | `com.xingguang.delivery` | 4,295,063 | `5ef870c1e6d6` | 原 `xingguang-delivery-debug-20261222.apk`；含考试/功能介绍等页面 chunk |
| 2026-12-22 | rider | `rider/xingguang-delivery-rider-debug-20261222-214dfc0e.apk` | `com.xingguang.delivery.rider` | 4,295,494 | `214dfc0e5751` | 原 `xingguang-delivery-rider-debug-20261222.apk`；独立配送端首个包 |
| 2026-12-23 | user | `user/xingguang-delivery-user-debug-20261223-4a5a9166.apk` | `com.xingguang.delivery` | 4,319,586 | `4a5a9166d374` | 原 `xingguang-delivery-debug-20261223.apk`；页面源改为 `http://localhost`，根治 Android 14 混合内容拦截 |
| 2026-12-23 | rider | `rider/xingguang-delivery-rider-debug-20261223-ee7db86d.apk` | `com.xingguang.delivery.rider` | 4,320,067 | `ee7db86d5c24` | 原 `xingguang-delivery-rider-debug-20261223.apk`；配送端同步 `androidScheme=http` |
| 2026-12-24 | user | `user/xingguang-delivery-user-debug-20261224-6b75cff9.apk` | `com.xingguang.delivery` | 4,395,394 | `6b75cff91aac` | 原 `xingguang-delivery-debug-20261224.apk`；补齐 `/search` 路由，34/34 安卓旅程回归验证通过 |

## 去重与有效性检查（2026-12-25）

- 共 10 个 APK，SHA-256 两两不同，**无重复包**；
- 全部通过 `unzip -t` 完整性检查、`aapt dump badging` 包信息解析、`apksigner verify` 签名校验，**无无效包**；
- 全部为 Debug 构建，`versionCode=1`、`versionName=1.0`；用户端 8 个、独立配送端 2 个；
- 完整哈希见 `SHA256SUMS.txt`。后续新增 APK 请按同一规则命名并同步更新本清单与 `SHA256SUMS.txt`。
