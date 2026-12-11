# Contributing to BiliDl

BiliDl is a Bilibili-specific Android downloader. Keep the project self-contained: do not add yt-dlp, FFmpeg, aria2, or a second download backend. The app owns Bilibili parsing, account state, scheduling, segmented transfer, validation, and media publication.

## Before opening a change

1. Check open issues and pull requests for overlapping work.
2. Keep changes focused and preserve existing user-visible behavior unless the issue explicitly changes it.
3. Do not commit APKs, build directories, local.properties, signing keys, cookies, tokens, or personal Bilibili data.
4. For UI changes, follow the existing BiliVdl UI module, shared resources, Bilibili pink accent, accessible labels, and Android system insets. Avoid introducing emoji as navigation icons.
5. For downloader changes, preserve validator-aware resume, cancellation checkpoints, bounded retries, sequential fallback, and the invariant that a completed task is not reported before the output has been validated and published.

## Build and test

Use JDK 17 and the checked-in Gradle Wrapper:

```sh
./gradlew --no-daemon :app:assembleDebug
./gradlew --no-daemon :app:assembleRelease
./gradlew --no-daemon :app:testDebugUnitTest :bilivdl-ui:testDebugUnitTest
```

The native MP4 inspector test can be run with:

```sh
g++ -std=c++17 -Wall -Wextra -Werror \
  -Iapp/src/main/cpp \
  app/src/main/cpp/mp4_inspector.cpp \
  app/src/test/cpp/mp4_inspector_test.cpp \
  -o /tmp/mp4_inspector_test
/tmp/mp4_inspector_test
```

A change to segmented transfer should include local HTTP-server tests for success, partial response, retry, cancellation/resume, and invalid validators where applicable. A UI change should include a test or a reproducible manual verification note for loading, empty, error, and populated states.

## Pull requests

- Explain the user problem and the behavior that changes.
- List the exact modules and screens affected.
- Include test commands and their results. Do not say a feature is verified on-device unless it was tested on a physical device.
- For visible UI changes, attach before/after screenshots from the same device size and state.
- Call out migrations, package ID changes, signing requirements, API/permission changes, and any known limitations.
- Keep unrelated formatting and generated-file churn out of the diff.

## Code conventions

- Prefer suspend functions and structured coroutine scopes over runBlocking in UI code.
- Keep network policy and response parsing outside Activities and Fragments.
- Use shared strings, dimensions, colors, and drawable/vector assets rather than inline literals or emoji glyphs.
- Do not log Cookie headers, access tokens, QR login payloads, or private user data.
- Preserve the project's GPL-3.0-only licensing and upstream notices when adapting code.
