<img src="docs/brand/wordmark.svg" alt="DramaViewer" width="360">

[Русский](README.md) · [English](README.en.md) · **简体中文**

# Android 版 DramaViewer

按俄语片名搜索短剧、收藏作品并继续上次播放。**Короткий метр**（短片）提供可完整下载到手机的影片。应用界面为俄语，支持 Android 8.0 及以上版本。

## 安装和更新

1. 打开[最新稳定版发布页](https://github.com/Headcrab/DramaViewer/releases/latest)，无需登录 GitHub。
2. 在 **Assets** 下下载扩展名为 `.apk` 的文件。例如，[0.21.6 版](https://github.com/Headcrab/DramaViewer/releases/tag/v0.21.6)的安装包是 `DramaViewer-0.21.6.apk`。无需下载 **Source code** 源码压缩包。
3. 如需校验安装包，请从同一发布页下载 `SHA256SUMS`。在两个文件所在的文件夹中运行 `shasum -a 256 -c SHA256SUMS`（macOS）或 `sha256sum -c SHA256SUMS`（Linux）。若校验值不符，请勿安装。
4. 在手机上打开 APK。若 Android 提示需要安装权限，请仅授权当前用于打开此文件的应用。

请直接**覆盖安装**。如遇签名冲突，请保留旧版。卸载会删除本地收藏、观看历史和下载内容。

**从 0.21.4 升级时请注意**，此版本已取消将本地视频关联到集数的功能。之前关联的文件不再显示在应用内。「Короткий метр」中已下载的影片仍可观看。

## 观看方式

| 栏目 | 观看方式 |
| --- | --- |
| Что посмотреть（现在看）和 [Короткий метр（短片）](docs/open-films.md) | 共 4 部作品、6 个 Blender Foundation 视频，均可在应用内播放和下载。 |
| VibeShort、ReelShort、DramaWave、MoboReels、ShortMax | 点击集数可打开内置播放器。若视频可用，在目录中点击「Продолжить просмотр」即可从上次保存的位置继续播放。 |
| [Иви](https://www.ivi.tv/shorts) 和 [Сторис](https://stories.show/serials/collections/teper-besplatno) | 点击集数或「Смотреть в приложении」，通过 Android System WebView 在应用内使用官方播放器。没有单集链接时，请在播放器中选集。若 Сторис 初次引导后显示目录，请点 ↻。播放进度不会同步至 DramaViewer。 |

在 Иви 和 Сторис 的详情页中，点击 **「Такое же название」**（同名作品）可在 DramaViewer 内打开已加载或内置目录中的同名作品。剧情和集数编号可能不同。Иви 中的《Пробивая лёд》《Сделка с ребёнком миллиардера》和《Развод с миллиардером》另有 **「Открыть сайт」**（打开网站）按钮，点击后会转到外部浏览器或其他应用。EN 表示英文页面。

**目录中有集数不代表一定能播放。** 应用会缓存集数列表。视频能否播放以及配音语言取决于来源。Иви 和 Сторис 可能需要登录或订阅。DramaWave 和 MoboReels 的作品列表由第三方服务 Narto Drama 提供，可能与官方目录不同。只要仍有对应版本，旧收藏即可继续使用。

## 搜索、控制和进度

- **搜索**覆盖所有来源。清空搜索框即可返回所选栏目。应用会记住上次选中的栏目。
- **内置播放器**支持单击暂停或继续，全屏时单击显示控制栏。双击左半屏后退 10 秒，双击右半屏快进 10 秒。长按可用 2 倍速播放。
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

[app/build.gradle](app/build.gradle) · `versionName=0.21.6` · `versionCode=34` · [scripts/sign-update.sh](scripts/sign-update.sh) · [docs/releasing.md](docs/releasing.md)

- `./gradlew -PverifySources testDebugUnitTest` 检查在线目录并下载一部约 35 MB 的短片。目录检查只验证集数列表，不逐一验证视频能否播放。
- `./gradlew connectedDebugAndroidTest` 在设备上运行测试。请使用可联网的专用测试设备或模拟器。

[版本发布](https://github.com/Headcrab/DramaViewer/releases) · [0.21.6 技术说明](memory/docs/project.md) · [影片及许可](docs/open-films.md)
