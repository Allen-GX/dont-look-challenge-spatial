# 不要看挑战

原生 PICO Spatial Kotlin 工程。使用 JDK 21、Android 35、Gradle Wrapper 和 PICO Spatial BOM 6.3.4。6.2 模拟器用 `-PspatialVersion=6.2.8` 单独构建。主商店加 `-Pdistribution=store`。详情见 README。

- ShareSpace 大厅和 Mixed FullSpace 挑战共用带原生 CaptionBar 的 DefaultWindowContainer。使用 PicoTheme、SpatialUI 和兼容的 Compose Foundation。
- 仅从 EyeTrackingProvider 读取挑战输入，不记录眼动轨迹，提前退出不结算。内置关卡才可参与 PPS 排行榜。
- 内置图片与标注放在 app/src/main/assets 中。外部关卡在 workshop 目录，使用 tools/build_gallery.py 更新根目录 dontlook.json，注意图片权利与来源信息。无需改客户端即可制作自己的图库。
- 变更后执行单元测试和针对相应固件的设备测试。不要提交本机 SDK 路径、密钥、原始会话或 APK。
