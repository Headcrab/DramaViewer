<img src="docs/brand/wordmark.svg" alt="DramaViewer" width="360">

[Русский](README.md) · **English** · [简体中文](README.zh-CN.md)

# DramaViewer for Android

Search for short dramas by their Russian titles, save bookmarks and resume playback. **Короткий метр** (Short films) includes complete films you can keep on your phone. The interface is in Russian. Requires Android 8.0 or newer.

## Install and update

1. Sign in to GitHub with access to the [private repository](https://github.com/Headcrab/DramaViewer). Open [Releases](https://github.com/Headcrab/DramaViewer/releases).
2. Pick a stable release with a signed `DramaViewer-*.apk` under **Assets**. Source archives are not Android installers. If a new version has no APK, use the [latest stable release](https://github.com/Headcrab/DramaViewer/releases/latest).
3. Open the APK on the phone and, if prompted, allow installation only from the app used to open this file.

Install over the existing app. Both the package ID and signing certificate must match. **Do not uninstall to resolve a signature mismatch.** Uninstalling deletes local downloads, history and bookmarks.

## Find and watch

- **Каталог**: scroll the source strip horizontally. The toolbar switches between posters and a compact list and can refresh the catalog. Search spans all collections; clear the query to return to the selected one.
- **Закладки**: use the bookmark in the title page or hold a poster. Newest bookmarks appear first.
- **Серии**: long episode lists use ranges of 30. Tap a number to watch; hold to mark or unmark it. A check mark means watched. ↗ opens the provider, not necessarily a free episode.
- **Player**: tap to pause or resume, or show controls in full screen. Double-tap the left or right side to seek 10 seconds. Hold for 2× speed; swipe up/down to change episodes. Optional autoplay never launches an external site by itself.
- **Продолжить просмотр**: playback no longer starts on launch. The home screen offers the latest unfinished episode and the internal player remembers the time. For external playback, mark progress manually.
- **История**: clearing history also clears watched markers and positions, not bookmarks or downloads. Old BlinkDrama, SEZOOON and FlexTV test entries stay hidden.

## Catalogs and availability

| Collection | Playback |
| --- | --- |
| [VibeShort](https://www.vibeshort.live/ru) | Only episodes explicitly marked free use the internal player. The provider handles the rest. |
| [Иви](https://www.ivi.tv/shorts) and [Сторис](https://stories.show/app/serials/collections/teper-besplatno) | New mini-drama collections with official outbound links. |
| [ShortMax](https://shorttv.live/ru/dramas) and [MoboReels](https://www.moboreels.com/ru/dramas) | First-party Russian catalogs. ShortMax uses its full index and falls back to paginated pages. |
| [DramaWave](https://mydramawave.com/) | Russian dubbing selections indexed by Narto Drama, opening on DramaWave. |
| [ReelShort](https://www.reelshort.com/ru) | Eight hand-checked series and a shortcut to the complete catalog. No automated page scraping. |
| [Короткий метр](docs/open-films.md) | Four titles, six Blender Foundation videos available for streaming and download. |

A listed number is not an entitlement. When the publisher declares a total, the app displays the full range even when the preview is shorter. Without a direct link, choose the episode on the provider's series page. Sign-in, subscriptions and regional restrictions still apply. A Russian title does not guarantee Russian audio.

## Offline viewing and data

1. Open **Загрузки → Открыть короткометражки**. Select a film and tap its download icon. For Caminandes you can also choose **Скачать все серии**.
2. New transfers default to unmetered networks, usually Wi-Fi. Change the switch under **Загрузки**. Android may defer background work when resources are low.
3. Wait for **Скачано**. Files are published only after length and SHA-256 verification. You can cancel, retry or discard partial files. Transfers resume when the server supports HTTP Range.
4. In airplane mode, open **Загрузки → Смотреть офлайн**. Use the trash icon to delete a copy. Files are in the app's private, non-backed-up storage, outside the cache.

Only [allowlisted CC BY films](docs/open-films.md) can be downloaded. Free playback elsewhere is not a download license. Catalog snapshots use up to 5 MiB for seven days and refresh after 30 minutes. Stream cache is limited to 512 MiB; fragments expire after seven idle days. It is **not an offline copy**. Up to ten seconds of the next eligible episode may preload on an unmetered network.

Android permissions cover Internet access, network state and restoring scheduled jobs across reboot (`RECEIVE_BOOT_COMPLETED`). No access to personal files is requested. A search provider may receive your query. Bookmarks, history and progress remain on device.

## Build and verify

Use JDK 17 or 21, Android SDK Platform 35 and Build Tools 35.0.0. Set `ANDROID_HOME` or select the SDK in Android Studio. The Gradle 8.11.1 Wrapper verifies its distribution checksum. On Windows use `gradlew.bat`.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./gradlew assembleRelease assembleDebugAndroidTest
```

- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`. Its locally generated key may not match an installed app.
- Unsigned production APK: `app/build/outputs/apk/release/app-release-unsigned.apk`. Follow [signing and release checks](docs/releasing.md) before distribution.
- Live tests: `./gradlew -PverifySources testDebugUnitTest`. These need network access and download a 35 MB film. Provider responses may change.
- Use a disposable Android device or emulator for `./gradlew connectedDebugAndroidTest`. Instrumented tests also require a network.

[Release notes](docs/releases/0.21.0.md) · [Technical notes](memory/docs/project.md) · [Credits](docs/open-films.md)
