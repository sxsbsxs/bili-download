# BiliVdl UI source and licensing

This module ports the Android XML layouts, screen styling, and UI components from the user's repository:

- Source project: https://github.com/sxsbsxs/bilibilivdl
- Original UI package: \`com.sxsbsxs.bilivdl.ui\`
- Source paths: \`app/src/main/java/com/sxsbsxs/bilivdl/ui/\` and \`app/src/main/res/\`
- Original upstream project license: GNU GPL v3.0

The UI is adapted to the host application's data and callback boundary. BiliDl keeps its own Bilibili repository, encrypted cookie store, Room task database, WorkManager scheduler, and download engine. The UI module does not bundle a second networking or downloading backend.

The original source project also incorporates bilimiao2 and BiliDownload upstream code. Their notices remain in the original source repository at \`sxsbsxs/bilibilivdl/THIRD_PARTY_NOTICES.md\`; this UI-only module does not import those backend modules.

Keep this notice and the accompanying GPL-3.0 license with redistributed copies of this module.

## Additional BiliTools UI assets and interaction patterns

- Source project: https://github.com/happycola233/BiliTools
- Pinned source revision: `9137ae1b6a4e1bf5a56fe0dbac2cf898be065185`
- License: GNU GPL v3.0 (see `third_party/ui-transplants/bilitools/LICENSE`)
- Imported assets: selected BiliTools Android Vector Drawable icons, prefixed `bt_ic_` under `src/main/res/drawable/`.
- Adapted patterns: expressive motion scheme, shared modal/dialog styling, press feedback and semantic icon treatment. These are UI-only adaptations; no BiliTools networking or download backend is imported.
