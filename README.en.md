<img src="docs/brand/wordmark.svg" alt="DramaViewer" width="360">

[Русский](README.md) · **English** · [简体中文](README.zh-CN.md)

# DramaViewer for Android

Search for short dramas by their Russian titles, save bookmarks and resume playback. **Короткий метр** (Short films) includes complete films you can keep on your phone. The interface is in Russian. Requires Android 8.0 or newer.

## Install and update

1. Sign in to GitHub with access to the [private repository](https://github.com/Headcrab/DramaViewer) and open [release 0.21.5](https://github.com/Headcrab/DramaViewer/releases/tag/v0.21.5).
2. Under **Assets**, download `DramaViewer-0.21.5.apk`. Use the accompanying `SHA256SUMS` to check the file.
3. Open the APK on your phone. If Android requests permission, grant it only to the app you used to open the file.

Install **over the existing app**. If the signatures conflict, keep the installed version. Uninstalling deletes your local bookmarks, history and downloads.

**Upgrading from 0.21.4?** This version removes the option to link files from your device to episode numbers. Previously linked files no longer appear in DramaViewer. Downloads from «Короткий метр» remain available.

## Where to watch

| Shelf | Playback |
| --- | --- |
| Что посмотреть (Watch now) and [Короткий метр (Short films)](docs/open-films.md) | Four titles with six Blender Foundation videos. All six support in-app playback and downloads. |
| VibeShort, ReelShort, DramaWave, ShortMax | Open a title and tap a number in the episode grid. The built-in player will try to stream that episode. |
| MoboReels | Episode lists load, but playback is unavailable for new entries from the official catalog. |
| [Иви](https://www.ivi.tv/shorts) and [Сторис](https://stories.show/app/serials/collections/teper-besplatno) | Tap a number and confirm to open the official site. Иви opens a specific episode when a link is available. Otherwise, select the episode on the series page. Opening the site leaves watch history unchanged. |

The app caches episode lists. A listed episode may be unavailable, and Russian titles do not guarantee Russian audio. A `$` marks known paid episodes on the original platform. Price information is incomplete. DramaWave and MoboReels have no price markers.

## Search, controls and progress

- **Search** covers all sources. Clear the field to return to the selected shelf. The app remembers your choice between sessions.
- **Player controls.** Tap to pause or resume, or to show controls in fullscreen mode. Double-tap the left or right half to seek back or forward 10 seconds. Hold to play at 2× speed.
- **Episodes** follow the numbered list. Swipe up for the next episode or down for the previous one. You can enable auto-next separately. After a downloaded video, auto-next only plays another downloaded episode.
- **Watch history.** Hold an episode number in the in-app playback grid to toggle its watched status. Clearing history resets playback positions and watched marks while keeping bookmarks and downloads.

## Offline viewing and data

1. Open **Каталог → Короткий метр → Каминандес** and tap **Скачать сериал полностью** (Download the entire series). This appears only for multi-episode titles with a verified download for every episode. For single films or individual episodes, use the adjacent download icon.
2. Review the count, total size (three episodes, 300.0 MB), saved and queued files, remaining bytes and network policy. Confirm with **Скачать**. The app checks free space including existing jobs, skips saved files and avoids duplicate jobs.
3. New jobs default to unmetered networks, usually Wi-Fi. The **Только безлимитные сети** switch under **Загрузки** affects new jobs. Follow individual progress, cancel, retry or discard partial files. Resume requires an exact HTTP range response.
4. Wait for **Сериал скачан полностью** (Series downloaded) or **Скачано** on an episode. In airplane mode, open **Загрузки → Смотреть офлайн**. The file becomes playable only after length and SHA-256 verification. Use the trash icon to delete the downloaded copy from private storage.

Only [six CC BY videos](docs/open-films.md) are downloadable. Each has two Internet Archive links to the same file. The catalog cache holds up to 5 MiB for seven days and refreshes after 30 minutes. The streaming cache holds up to 512 MiB and removes entries after seven idle days. Use downloads for offline viewing. The app preloads the next episode on unmetered networks.

The app needs internet access and network status for catalogs and playback. It uses `RECEIVE_BOOT_COMPLETED` to restore queued jobs after a restart. Providers and third-party services may receive search terms, title IDs and episode numbers. The app stores bookmarks, history and progress on the device. Clearing the cache keeps completed downloads.

## Build and verify

Use JDK 17 or 21, Android SDK Platform 35 and Build Tools 35.0.0. Set `ANDROID_HOME` or select the SDK in Android Studio. The Gradle 8.11.1 Wrapper verifies its distribution checksum. On Windows use `gradlew.bat`.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./gradlew assembleRelease assembleDebugAndroidTest
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The unsigned release APK is at `app/build/outputs/apk/release/app-release-unsigned.apk`.

The [0.21.5 APK](https://github.com/Headcrab/DramaViewer/releases/tag/v0.21.5) uses `versionName=0.21.5` and `versionCode=33` set by an external Gradle init script at build time. [app/build.gradle](app/build.gradle) still defaults to `0.21.4` and `32`. The [signing script](scripts/sign-update.sh) and [release guide](docs/releasing.md) target 0.21.4.

- `./gradlew -PverifySources testDebugUnitTest` checks online catalogs and downloads a 35 MB film. Catalog checks cover episode lists. They do not verify playback of every stream.
- `./gradlew connectedDebugAndroidTest` runs instrumented tests. Use a dedicated Android device or emulator with network access.

[Releases](https://github.com/Headcrab/DramaViewer/releases) · [Technical notes for 0.21.4](memory/docs/project.md) · [Credits](docs/open-films.md)
