# 不要看挑战 · 眼动追踪版

在 PICO 空间窗口里，用视线完成一场 80 秒的挑战。大厅在 ShareSpace 中打开，进入关卡后切换至 Mixed FullSpace，保留系统窗口栏。

[制作自己的图库](docs/gallery.md)　·　[离线标注工具](tools/mark.html)　·　[在线图库清单](dontlook.json)　·　[隐私政策](https://xrclub.allenxiang.top/dontlook/privacy)　·　[素材说明](MEDIA.md)

## 玩法

看满一张需要 4 秒，视线离开图片或眼动信号中断时暂停计时。规避胸臀区域，光圈触及标注时图片外缘亮红，每累计 1 秒罚时失去一颗心。10 秒罚时用完即失败，完成 20 张即过关。正面下身与背面臀部都纳入下身区域，画面里未出现的部位不做判定。提前退出不计成绩。

| 内置关卡 | 内容 | 开放方式 |
| --- | --- | --- |
| 01 城市漫游 | 20 张 AI 街拍人像 | 初始开放 |
| 02 周末来信 | 20 张 AI 生活写真 | 通过第一关后开放 |

每局随机排序。标准模式通关后可以在玩家设置里开启本关无限模式。排行榜只比较内置关卡的标准成绩，优先按通关数排名，通关数相同则按各关最佳罚时的平均值升序。访客存档留在本机，主动登录 PICO 后可使用 PPS 排行榜。

## 导入在线关卡

1. 在大厅打开 **在线关卡**，填入公开的 GitHub 项目简写，例如下方的本项目地址，也可以粘贴 HTTPS 清单地址。
2. 选择 **读取关卡**，查看清单后单关下载或全部下载。可以返回大厅，进度会显示在在线关卡按钮上。
3. 下载完成后在 **本地关卡** 点 **选用**。再次游玩无需联网。点 **内置关卡** 可返回主线。

```text
Allen-GX/dont-look-challenge-spatial
```

本仓库的外部图库收录 6 关、180 张已选真人写真，包含泳装题材。它们在仓库的 [workshop](workshop) 目录，由用户主动下载，未打入 APK。第三方关卡只显示当次结算，不参与排行榜。首次使用前请确认内容适合自己，使用你信任的来源。

如果想制作自己的图库，请阅读 [关卡开发指南](docs/gallery.md)。下载 [离线标注工具](tools/mark.html)，在浏览器中逐图画框即可导出清单。一个公开仓库或静态 HTTPS 目录就能发布，无需搭建应用服务器。图片和标注保存在发布者指定的站点。本应用没有集中投稿、自动发现或转存第三方图库的服务。

## 本地构建

需要 JDK 21、Android SDK 35、PICO Spatial SDK 所需的 Maven 源及可用的 Gradle Wrapper 环境。项目默认 Spatial BOM 为 6.3.4。应用只在开启眼动权限且支持眼动追踪的设备上计时，模拟器可验证界面、图片解码和规则测试。

```powershell
.\gradlew.bat -Pdistribution=store :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
.\gradlew.bat -Pdistribution=store -PspatialVersion=6.2.8 :app:assembleDebug :app:assembleDebugAndroidTest
```

主商店包名为 `com.allenxr.dontlook.store`。省略渠道参数会生成 `.vibelab` 包。两个构建共享输出目录，需要分别归档。自行分发前请替换应用标识、包名和排行榜配置，使用自己的 PICO 项目及签名。仓库不提供开发者签名或服务密钥。

- [核心规则](app/src/main/java/top/allenxiang/xr/dontlook/domain/model/Game.kt) 管理抽图、眼动判定、计时与结束条件。
- [清单解析](app/src/main/java/top/allenxiang/xr/dontlook/data/Catalog.kt) 和 [离线缓存](app/src/main/java/top/allenxiang/xr/dontlook/data/Workshop.kt) 管理外部图库。
- [隐私政策源文件](PRIVACY.md) 与 [静态页面](docs/privacy.html) 说明权限和网络请求。
- [MIT 许可证](LICENSE) 覆盖本项目原创源代码。照片、音频、图标、商标及第三方组件不随代码授权，详见 [素材说明](MEDIA.md)。
