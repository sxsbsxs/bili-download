# Changelog

All notable user-facing changes will be recorded here. Entries are grouped by development state until tagged releases are published.

## Unreleased

- Integrate the BiliVdl presentation layer with BiliDl's existing Bilibili repository, Room task store, WorkManager scheduler, and native segmented downloader.
- Retain the Bilibili home feed, search, detail/player, account authorization, local media, DURL/FLV handling, danmaku/subtitle options, and download task flows from the integrated feature line.
- Use 16 MiB range chunks, default to 8 concurrent requests, and expose the 16-request preset.
- Reduce successful segmented-download disk syncs to one final sync while retaining checkpoint sync on cancellation or failure.
- Add a GPL-3.0-only license and contributor/security documentation.
- Fix the HomeFragment saved-state compile blocker and remove a duplicate downloader test class that prevented test compilation.
- Virtualize the home feed and inline search results in one RecyclerView, and move home search/feed copy into Android string resources.
- Keep feed empty/error state and feed pagination isolated while inline search is active; clear stale refresh indicators when search is collapsed or resubmitted.
- Preserve the home feed's RecyclerView layout state when switching into and out of inline search, including process recreation while search is open.
- Route Room task registration, pause, delete, history, resource, retry and lookup operations through DownloadsViewModel; remove runBlocking from MainActivity.
- Replace the WorkManager progress callback's blocking Room write with an ordered coroutine-backed queue that flushes before task completion or pause handling.
- Add a shared OkHttp transport for repository JSON/form, subtitle and danmaku requests, with bounded response reads and MockWebServer regression tests.
- Correct Bilibili -111 CSRF classification and distinguish -352 risk control, -403 forbidden and -509 rate-limit responses.
- Validate legacy DURL URLs before they enter CDN fallback lists; reject malformed hosts and embedded credentials.
- Move Downloads and Settings/Profile layout copy into Android string resources.
- Avoid duplicate push/PR CI work by grouping workflow runs on the same branch.

> This section is not a release record. A version is considered released only after a reviewed, signed artifact and a corresponding Git tag are published.
