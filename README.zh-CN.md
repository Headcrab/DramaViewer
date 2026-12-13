<img src="docs/brand/wordmark.svg" alt="DramaViewer" width="360">

[Русский](README.md) · [English](README.en.md) · **简体中文**

# Android 版 DramaViewer

按俄语片名搜索短剧、收藏作品并继续上次播放。**Короткий метр（短片）**提供可完整下载到手机的影片。应用界面为俄语，支持 Android 8.0 及以上版本。

## 安装和更新

1. 登录有权访问[私有仓库](https://github.com/Headcrab/DramaViewer)的 GitHub 账号，打开[发布页面](https://github.com/Headcrab/DramaViewer/releases)。
2. 选择 **Assets** 下含已签名 `DramaViewer-*.apk` 的稳定版。源代码压缩包不是安装包。如果新版本尚未提供 APK，请使用[最新稳定版](https://github.com/Headcrab/DramaViewer/releases/latest)。
3. 在手机上打开 APK。若系统提示，请仅允许当前用于打开文件的应用安装此包。

更新时请直接覆盖安装。应用 ID 和签名证书必须与旧版一致。**如遇签名冲突，请勿卸载旧版**，否则本地收藏、观看历史及下载内容均会丢失。

## 查找和观看

- **Каталог（目录）**：横向滑动切换来源。工具栏可以刷新目录或在海报网格与紧凑列表之间切换。搜索会查询所有来源，清空搜索框即可返回当前来源。
- **Закладки（收藏）**：点击详情页的书签图标，或长按海报。最新收藏排在最前面。
- **Серии（剧集）**：较长的剧集列表每 30 集分为一组。点击集号播放，长按可添加或移除观看标记。勾号表示已看，↗ 表示跳转到原平台，并不表示免费。
- **播放器**：轻触可以暂停或继续播放，全屏时可显示控制栏。双击左侧或右侧可后退或快进 10 秒，长按以 2 倍速播放，上下滑动切换剧集。自动连播不会自行打开外部网站。
- **Продолжить просмотр（继续观看）**：启动时不会自动播放。首页会显示上一部未看完的作品，内置播放器会保存进度。在外部平台观看后，可手动标记。
- **История（历史）**：清空历史会重置观看标记及播放位置，不会删除收藏或已下载影片。旧测试版本中的 BlinkDrama、SEZOOON 和 FlexTV 条目仍会隐藏。

## 来源与权限

| 来源 | 播放方式 |
| --- | --- |
| [VibeShort](https://www.vibeshort.live/ru) | 仅明确标为免费的剧集可在应用内播放，其余由原平台处理。 |
| [Иви](https://www.ivi.tv/shorts)、[Сторис](https://stories.show/app/serials/collections/teper-besplatno) | 新增迷你短剧目录，通过官方页面观看。 |
| [ShortMax](https://shorttv.live/ru/dramas)、[MoboReels](https://www.moboreels.com/ru/dramas) | 官方俄语目录。ShortMax 优先使用完整剧集列表，必要时读取分页索引。 |
| [DramaWave](https://mydramawave.com/) | Narto Drama 收录的俄语配音作品，跳转至 DramaWave。 |
| [ReelShort](https://www.reelshort.com/ru) | 手动核对的 8 部短剧及完整目录入口，不自动抓取网页。 |
| [Короткий метр（短片）](docs/open-films.md) | 4 个条目，共 6 个 Blender Foundation 视频，可在线播放或离线下载。 |

平台公布总集数时，即使预览只列出一部分，应用也会显示完整的集号范围。若平台未提供单集直链，请在剧集页面选择对应集号。显示集号不代表获得播放权限，登录、订阅和地区限制仍然适用。俄语片名也不保证有俄语配音。

## 离线观看与数据

1. 打开 **Загрузки → Открыть короткометражки**，选择影片并点击下载图标。《Caminandes》也可选择 **Скачать все серии（下载全部剧集）**。
2. 默认仅在不计流量的网络（通常为 Wi-Fi）下载。可在 **Загрузки（下载）**中修改新任务的设置。资源不足时，Android 可能延后执行。
3. 等待显示 **Скачано（已下载）**。应用核对文件长度和 SHA-256 后才将文件设为可播放。可以取消、重试或清除未下载完整的文件；服务器支持 HTTP Range 时，可断点续传。
4. 在飞行模式下打开 **Загрузки → Смотреть офлайн**。点击垃圾桶图标可删除文件。影片保存在应用私有目录中，不参与备份，也不会因清理缓存而删除。

仅可下载[许可清单中的 CC BY 影片](docs/open-films.md)。其他平台允许免费观看并不代表允许下载。目录缓存总计不超过 5 MiB，保留 7 天，超过 30 分钟后会尝试刷新。流媒体缓存上限为 512 MiB，7 天未访问的片段会被清理；这**不能替代离线下载**。在不计流量的网络上，应用可能预加载下一集最多 10 秒的内容。

应用需要联网、读取网络状态以及在重启后保留调度任务的权限（`RECEIVE_BOOT_COMPLETED`），不会请求访问私人文件。搜索词可能会传给搜索服务。收藏、观看历史和进度保存在设备上。

## 构建和验证

使用 JDK 17 或 21、Android SDK Platform 35 和 Build Tools 35.0.0。请设置 `ANDROID_HOME`，或在 Android Studio 中选择 SDK。Gradle 8.11.1 Wrapper 会验证分发包的 SHA-256。Windows 用户请使用 `gradlew.bat`。

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./gradlew assembleRelease assembleDebugAndroidTest
```

- 调试包：`app/build/outputs/apk/debug/app-debug.apk`。本机调试签名不一定与已安装版本一致。
- 未签名的正式包：`app/build/outputs/apk/release/app-release-unsigned.apk`。分发前请完成[签名及发布检查](docs/releasing.md)。
- 在线验证：`./gradlew -PverifySources testDebugUnitTest`。需要网络连接，会下载约 35 MB 的短片，平台返回的数据可能变化。
- 请在专用测试设备或模拟器上运行 `./gradlew connectedDebugAndroidTest`。设备测试也需要网络连接。

[版本说明](docs/releases/0.21.0.md) · [技术说明](memory/docs/project.md) · [影片及许可](docs/open-films.md)
