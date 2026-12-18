# 不要看挑战 · 眼动追踪版

## 先玩一套 · 经典写真集

**一个地址，六关一起下载。** 在大厅点 **在线关卡管理**，复制下方地址到输入框。

```text
github.com/Allen-GX/dont-look-challenge-spatial
```

1. 点 **读取系列**，确认显示「经典写真集 · 6 关 · 180 张」，再点 **下载整个系列**。下载量约 70 MiB，可以返回大厅等进度完成。
2. 下载后点 **使用系列**，或者在大厅的 **关卡系列** 下拉菜单选 **经典写真集**。
3. 大厅会列出 **01 至 06** 全部六关。点关卡编号预览封面，点 **开始挑战** 即可游玩。要切回内置两关，选择 **日常人像**。

这套[真人写真](workshop)含泳装题材，需主动下载，未打入 APK。前五关为竖屏，第六关为宽幅。每关有 30 张图，每次挑战抽取 20 张。第三方系列仅显示本次结算，不参与排行榜。

## 系列地址怎么填

V1.2.0 起，GitHub 和独立网站都可以直接填「域名/路径」，无需输入 `https://` 或文件名。

| 来源 | 输入格式 | 示例 |
| --- | --- | --- |
| GitHub | `github.com/用户名/仓库名` | `github.com/Allen-GX/dont-look-challenge-spatial` |
| 独立网站 | `域名/图库目录/系列名` | `example.com/gallery/series1` |

GitHub 也接受 `github/Allen-GX/dont-look-challenge-spatial` 和旧版 `Allen-GX/dont-look-challenge-spatial`。独立网站的示例仅演示格式，请填写发布者提供的域名和路径。也可以直接粘贴 HTTPS 清单链接。

**一个清单就是一个系列。** 各系列可以离线游玩，应用会记住上次选中的系列和关卡。更新或移除整个系列请打开 **在线关卡管理**。旧版已下载的单关会按来源归到一起，点 **同步系列** 可补全缺少的关卡。

[创意工坊开发指南](docs/gallery.md)　·　[离线标注工具](tools/mark.html)　·　[本系列清单](dontlook.json)　·　[隐私政策](https://xrclub.allenxiang.top/dontlook/privacy)　·　[素材说明](MEDIA.md)

## 玩法

在 PICO 空间窗口里，用视线完成一场 80 秒的挑战。大厅在 ShareSpace 中打开，进入关卡后切换至 Mixed FullSpace，保留系统窗口栏。

看满一张需要 4 秒，视线离开图片或眼动信号中断时暂停计时。规避胸臀区域，光圈触及标注时图片外缘亮红，每累计 1 秒罚时失去一颗心。10 秒罚时用完即失败，完成 20 张即过关。正面下身与背面臀部都纳入下身区域，画面里未出现的部位不做判定。提前退出不计成绩。

| 内置关卡 | 内容 | 开放方式 |
| --- | --- | --- |
| 01 城市漫游 | 20 张 AI 街拍人像 | 初始开放 |
| 02 周末来信 | 20 张 AI 生活写真 | 通过第一关后开放 |

每局随机排序。标准模式通关后可以在玩家设置里开启本关无限模式。排行榜只比较内置关卡的标准成绩，优先按通关数排名，通关数相同则按各关最佳罚时的平均值升序。访客存档留在本机，主动登录 PICO 后可使用 PPS 排行榜。

## 制作自己的系列

在 [离线标注工具](tools/mark.html) 中逐张画框，为每关导出一份清单。点 **合并成系列**，排好关卡顺序，再导出一份 `dontlook.json`。按 [创意工坊开发指南](docs/gallery.md) 把清单和图片放到自己的公开仓库或 HTTPS 目录，将系列地址分享给玩家即可。整个过程可以在浏览器中完成。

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
