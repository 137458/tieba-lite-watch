# 贴吧轻腕（Tieba Watch）— Agent 约束入口

百度贴吧第三方 Wear OS 手表客户端，专为 OPPO Watch X2（466x466 纯圆 AMOLED，ColorOS Watch / Android 11 API 30）打造。

## 构建与验证

- 环境：JDK 17、Android SDK 34
- 单元测试：`./gradlew testDebugUnitTest`
- Release 包：`./gradlew assembleRelease`
- 完成标准 = 编译与单元测试通过，并按 `ENGINEERING.md`「Agent」节完成汇报。

## 项目约定（硬约束）

- 表冠交互：接入 OPPO 原厂 Linearmotor 302 瞬态齿轮波形；列表滚动使用 Rotary Accumulator 物理步进防抖（14dp 门限）+ `LifecycleResumeEffect` 焦点自愈。改动滚动/表冠相关代码时保持该管线一致。
- 手势优先级状态机：全屏看图放大平移时完全消费手势，仅 1.0x 原倍下左侧边缘右拖移交返回；改动看图手势时不得破坏该约定。
- 圆屏排版基于 466x466 优化，暖调亮色主题（奶油纸感底 + 陶土主色），界面组件由 Wear Material 原生组件承载。
- 协议为贴吧 Protobuf（OkHttp3 + Retrofit2 + Protobuf），本地存储 DataStore Preferences。

## 文档索引

| 何时读 | 文档 |
|---|---|
| 动代码前（State/Network/Error/Coroutine/Proto/Agent 硬约束） | `ENGINEERING.md` |
| 性能专题 | `docs/watch-performance.md` |
| 更新日志 | `CHANGELOG.md` |
