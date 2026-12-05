# BiliDl

BiliDl is a Bilibili-focused Android downloader. The project uses its own Bilibili parsing and transfer logic; it does not bundle yt-dlp, FFmpeg, or aria2.

## Implemented

- Parse Bilibili b23.tv, BV, av, ep, and ss links.
- Load a public hot-video home feed automatically and present videos in an adaptive poster grid based on available width with covers, duration, uploader, views, and danmaku counts.
- Search Bilibili videos by keyword, uploader, or title with WBI signing and compatible endpoint fallbacks; the feed and search list paginate automatically while scrolling.
- Open a full video detail page with creator, engagement statistics, publication date, description, available qualities, multipart selection, and download actions.
- Integrate Media3 for in-app playback of DASH video/audio streams using their initialization and index byte ranges; direct MP4 streams use the progressive player path.
- Resolve video metadata, all multipart page CIDs, cover art, and the quality options returned by Bilibili for each page.
- Use Bilibili's WBI-signed playurl endpoint to request DASH streams and show only qualities actually returned by the API.
- Download video and audio streams with BiliDl's own HTTP Range scheduler: parallel 16 MiB range chunks, validator-aware resume, durable pause/failure checkpoints, bounded retry, and sequential fallback.
- Mux DASH video/audio into MP4, interleaving samples by presentation timestamp without re-encoding. AAC audio-only downloads are packaged as M4A; unsupported DASH audio codecs are rejected before transfer rather than producing silent or broken output.
- Support Bilibili web QR authorization and optional Cookie entry. Recognized session fields are encrypted locally with Android Keystore AES-GCM; the complete stored Cookie header is reused for authenticated playurl and CDN requests.
- Handle multipart video selection, batch task creation, WorkManager background tasks, foreground progress notifications, and task restoration.
- Optionally export segmented Bilibili danmaku as XML and BCC subtitles as SRT. The two options are controlled separately in Settings and are saved with each task.
- Validate MP4 structure and FLV tag boundaries before publishing direct downloads; validate MP4 sample-table references after DASH remux. MediaStore copies are checked byte-for-byte before they become visible.
- Save finished media and sidecar files in Download/BiliDl through MediaStore without requesting broad storage access.
- Use the BiliVdl Android UI source from the user's `sxsbsxs/bilibilivdl` repository for the home, discovery, downloads, profile, video detail, video-card, and comment presentation. The screens call back into BiliDl's existing Bilibili repository, encrypted session store, Room task database, and WorkManager queue; they do not bundle a second download backend.
- Expose working download preferences in the BiliVdl profile: preferred quality, task concurrency, Wi-Fi-only scheduling, danmaku/subtitle sidecars, audio-only downloads, and safe temporary-cache clearing.
- Ship an original adaptive launcher icon, themed monochrome icon, and matching foreground download notification icon.
- Include an original C++/JNI core for positional writes, durable file sync, and structural MP4 inspection. The inspector checks box boundaries, track/sample tables, timing-table counts, chunk mappings, and verifies that each media chunk points into an actual mdat payload.

## Repository layout

- app: Android application, platform integration, download worker, Bilibili API, account authorization, and task orchestration.
- bilivdl-ui: reusable Android UI library containing the adapted BiliVdl layouts, theme, navigation, fragments, player presentation, adapters, and UI-to-host callback contract.
- app/src/main/java/com/example/bilidl/common/content: danmaku/subtitle models, protobuf parsing, and export.
- app/src/main/cpp: native transfer and MP4 inspection core.
- docs: architecture and feature status.
- metadata: store/listing descriptions.
- scripts: repeatable repository checks.
- tools/formatting: contributor formatting conventions.
- .github/workflows: Android CI, source checks, and tagged debug test builds.

`bilivdl-ui` is a presentation-only Android library. BiliDl remains the single owner of network access, credentials, database state, download scheduling, and media transfer. The imported UI source and GPL-3.0 notice are documented in `bilivdl-ui/UPSTREAM_NOTICES.md`.

## Build

The Android module compiles against Android API 36 to satisfy the current Media3 playback dependencies; the app target SDK remains independently configured.

Use JDK 17 and the checked-in Gradle Wrapper (it downloads the pinned Gradle version), or run:

    ./gradlew --no-daemon :app:assembleDebug
    ./gradlew --no-daemon :app:testDebugUnitTest

The Android workflow builds Debug and an optimized Release APK, runs native MP4 inspector tests, verifies native libraries and product assets, executes unit/Room integration tests, and uploads both APKs. On non-PR pushes (including `work/**` branches), the Release APK is automatically signed when all four signing secrets are configured; pull-request builds remain unsigned because GitHub does not expose repository secrets to forked PRs.

## License

This project is distributed under **GNU GPL-3.0-only**. The integrated `bilivdl-ui` module is adapted from the upstream BiliVdl UI source, which is explicitly licensed under GPL-3.0; see [`bilivdl-ui/UPSTREAM_NOTICES.md`](bilivdl-ui/UPSTREAM_NOTICES.md) for provenance and attribution details. The complete license text is in [`LICENSE`](LICENSE).

## Downloads

Official install packages, when a reviewed release is published, will be listed on the [GitHub Releases page](https://github.com/sxsbsxs/bili-download/releases). There is currently no stable tagged release. The CI Release artifact is signed when signing secrets are configured; otherwise it is unsigned and intended only for build verification.

## Release signing

The Android CI automatically signs optimized Release APKs on non-PR pushes when the following repository Actions secrets are configured. Pull-request builds remain unsigned. The manual release workflow also uses these secrets to create a signed, optimized draft APK:

- `ANDROID_KEYSTORE_BASE64`: base64-encoded JKS or PKCS12 keystore.
- `ANDROID_KEYSTORE_PASSWORD`: keystore password.
- `ANDROID_KEY_ALIAS`: signing key alias.
- `ANDROID_KEY_PASSWORD`: signing key password.

Add these values in **Settings → Secrets and variables → Actions → New repository secret**. The CI checks the APK signature after building and fails if only some of the four secrets are configured. If none are configured, it deliberately produces an unsigned APK instead of creating a temporary key. The manual release workflow still runs only from `main`, verifies the APK signature and embedded version, and publishes a draft prerelease for review. Never commit the keystore or secret values. Keep the signing key backed up securely; losing it can prevent updates to an already-published application ID.

## Current limits

- Multi-segment legacy DURL/FLV streams are reported as unsupported rather than concatenated unsafely.
- DASH remuxing still uses Android MediaExtractor/MediaMuxer, not FFmpeg. AAC is the guaranteed audio packaging path; other audio codecs are rejected until an audited LGPL FFmpegKitNext source build is integrated. Device video codec and muxer support can still vary.
- Danmaku/subtitle export is implemented but still needs live Bilibili CDN and on-device validation across representative public and account-authorized videos.
- The native MP4 inspector validates the container and sample-table references; it does not decode frames or prove audio/video perceptual quality.
- Room v1 is the durable task index for task specifications, lifecycle state, resource records, and transition history. WorkManager owns execution scheduling; SharedPreferences is retained as a compatibility mirror for older installs.
- The app does not bypass DRM, paid access, or Bilibili's access controls.

Use BiliDl only for content you are authorized to save, and follow Bilibili's terms and the creator's rights.
