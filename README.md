# Tieba Watch (贴吧轻腕)

专为 OPPO Watch X2（ColorOS Watch / Android 11 API 30）打造的轻量级纯圆屏贴吧穿戴客户端。

## 核心特性

- 纯圆屏专属排版：基于 466x466 AMOLED 屏幕优化，全链路纯黑背景（#000000），消除黑边并最大化降低能耗。
- 表冠物理旋转与原厂振感：
  - 接入 OPPO 原厂 Linearmotor 302 瞬态齿轮波形与微振阻尼。
  - 支持列表平滑滚动与全屏看图表冠顺逆时针线性缩放（1.0x - 4.0x）。
- 流式多页阅读体验：
  - 贴吧主页、帖子详情及楼中楼全面支持多页增量追加加载与去重。
  - 长贴支持一键平滑返回顶部。
  - 支持自定义正文字号切换（14sp / 16sp / 18sp）。
- 穿戴级轻量化架构：
  - 剥离 ExoPlayer 视频与 WebView 臃肿模块，Release APK 仅约 2.6MB。
  - 严格限制 Coil 内存缓存配额为 24MB、磁盘缓存为 64MB，启用硬件位图与图床 HTTPS 自动升级。
- 局域网无缝配网：
  - 手表内置轻量 HTTP Server，支持多端口冲突自动回退（8888 / 8080 / 8989 等）。
  - 支持智能正则表达式自动提取 Cookie 中的 BDUSS 与 STOKEN。

## 技术规格

- 目标设备：OPPO Watch X2（圆形 AMOLED 466x466）
- 系统底座：AOSP Android 11（API Level 30）
- 界面方案：Jetpack Compose for Wear OS (androidx.wear.compose)
- 网络与协议：OkHttp3 + Retrofit2 + Protobuf
- 本地存储：Jetpack DataStore Preferences

## 构建与运行

要求 JDK 17 及 Android SDK 34。

```bash
# 执行单元测试
./gradlew testDebugUnitTest

# 打包 Release APK
./gradlew assembleRelease
```
