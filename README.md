# Tieba Watch (贴吧轻腕)

专为 OPPO Watch X2（ColorOS Watch / Android 11 API 30）打造的轻量级纯圆屏贴吧穿戴客户端。

## 核心特性

- 纯圆屏专属排版：基于 466x466 AMOLED 屏幕优化，暖调亮色主题（奶油纸感底 + 陶土主色），界面元素由 Wear Material 原生组件承载。
- 表冠物理旋转与原厂振感：
  - 接入 OPPO 原厂 Linearmotor 302 瞬态齿轮波形，按位移累积 24 px 触发一次齿轮微振（对齐 OPPO `crown_vibrator_instance`），最小间隔 20 ms。
  - 支持列表 1:1 跟手滚动与松冠惯性滑动（停转 25 ms 后按估计速度起振，500-2000 px/s）；全屏看图表冠顺逆时针指数缩放（每档 0.28 系数，约 5-6 档遍历 1.0x - 4.0x）。
- 手势冲突隔离与全屏看图：
  - 完备的手势优先级状态机：放大平移时完全消费手势，仅 1.0x 原倍左侧边缘右拖移交返回。
- 流式多页阅读体验：
  - 长贴大文本自动按段落切片分块（Card Chunking）懒加载，消除单组件超大排版掉帧。
  - 弱网静态骨架屏占位（Wear Material 原生组件风格），杜绝纯黑假死等待。
  - 贴吧主页、帖子详情及楼中楼全面支持多页增量追加加载与去重。
  - 长贴支持一键平滑返回顶部与正文字号切换（14sp / 16sp / 18sp）。
- 穿戴级轻量化架构：
  - 剥离 ExoPlayer 视频与 WebView 等重模块，依赖仅保留 OkHttp、Retrofit、Coil、DataStore Preferences 与 Wear Compose，Release 包体保持轻量。
  - 全局 Coil 注入专属防盗链 Referer，单图采样与解码硬限制为 466px 防止 OOM。
- 局域网无缝配网：
  - 手表端内置极简纯 Kotlin 二维码生成器，居中直绘配网二维码，手机一扫即开。
  - 支持完整整段 Cookie 正则提取 `BDUSS=([^;]+)` 与 STOKEN 智能容错存储。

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
