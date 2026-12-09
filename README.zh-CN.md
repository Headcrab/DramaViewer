# DramaViewer

[Русский](README.md) · [English](README.en.md) · **简体中文**

一款用于查找和观看短剧的 Android 应用。你可以按剧名搜索、收藏短剧，也可以从观看历史继续观看。应用界面为俄语。

## 安装

1. 在手机上登录有权访问此私有仓库的 GitHub 账号。[打开最新发布页](https://github.com/Headcrab/DramaViewer/releases/latest)
2. 在 **Assets** 一栏下载并打开 `DramaViewer-*.apk`。应用需要 Android 8.0 或更高版本。首次安装时，Android 可能会提示你为打开 APK 的应用开启「安装未知应用」权限。

更新时，可以用新的 APK 覆盖安装从此仓库发布页下载的旧版。收藏、观看历史和已看标记都会保留。

从 **0.20.3** 起，片单和搜索中已移除 BlinkDrama、SEZOOON 和 FlexTV。这些来源的收藏和观看记录仍保留在设备上，但应用中将不再显示。

## 使用方法

- **找剧。** 按剧名搜索会覆盖 VibeShort、ReelShort、DramaWave、MoboReels 和 ShortMax 这五个来源。只想浏览某个平台时，清空搜索框并切换到对应标签页。
- **切换集数。** 在视频上向上滑动播放下一集，向下滑动返回上一集。播放器会记住你是否开启自动连播。
- **控制播放。** 点击全屏图标进入全屏。长按视频可用 2 倍速播放，松手恢复正常速度。播放期间屏幕会保持亮起。
- **查看已看集数。** 一集播放结束后，集数旁会出现勾选标记。点击搜索框上方的图标可打开收藏和观看历史。

可观看的剧集会在 DramaViewer 内播放。分集列表中的 **$** 表示来源将该集标记为付费。剧集能否播放取决于来源。左右滑动标签栏可查看更多来源。

ShortMax 会显示平台提供的配音标签。俄语剧名也可能配有其他语言的音轨。

## 缓存与流量

| 缓存内容 | 工作方式 |
| --- | --- |
| 片单 | 离线也能打开上次加载的片单。距上次更新超过 30 分钟时，打开片单会触发后台刷新。总上限为 5 MiB，最长保留 7 天。 |
| 视频 | 已加载的视频片段可重复使用。总上限为 512 MiB，连续 7 天未使用的片段会被清理。打开剧集时仍需联网获取播放链接。 |
| 下一集 | 观看时，应用可以预加载下一集开头约 10 秒的视频。预加载仅在不按流量计费的网络下进行。 |

## 从源码构建

安装 JDK 17 或更高版本以及 Android SDK Platform 35。在 Android Studio 中设置 SDK 路径，或设置 `ANDROID_HOME`。在仓库根目录运行以下命令。

```sh
./gradlew assembleDebug
```

APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。Windows 用户请运行 `gradlew.bat assembleDebug`。

如需运行设备测试，请连接 Android 设备或启动模拟器，然后运行 `./gradlew connectedDebugAndroidTest`。联网测试取决于各来源的可用性。[技术笔记（俄语）](memory/docs/project.md)
