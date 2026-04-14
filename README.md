# JustEnoughSkins

[English](README.en.md) | 简体中文

JustEnoughSkins 是一个 Velocity 插件，用于在玩家资料请求阶段检查皮肤 `textures` 属性：已有 Mojang 有效签名的材质会直接放行，未签名或签名无效的材质会通过 MineSkin API 重新生成签名，并缓存结果以减少重复请求。

## 配置文件

首次启动后，插件会在 Velocity 插件数据目录下生成：

```text
plugins/justenoughskins/config.toml
```

默认配置示例：

```toml
# 是否输出调试日志。
# false：适合日常使用；true：输出皮肤 URL、缓存键、签名耗时等信息，便于排查问题。
Debug = false

# MineSkin API 地址。
# 默认会请求 https://api.mineskin.org/v2/generate。
MineSkinApi = "https://api.mineskin.org"

# MineSkin API Key。
# 前往 https://account.mineskin.org/ 注册获取。
# 留空也会尝试请求，但更容易受限流影响；填写有效 Key 后通常更稳定。
# 使用 Cape 必须填写具有对应权限的 Key。
ApiKey = ""

# 等待签名完成的最长时间，单位为秒。
# 3.0：最多等待 3 秒，首次登录时更可能立即应用新皮肤。
# 1.0：等待更短，优先保证登录速度，但超时后本次请求不会等待签名结果。
# <= 0：同步执行完整签名流程，没有超时切后台；MineSkin 慢或不可用时会明显拖慢登录。
WaitingTime = 3.0

# 生成皮肤时附带的披风参数。
# 留空：不请求披风；非空：会把该值作为 cape 字段发送给 MineSkin。
# 需要 MineSkin API Key 支持对应披风能力，否则可能生成失败。
Cape = ""

# 允许用于重新签名的原始皮肤 URL 协议。
# 默认只允许 https。
AllowedSchemes = ["https"]

# 允许用于重新签名的原始皮肤 URL 域名。
# 只有协议和域名都在白名单内时，插件才会下载皮肤并提交给 MineSkin。
# 域名需要精确匹配，例如 ["textures.minecraft.net"]。
# 留空时不会重新签名任何未签名或签名无效的外部皮肤 URL。
AllowedDomains = []
```

## URL 白名单

已有 Mojang 有效签名的材质仍会直接放行。只有当材质未签名或签名无效、需要重新签名时，插件才会检查原始皮肤 URL 是否同时满足：

- URL 协议在 `AllowedSchemes` 中。
- URL 域名在 `AllowedDomains` 中。

不满足白名单的 URL 会被拒绝，不会下载，也不会提交给 MineSkin。

## 缓存

插件会按原始皮肤 URL 计算缓存键，并把 MineSkin 返回的签名材质保存到：

```text
plugins/justenoughskins/cache/
```

同一个皮肤 URL 再次出现时会优先使用缓存，减少 MineSkin 请求和登录延迟。

## 重载

执行 Velocity 的代理重载后，插件会重新读取 `config.toml`。已生成的缓存不会因为重载自动清除。
