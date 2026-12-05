# Feature status

This file is a status sheet, not a marketing checklist.

| Area | Current state | Notes |
|---|---|---|
| Bilibili links | Implemented | b23.tv, BV, av, ep, ss |
| Video metadata | Implemented | CID, page list, title, cover, uploader |
| Available qualities | Implemented | Read from Bilibili playurl response |
| DASH video + audio | Implemented | Separate streams downloaded then remuxed |
| Audio-only | Implemented with limits | AAC DASH is packaged as M4A |
| Segmented HTTP | Implemented | Range scheduler, ETag/Last-Modified checkpoints, bounded retry |
| QR authorization | Implemented | Bilibili web QR login; SESSDATA stored with Android Keystore |
| Background tasks | Implemented | WorkManager foreground worker; Room stores task specs and lifecycle snapshots |
| Persistent task history | Implemented | Room task/resource/event tables; legacy SharedPreferences specifications are migrated |
| Task search and observation | Implemented | Search title/uploader/BV and observe task/resource/event Flow |
| Resource history | Implemented | Main media and sidecar content URIs are stored per task |
| MP4 validation | Implemented | C++ box/sample-table checks before publication |
| NFO metadata export | Implemented | Every completed media download writes a Kodi-compatible local `.nfo` sidecar with BVID/AV, uploader, description, category, tags, duration, and publish date; no telemetry or account request is involved |
| Danmaku export | Implemented, needs live-device verification | Segmented protobuf is exported as Bilibili XML; opt-in in settings |
| Subtitle export | Implemented, needs live-device verification | BCC subtitle JSON is exported as SRT; opt-in in settings |
| Multiple DURL/FLV segments | Not implemented | Multi-segment legacy streams are rejected instead of concatenated unsafely |
| Native MP4 muxer | In progress | Android MediaExtractor/MediaMuxer still performs sample extraction/remuxing |
| Room task database | Implemented, schema v1 | Room is the durable task/resource/event index; WorkManager remains the execution scheduler |
| Room integration | Automated JVM tests | Robolectric-backed in-memory SQLite tests cover persistence, search, progress, upsert safety, and foreign-key cascade |
| Batch task management | Implemented | Multi-select visible tasks to pause, resume, cancel, or delete completed files with confirmation; global retry-failed remains available from the management menu |
| Saved resource browser | Implemented | Completed task rows open saved MP4, danmaku XML, and subtitle SRT resources |
| Task execution history | Implemented | View timestamped status changes and failure/retry messages per task |
| Live CDN/device QA | Not verified by CI | CI cannot prove Bilibili account access, CDN behavior, or playback on every phone |

## Release gate

A feature is not considered verified just because it compiles. Before marking danmaku/subtitle export as fully verified, test on-device with:
- a public video with multiple danmaku segments;
- a video with at least one official or creator-provided BCC subtitle;
- an account-authorized video if Bilibili requires login;
- playback/opening of the resulting XML and SRT files.
