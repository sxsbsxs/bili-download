#!/usr/bin/env bash
set -euo pipefail

required_files=(
  "LICENSE"
  ".gitignore"
  "gradlew"
  "gradle/wrapper/gradle-wrapper.jar"
  "gradle/wrapper/gradle-wrapper.properties"
  "CONTRIBUTING.md"
  "SECURITY.md"
  "CHANGELOG.md"
  ".github/ISSUE_TEMPLATE/bug_report.yml"
  ".github/ISSUE_TEMPLATE/feature_request.yml"
  ".github/PULL_REQUEST_TEMPLATE.md"
  "app/src/main/java/com/example/bilidl/BiliRepository.kt"
  "app/src/main/java/com/example/bilidl/BiliHttpTransport.kt"
  "app/src/main/java/com/example/bilidl/BiliDownloadEngine.kt"
  "app/src/main/java/com/example/bilidl/SegmentedHttpDownloader.kt"
  "app/src/main/java/com/example/bilidl/common/content/BiliDanmakuProtoParser.kt"
  "app/src/main/cpp/mp4_inspector.cpp"
  "app/src/test/cpp/mp4_inspector_test.cpp"
  "app/src/test/java/com/example/bilidl/SegmentedHttpDownloaderTest.kt"
  "app/src/test/java/com/example/bilidl/BiliHttpTransportTest.kt"
  "app/src/androidTest/java/com/example/bilidl/BiliLivePipelineSmokeTest.kt"
  "bilivdl-ui/src/main/res/values/strings.xml"
  "bilivdl-ui/src/main/res/values-night/colors.xml"
  "bilivdl-ui/src/main/res/values/bools.xml"
  "bilivdl-ui/src/main/res/values-night/bools.xml"
  "docs/ARCHITECTURE.md"
  "docs/FEATURE_MATRIX.md"
)

for path in "${required_files[@]}"; do
  if [[ ! -s "$path" ]]; then
    echo "Required project file missing or empty: $path" >&2
    exit 1
  fi
done

if [[ ! -x gradlew ]]; then
  echo "Gradle Wrapper must be executable." >&2
  exit 1
fi

require_text() {
  local path="$1"
  local expected="$2"
  if ! grep -Fq -- "$expected" "$path"; then
    echo "Expected project invariant missing from $path: $expected" >&2
    exit 1
  fi
}

reject_text() {
  local path="$1"
  local forbidden="$2"
  if grep -Fq -- "$forbidden" "$path"; then
    echo "Forbidden project pattern found in $path: $forbidden" >&2
    exit 1
  fi
}

require_text "LICENSE" "GNU GENERAL PUBLIC LICENSE"
require_text "LICENSE" "Version 3, 29 June 2007"
require_text "app/build.gradle.kts" 'isMinifyEnabled = true'
require_text "app/build.gradle.kts" 'com.squareup.okhttp3:okhttp:4.12.0'
require_text "app/build.gradle.kts" 'ANDROID_KEYSTORE_PATH'
require_text "app/src/main/java/com/example/bilidl/DownloadConcurrencyPolicy.kt" 'const val DEFAULT_INDEX = 7'
require_text "app/src/main/java/com/example/bilidl/DownloadConcurrencyPolicy.kt" 'intArrayOf(1, 2, 3, 5, 8, 16, 32, 64, 128, 256)'
require_text "app/src/main/java/com/example/bilidl/SegmentedHttpDownloader.kt" 'CHUNK_SIZE = 4L * 1024L * 1024L'
require_text "app/src/main/java/com/example/bilidl/SegmentedHttpDownloader.kt" 'BUFFER_SIZE = 64 * 1024'
require_text "app/src/main/java/com/example/bilidl/SegmentedHttpDownloader.kt" 'MAX_RANGE_CONNECTIONS = 256'
require_text "app/src/main/java/com/example/bilidl/AdaptiveRangeConcurrency.kt" 'throttleCooldown = 8'
require_text "app/src/main/java/com/example/bilidl/SegmentedHttpDownloader.kt" 'Close response streams but do not explicitly disconnect'
require_text "app/src/test/java/com/example/bilidl/SegmentedHttpDownloaderTest.kt" 'syncsAllCompletedRangesOnceAfterSuccessfulTransfer'
require_text "app/src/test/java/com/example/bilidl/SegmentedHttpDownloaderTest.kt" 'syncsCompletedRangesAndPersistsCheckpointWhenPaused'
require_text "app/src/test/java/com/example/bilidl/BiliHttpTransportTest.kt" 'followsRedirectsAndReturnsTheFinalResponse'
require_text "app/src/main/java/com/example/bilidl/BiliDurlParser.kt" '.filter(::isValidHttpUrl)'
require_text "bilivdl-ui/src/main/java/com/sxsbsxs/bilivdl/ui/BiliComposeScreens.kt" 'LazyColumn'
require_text "bilivdl-ui/src/main/java/com/sxsbsxs/bilivdl/ui/BiliComposeScreens.kt" 'HomeHeroCard'
require_text "bilivdl-ui/src/main/java/com/sxsbsxs/bilivdl/ui/BiliComposeScreens.kt" 'snapshotFlow'
require_text "bilivdl-ui/src/main/java/com/sxsbsxs/bilivdl/ui/BiliComposeScreens.kt" 'searchMode'
require_text "app/src/main/java/com/example/bilidl/BiliApiErrors.kt" 'CSRF 校验失败'
require_text "app/src/main/java/com/example/bilidl/MainActivity.kt" 'private val downloadsViewModel: DownloadsViewModel by viewModels()'
require_text "app/src/main/java/com/example/bilidl/DownloadsViewModel.kt" 'suspend fun loadTask(taskId: String)'
require_text "bilivdl-ui/src/main/res/layout/fragment_home.xml" '@+id/home_recommendations'
require_text "bilivdl-ui/src/main/res/layout/fragment_home.xml" '@+id/home_search_panel'
require_text "bilivdl-ui/src/main/res/layout/fragment_download.xml" '@string/download_task_list'
require_text "bilivdl-ui/src/main/res/layout/fragment_profile.xml" '@string/profile_default_behavior'
require_text "bilivdl-ui/src/main/res/values/themes.xml" '@bool/window_light_status_bar'
require_text "bilivdl-ui/src/main/res/values-night/bools.xml" '<bool name="window_light_status_bar">false</bool>'
require_text ".github/workflows/android.yml" 'github.event.pull_request.head.ref || github.ref_name'
require_text ".github/workflows/formatting.yml" 'github.event.pull_request.head.ref || github.ref_name'

reject_text "app/build.gradle.kts" 'yt-dlp'
reject_text "app/build.gradle.kts" 'ffmpeg'
reject_text "app/build.gradle.kts" 'aria2'
reject_text "bilivdl-ui/src/main/java/com/sxsbsxs/bilivdl/ui/HomeFragment.kt" 'NestedScrollView'
reject_text "bilivdl-ui/src/main/java/com/sxsbsxs/bilivdl/ui/HomeFragment.kt" 'homeSearchResults'
reject_text "app/src/main/java/com/example/bilidl/SegmentedHttpDownloader.kt" 'disconnect()'
reject_text "bilivdl-ui/src/main/res/layout/fragment_download.xml" 'android:text="下载"'
reject_text "bilivdl-ui/src/main/res/layout/fragment_profile.xml" 'android:text="设置"'
reject_text "app/src/main/java/com/example/bilidl/MainActivity.kt" 'runBlocking'
reject_text "app/src/main/java/com/example/bilidl/BiliDownloadWorker.kt" 'runBlocking'

if [[ -e "app/src/test/java/com/example/bilivdl/SegmentedHttpDownloaderTest.kt" ]]; then
  echo "Duplicate segmented downloader test source still exists." >&2
  exit 1
fi

echo "Repository contracts, downloader invariants, and UI list architecture passed."
