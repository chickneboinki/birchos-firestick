# BirchOS TV — dedicated Android TV / Firestick client

Standalone native Android Leanback client for chickneboinki/birchos-firestick. This source is separate from the BirchOS website.

## Default launch and catalog

The launcher opens BirchActivity, restores the service origin, and defaults to https://birchostvv.lovable.app without manual URL entry. An optional BIRCHOS_BASE_URL build variable overrides that origin. SetupActivity remains available for explicit configuration.

Home, Movies, TV Series and Anime query the website's public read-only endpoint:

- `/api/public/catalog?section=home|movies|tv|anime&q=...&offset=0&limit=20`
- `/api/public/catalog?id=550&type=movie`
- `/api/public/catalog?id=1399&type=tv&season=2`

Rows use ID, title, media type, image URLs, overview, date and rating. Detail responses expose runtime, cast, season metadata and episodes for the selected season. Selecting another season fetches that season on demand. IDs for playable episodes preserve `seriesId:season:episode`.

TMDB credentials stay on the website server. Neither credentials nor private account data belong in this client. The website must be published with the new public endpoint before the client can populate its tabs.

## Playback

Live TV and Sports retain Media3/ExoPlayer HLS playback and the existing public TV APIs. Movies and episodes use a hardware-accelerated WebView at the fixed FrameXTV HTTPS embed origin; HTML is never sent to ExoPlayer. File/content access, insecure mixed content, pop-up windows and unrelated top-level navigation are disabled. Loading failures show a message rather than crash the HLS player.

The remote D-pad controls the web player. Play/pause keys are forwarded to directly accessible HTML video elements; cross-origin iframe players may require their own on-screen controls. Stop exits and Back returns to details. Provider availability, geographic restrictions and playback rights still apply; a catalog entry does not guarantee a playable stream.

## Fixed APK release

A main-branch push or manual run triggers `.github/workflows/build-apk.yml`. The workflow installs Java 17, Gradle 8.9 and Android SDK 35, runs the focused endpoint-policy tests, and builds the debug-signed sideload APK. It names the result `BirchOS-Firestick.apk`, uploads a run artifact, and uses `softprops/action-gh-release@v2` with `contents: write` to replace the asset on release tag `v1.0.0`.

The expected fixed download URL is:
`https://github.com/chickneboinki/birchos-firestick/releases/download/v1.0.0/BirchOS-Firestick.apk`

The tinyurl.com/birchosapk redirect must already point to this URL; this source does not modify or verify that redirect. The workflow uses the repository's Actions allowance.

The APK is debug-signed, not an Amazon Appstore release. Runner-generated signing keys may differ between builds, requiring uninstall before reinstall if signatures conflict. Stable signing credentials are not included.

## Verification status

The website catalog's live Home/Anime and movie/TV detail responses and four focused contract tests passed. Android XML and archive contents were inspected. The Android SDK/compiler is unavailable in this workspace, so the APK and Android unit tests have not run here. GitHub returned account-suspended errors for both connected accounts, preventing pushing this source or monitoring Actions. Restore repository access, upload this tree to main, then verify the Actions build and real Firestick playback/remote controls.

Local Android build with the SDK and Gradle installed:
`gradle --no-daemon --max-workers=2 :app:testDebugUnitTest :app:assembleDebug`


## 0.2.0 changes
- Fixed Watch Now / episode OK (D-pad CENTER + ENTER) that previously produced a white screen with no action
- Episode picker moved up into a horizontal row near Watch Now (no more buried vertical list at bottom)
- Continue Watching row on Home (SharedPreferences progress, resume seek for HLS)
- Search button top-right + MENU/SEARCH key
- Catalog load-more when selection nears end of rows
- Live TV guide-style single-column channel list; status overlay auto-hides; clears on tune


## Auto-update (0.3.0)

On launch the app calls `GET {origin}/api/public/app/version`.

If `versionCode` is greater than the installed build, a dialog offers **Update** / **Later** / **Skip this version**.

Update downloads the APK from `apkUrl` (must be HTTPS), then opens the system installer via FileProvider.

Firestick requires **Install unknown apps** permission for BirchOS (prompted automatically on Android 8+).

### Version endpoint contract

```json
{
  "versionCode": 3,
  "versionName": "0.3.0",
  "apkUrl": "https://github.com/OWNER/REPO/releases/download/v0.3.0/BirchOS-TV.apk",
  "changelog": "Optional notes shown in the dialog",
  "force": false
}
```

- `versionCode` — integer, must match `versionCode` in `app/build.gradle.kts`
- `apkUrl` — direct HTTPS link to the APK (GitHub Release asset works)
- `force` — if true, no Later / Skip buttons
