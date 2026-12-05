# Bili-download project audit tracker

Baseline: `work/merged-ui-download-performance-20261205`, PR #33. The 44 grouped findings below are counted once each; repeated statements in the supplied review are consolidated.
This tracker reconciles the supplied repository audit with the current integration branch. “Done” means implemented and checked in source/CI; it does not imply live Bilibili or physical-device validation.

## Current result

| Status | Count | Meaning |
|---|---:|---|
| Done | 13 | Implemented in the current working branch; source/CI evidence exists |
| Partial | 19 | A meaningful first phase exists, but scope or verification remains |
| Open / blocked | 12 | Not implemented, requires external configuration, or cannot be verified here |

The original review repeats several UI/architecture observations, so duplicate statements are grouped rather than counted twice.

## Blocking and release readiness

| Finding | Status | Evidence / remaining work |
|---|---|---|
| No LICENSE | Done | GPL-3.0-only added; retained because the imported UI is GPL-3.0 licensed |
| `com.example.bilidl` application identity | Done | App `applicationId` and app resource namespace are `com.sxsbsxs.bilidl`; implementation Kotlin packages remain under `com.example.bilidl` intentionally for now |
| Debug-only distribution | Partial | Optimized Release build, R8/resource shrinking and protected signed-release workflow exist; production signing still needs repository Actions secrets and a signed release run |
| Missing Gradle Wrapper | Done | Wrapper scripts and wrapper JAR are present |
| Missing `.gitignore` | Done | Ignore rules are present and checked by project script |

## Architecture and code quality

| Finding | Status | Evidence / remaining work |
|---|---|---|
| MainActivity God class | Partial | Fragments and ViewModels now exist; download-task operations use `DownloadsViewModel`; MainActivity remains about 7,671 lines and still owns substantial UI orchestration |
| BiliRepository God class | Open | Still about 3,243 lines; split API transport, parsing, WBI, media metadata and account operations |
| `runBlocking` in MainActivity / Worker | Done | Removed from both; Worker progress writes use an ordered coroutine queue and flush before terminal handling |
| Raw `HttpURLConnection` network layer | Open | Still used; no complete OkHttp transport migration or unified interceptor/configuration layer |
| No dependency injection | Open | Construction remains largely manual/singleton based |
| Hardcoded UI strings | Partial | Home/search strings moved into resources; other screens and legacy Activity text remain |
| Room + SharedPreferences mirrored state | Partial | Download operations moved behind ViewModel/repository paths; legacy settings/preferences and compatibility mirrors still need a single-source-of-truth pass |

## Tests and CI

| Finding | Status | Evidence / remaining work |
|---|---|---|
| No segmented downloader tests | Done | Regression tests cover completion sync and pause checkpoint durability |
| No parser / BiliRepository direct tests | Open | Add deterministic fixtures and injectable transport; live Bilibili requests must not be required by unit tests |
| No BiliDownloadEngine mux/commit tests | Open | Test stream merge, finalization, cancellation and partial-file cleanup |
| No automated UI/instrumented tests | Open | No automated `androidTest` UI journey; manual live-device smoke test remains |
| Weak project checks | Partial | `check-project.sh` now checks structural invariants and regressions; static checks still do not replace behavior tests |
| Android Lint missing | Done | Both app and UI modules run `lintDebug` in CI; current run passed |
| ktlint / detekt / Spotless missing | Open | Formatting workflow currently checks repository invariants and whitespace, not Kotlin style/static analysis |
| Hardcoded mobile Chrome UA / Bilibili risk handling | Partial | API error mapping distinguishes -352, -101, -403 and related codes; request identity/UA policy remains browser-like and needs systematic live validation |

## Engineering and community

| Finding | Status | Evidence / remaining work |
|---|---|---|
| No CHANGELOG | Done | CHANGELOG added |
| No CONTRIBUTING / SECURITY / templates | Done | Contribution/security docs and issue/PR templates added |
| No version tags | Open | Version properties and changelog exist; no release tag has been created |
| No repository description/topics/screenshots | Open | Still needs repository metadata and verified screenshots |
| No formal downloadable release | Partial | CI produces debug and optimized unsigned release artifacts; signed public release is not yet available |
| Open issues lack triage process | Partial | Templates exist; existing issues still need review, labels and triage |
| compileSdk 36 / targetSdk 35 mismatch | Open | Still intentionally split; needs a compatibility review before changing target SDK |
| Bilibili App Links not verified | Blocked | Cannot publish `assetlinks.json` for bilibili.com; requires a domain the project owner controls |

## UI and interaction

| Finding | Status | Evidence / remaining work |
|---|---|---|
| Emoji / character icons | Partial | UI module has vector drawables for navigation and common actions; remaining legacy Activity-built surfaces need an icon sweep |
| Inconsistent radius / type / spacing | Partial | Shared color, dimension and text styles exist; remaining Activity literals and screen-level overrides need consolidation |
| Repeated gray cards / visual noise | Partial | Home surface and card borders/elevation were simplified; Downloads/Profile and legacy dialogs still need a full screen-by-screen review |
| Small fixed cover imagery | Partial | Home uses a RecyclerView feed and shared cover dimensions; other lists still need responsive aspect-ratio review |
| Negative-margin layout hacks | Open | Needs a repository-wide layout scan and replacement with parent constraints/insets |
| Loading/empty/error feedback | Partial | Skeleton row and feed states exist; transitions and dialog states are not consistently implemented |
| Dark mode | Partial | DayNight theme existed but had no night palette; a dedicated night color palette has been added in this branch; CI validation is pending; hardcoded colors in legacy Activity still need migration |
| TalkBack content descriptions | Partial | Home controls and key actions have descriptions; not all screens/actions have been audited |
| WindowInsets | Partial | Main app has inset handling; edge-to-edge behavior still needs device/API verification across screens |
| RecyclerView performance | Partial | Home feed/search now share one RecyclerView; remaining screens need verification rather than assuming every list is migrated |
| Process/state restoration | Partial | Home search/feed and selected tab state are saved; not every detail/player/dialog flow is covered |

## Downloader performance

| Finding | Status | Evidence / remaining work |
|---|---|---|
| Concurrency 8 default / 16 preset | Done | Policy offers 1/2/3/5/8/16; default is 8 and cap is 16 |
| 16 MiB segmented chunks | Done | Downloader chunk size is 16 MiB |
| Avoid per-chunk fsync | Done | Successful transfer syncs once at completion; pause/failure syncs completed ranges before checkpoint persistence |
| Preserve keep-alive | Done | Explicit disconnect removed from segmented range cleanup; response streams still close |
| Multi-CDN parallel acceleration | Partial | Bounded source probing exists; no new unbounded parallel CDN downloader was added; further acceleration needs measured device/network evidence |

## Verification limits

- Latest PR CI run at head `22ce774` passed: Debug APK, optimized unsigned Release APK, JVM unit tests, native MP4 tests, source checks and Android Lint.
- CI reported 230 warnings in `app` and 204 in `bilivdl-ui`; warnings are not zero and need staged cleanup.
- CI measured Debug APK at 27,432,446 bytes and optimized unsigned Release APK at 6,155,839 bytes.
- CI artifacts are available from run [47475868264](https://github.com/sxsbsxs/bili-download/actions/runs/47475868264).
- No physical-device screenshot/render audit, live-account validation, real Bilibili download smoke test, or signed-release verification is claimed.
