<img src="docs/brand/wordmark.svg" alt="DramaViewer" width="360">

[Русский](README.md) · [English](README.en.md) · **简体中文**

# Android 版 DramaViewer

按俄语片名搜索短剧、收藏作品并继续上次播放。**Короткий метр（短片）**提供可完整下载到手机的影片。应用界面为俄语，支持 Android 8.0 及以上版本。

## 安装和更新

1. 登录有权访问[私有仓库](https://github.com/Headcrab/DramaViewer)的 GitHub 账号，打开 [0.21.5 发布页面](https://github.com/Headcrab/DramaViewer/releases/tag/v0.21.5)。
2. 在 **Assets** 下下载 `DramaViewer-0.21.5.apk`。可使用同一页面的 `SHA256SUMS` 校验安装包。
3. 在手机上打开 APK。若 Android 提示需要安装权限，请仅授权当前用于打开此文件的应用。

请直接**覆盖安装**。如遇签名冲突，请保留旧版。卸载会删除本地收藏、观看历史和下载内容。

**从 0.21.4 升级时请注意**，此版本已取消将本地视频关联到集数的功能。之前关联的文件不再显示在应用内。「Короткий метр」中已下载的影片仍可观看。

## 观看方式

| 栏目 | 观看方式 |
| --- | --- |
| Что посмотреть（现在看）和 [Короткий метр（短片）](docs/open-films.md) | 共 4 部作品、6 个 Blender Foundation 视频，均可在应用内播放和下载。 |
| VibeShort、ReelShort、DramaWave、ShortMax | 打开作品详情，点击网格中的集数，内置播放器会尝试在线播放该集。 |
| MoboReels | 可加载集数列表，但从官方目录获取的新条目目前无法播放。 |
| [Иви](https://www.ivi.tv/shorts) 和 [Сторис](https://stories.show/app/serials/collections/teper-besplatno) | 点击集数并确认后打开官方网站。若有单集链接，Иви 会直接打开该集。其他情况下请在作品页面选集。跳转不会更改观看历史。 |

应用会缓存集数列表。列出的剧集可能无法播放，俄语片名也不代表一定有俄语配音。`$` 表示已知在原平台需要付费的剧集。价格信息并不完整，DramaWave 和 MoboReels 不显示价格标记。

## 搜索、控制和进度

- **搜索**覆盖所有来源。清空搜索框即可返回所选栏目。应用会记住上次选中的栏目。
- **播放控制**支持单击暂停或继续，全屏时单击显示控制栏。双击左半屏后退 10 秒，双击右半屏快进 10 秒。长按可用 2 倍速播放。
- **切换剧集**按集数顺序进行。上滑切换到下一集，下滑返回上一集。自动连播可单独开启。已下载的剧集结束后，仅当下一集也已下载时才会自动播放。
- **观看进度**可手动标记。在支持内置播放的选集网格中长按集数可切换已看状态。清空历史会重置播放位置和已看标记，保留收藏和下载。

## 离线观看与数据

1. 进入 **Каталог → Короткий метр → Каминандес**，点击 **Скачать сериал полностью（下载整部剧）**。只有全部剧集均可下载的多集作品才会显示此按钮。单集或独立影片可使用旁边的下载图标。
2. 确认集数、总大小（三集共 300.0 MB）、已保存及排队数量、剩余下载量和网络设置。点击 **Скачать（下载）** 后才会加入队列。应用会为已有任务预留空间，并跳过已下载或排队中的剧集。
3. 新任务默认等待不计流量的网络，通常是 Wi-Fi。**Загрузки（下载）** 中的 **Только безлимитные сети** 开关只影响新任务。每集单独显示进度，可取消、重试或丢弃部分文件。断点续传要求服务器正确返回 HTTP Range。
4. 待显示 **Сериал скачан полностью（整部剧已下载）** 或单集显示 **Скачано（已下载）** 后，可在飞行模式中打开 **Загрузки → Смотреть офлайн（离线观看）**。文件仅在大小和 SHA-256 校验通过后可用。点击垃圾桶图标即可删除应用私有目录中的下载副本。

仅可下载[六个 CC BY 文件](docs/open-films.md)。每个视频的两个 Internet Archive 地址指向同一个文件。目录缓存上限为 5 MiB，保留七天，超过 30 分钟可刷新。流媒体缓存上限为 512 MiB，闲置七天后清理。离线观看请使用下载功能。仅在不计流量的网络下预加载下一集。

应用通过互联网和网络状态权限访问目录及视频，通过 `RECEIVE_BOOT_COMPLETED` 在重启后恢复任务。内容提供商及第三方服务可能会收到搜索词、作品 ID 和集数。收藏、观看历史和播放进度保存在本机。清除缓存不会删除已完成的下载。

## 构建和验证

使用 JDK 17 或 21、Android SDK Platform 35 和 Build Tools 35.0.0。请设置 `ANDROID_HOME`，或在 Android Studio 中选择 SDK。Gradle 8.11.1 Wrapper 会验证分发包的 SHA-256。Windows 用户请使用 `gradlew.bat`。

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./gradlew assembleRelease assembleDebugAndroidTest
```

调试包位于 `app/build/outputs/apk/debug/app-debug.apk`，未签名的正式包位于 `app/build/outputs/apk/release/app-release-unsigned.apk`。

构建 [0.21.5 安装包](https://github.com/Headcrab/DramaViewer/releases/tag/v0.21.5) 时，通过外部 Gradle 初始化脚本设置了 `versionName=0.21.5` 和 `versionCode=33`。[app/build.gradle](app/build.gradle) 中的默认值仍是 `0.21.4` 和 `32`。[签名脚本](scripts/sign-update.sh) 和[发布指南](docs/releasing.md) 适用于 0.21.4。

- `./gradlew -PverifySources testDebugUnitTest` 检查在线目录并下载一部约 35 MB 的短片。目录检查只验证集数列表，不逐一验证视频能否播放。
- `./gradlew connectedDebugAndroidTest` 在设备上运行测试。请使用可联网的专用测试设备或模拟器。

[版本发布](https://github.com/Headcrab/DramaViewer/releases) · [0.21.4 技术说明](memory/docs/project.md) · [影片及许可](docs/open-films.md)
