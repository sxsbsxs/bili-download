## User problem

Describe the problem this change solves.

## Change summary

- Describe the change.

## Scope

- [ ] Android app
- [ ] BiliVdl UI module
- [ ] Bilibili API / account handling
- [ ] Download engine / media validation
- [ ] Build, CI, or documentation

## Verification

- [ ] `./gradlew --no-daemon :app:assembleDebug`
- [ ] `./gradlew --no-daemon :app:assembleRelease`
- [ ] `./gradlew --no-daemon :app:testDebugUnitTest :bilivdl-ui:testDebugUnitTest`
- [ ] Native MP4 inspector tests
- [ ] Manual device verification (state device and Android version below)

Tested device / Android version:

## Safety and compatibility

- [ ] No Cookie, token, QR payload, or private account data is logged or committed.
- [ ] Resume, cancellation, retry, and output validation remain correct (when download code changes).
- [ ] Accessibility labels, system insets, and loading/empty/error states are handled (when UI changes).
- [ ] Package ID, Room schema, permissions, and signing implications are documented.
- [ ] Upstream notices and GPL-3.0-only terms are preserved.
