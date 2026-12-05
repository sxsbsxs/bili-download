# PiliPlus reference scan — player and comments

Reference repository: https://github.com/bggRGjQaUbCoE/PiliPlus
Reference revision inspected: `217fb54f51f6764176319bbdedab2a7522d75401`
License: GPL-3.0. This scan records UI and interaction patterns for adaptation in the existing Kotlin/Compose + Media3 implementation; it does not transplant Flutter widgets or claim source-level parity.

## Inspected source

- `lib/pages/video/view.dart` — video page composition and player/detail integration.
- `lib/pages/video/introduction/ugc/view.dart` — uploader, title, metadata, expandable description, tags, action grid, season and part hierarchy.
- `lib/pages/video/reply/view.dart` — floating sort header, lazy sliver comment list, loading skeleton, refresh, empty/error states, comment composer entry.
- `lib/pages/video/reply/widgets/reply_item_grpc.dart` — reply row geometry, author metadata, nested reply panel, thread indentation, action bar, context menu and haptic interactions.
- `lib/plugin/pl_player/widgets/bottom_control.dart` — seek bar, buffered range, seek-preview, segment markers and drag feedback.
- `lib/plugin/pl_player/view/view.dart` and `lib/plugin/pl_player/controller.dart` — player control visibility and player state.

## Patterns selected for bili-download

### Comments
- Keep the comment list flat and readable; use a consistent avatar column and indent the body/actions to align under author metadata.
- Use low-contrast inset dividers instead of boxing every comment in a card.
- Keep author, relative time and UP-owner badge together; body copy and action row form separate visual levels.
- Make the reply count a compact secondary surface, not another prominent primary button.
- Preserve a fixed sort header and a persistent composer while the comment list scrolls.
- Give the whole comment body a reply affordance, while keeping avatar/profile, like, report and delete actions independent.
- Add tactile feedback to consequential taps.

### Player and video information
- Keep the player viewport persistent while detail/comment content changes.
- Separate uploader/title/statistics/description from playback settings and related videos.
- Expand the description in place; keep tags and part/season selection subordinate to the title and creator information.
- Use a thin progress track with a visible thumb, buffered range and seek feedback; segment/viewpoint overlays should remain optional and only appear when real data exists.
- Auto-hide controls during playback and keep them available while paused; never reset playback position merely because the details panel changes.

## Implementation status

- Existing Compose detail screen already separates the player, intro and comments, and already has a fixed sort row plus bottom composer.
- First PiliPlus-aligned comment pass: 40dp avatar, indented body/action column, inset divider, compact reply surface, whole-row reply tap, and haptic feedback for comment actions.
- Existing player still uses Media3 PlayerView's standard controller. A branded seek/control pass remains to be implemented and must preserve the existing ExoPlayer instance and gesture handling.
- No claim of visual parity or device validation is made until an APK is built and checked on an Android device.


## Follow-up implementation pass

- Added a custom Media3 controller layout with a pink played/scrubber track, visible buffered range, readable current/total time, play/pause, 10-second rewind/forward and a settings entry.
- Configured the controller to auto-hide after three seconds, support direct time-bar scrubbing and use the project's own play/seek icons.
- Reduced the gesture surface to the upper 58% of the player so the bottom seek/control strip remains directly tappable; the gesture view still handles tap-to-toggle and swipe gestures in the picture area.
- Reserved the lower 76dp of the danmaku overlay for player controls. Scrolling, top/bottom fixed and advanced danmaku now use the safe drawing height so comments do not paint over the seek bar and control row.
- Kept the same Media3 PlayerView/ExoPlayer instance; the custom controller is a view-layer change and does not re-create playback when the user interacts with controls.
- Validation is pending: the previously queued build was cancelled during a subsequent branch update, and no CI run has yet completed against the newest controller/danmaku commits.


## Comment overflow and long-press refinement

- Replaced always-visible report/delete text actions with a compact overflow affordance, closer to PiliPlus's contextual comment actions.
- The overflow menu exposes the correct action for the current comment owner: report another user's comment or delete the user's own comment.
- Long-pressing a comment opens the same contextual menu; the normal tap continues to enter the reply flow.
- The row remains a flat list item with a subtle inset divider and a separate reply-count surface.


## Related videos and cover reliability

- Fixed a concrete recommendations bug: `/x/web-interface/archive/related` returns `data` as a JSON array, but the previous implementation passed it to the object-only `checkedData()` helper. Added an array-aware response checker and now feed the actual array into the existing video parser.
- Replaced the separate raw `BitmapFactory` cover-download path in search/related cards with Glide requests carrying Bilibili's Referer and a mobile User-Agent. Glide now handles request caching, asynchronous decode, placeholder and error fallback consistently with the avatar path.
- Removed the now-unused per-screen image executor, manual bitmap LruCache and in-flight cover URL set.
