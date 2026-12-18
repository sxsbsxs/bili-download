#!/usr/bin/env bash
set -Eeuo pipefail
PACKAGE="com.sxsbsxs.bilidl"
COMPONENT="com.example.bilidl"
OUTPUT="/tmp/bilidl-native-audit"
APK="$1"
VIDEO="$2"
AUDIO="$3"
mkdir -p "$OUTPUT"
: > "$OUTPUT/results.tsv"
test -s "$APK" || { echo "Missing debug APK: $APK" >&2; exit 2; }
test -s "$VIDEO" || { echo "Missing video fixture: $VIDEO" >&2; exit 2; }
test -s "$AUDIO" || { echo "Missing audio fixture: $AUDIO" >&2; exit 2; }
adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb install -r "$APK" > "$OUTPUT/install.txt" 2>&1
adb shell pm grant "$PACKAGE" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
adb push "$VIDEO" /data/local/tmp/BiliDlAudit.mp4 >/dev/null
adb push "$AUDIO" /data/local/tmp/BiliDlAudit.m4a >/dev/null
adb shell run-as "$PACKAGE" mkdir -p files
adb shell run-as "$PACKAGE" cp /data/local/tmp/BiliDlAudit.mp4 files/BiliDlAudit.mp4
adb shell run-as "$PACKAGE" cp /data/local/tmp/BiliDlAudit.m4a files/BiliDlAudit.m4a
VIDEO_URI="file:///data/user/0/$PACKAGE/files/BiliDlAudit.mp4"
AUDIO_URI="file:///data/user/0/$PACKAGE/files/BiliDlAudit.m4a"

capture_current() {
  local name="$1" expected="$2" delay="$3" focus="" state="not-confirmed"
  sleep "$delay"
  adb exec-out screencap -p > "$OUTPUT/$name.png"
  adb shell uiautomator dump "/sdcard/bilidl-$name.xml" >/dev/null 2>&1 || true
  adb pull "/sdcard/bilidl-$name.xml" "$OUTPUT/$name.xml" >/dev/null 2>&1 || true
  focus="$(adb shell dumpsys activity activities 2>/dev/null | grep -E 'mResumedActivity|topResumedActivity' | tail -1 | tr -d '\r' || true)"
  if [[ -n "$focus" && "$focus" == *"$expected"* ]]; then state="visible"; fi
  printf '%s\t%s\t%s\n' "$name" "$state" "$focus" >> "$OUTPUT/results.tsv"
  echo "CAPTURE $name [$state] $focus"
}
launch_activity() {
  local name="$1" activity="$2" delay="$3"
  shift 3
  adb shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
  adb shell am start -W -n "$PACKAGE/$COMPONENT.$activity" "$@" > "$OUTPUT/$name.launch.txt" 2>&1 || true
  capture_current "$name" "$activity" "$delay"
}
tap_text() {
  local phrase="$1" xml="$OUTPUT/.tap-tree.xml" point=""
  adb shell uiautomator dump /sdcard/bilidl-tap.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/bilidl-tap.xml "$xml" >/dev/null 2>&1 || return 1
  point="$(python3 - "$xml" "$phrase" <<'PY'
import re,sys,xml.etree.ElementTree as ET
root=ET.parse(sys.argv[1]).getroot()
needle=sys.argv[2].lower()
matches=[]
for node in root.iter('node'):
    value=' '.join(node.attrib.get(k,'') for k in ('text','content-desc','hintText'))
    match=re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]',node.attrib.get('bounds',''))
    if needle in value.lower() and match:
        x1,y1,x2,y2=map(int,match.groups())
        matches.append(((x1+x2)//2,(y1+y2)//2))
if matches:
    print(matches[-1][0],matches[-1][1])
PY
)"
  if [[ -z "$point" ]]; then
    echo "TEXT_NOT_FOUND $phrase" >> "$OUTPUT/tap-misses.txt"
    return 1
  fi
  adb shell input tap $point
  sleep 1
  return 0
}

# Main WebView shell: first launch and all three bottom tabs.
adb shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
adb shell am start -W -n "$PACKAGE/$COMPONENT.MainActivity" > "$OUTPUT/00-first-launch.start.txt" 2>&1 || true
capture_current "00-first-launch" "MainActivity" 5
launch_activity "01-main-home" "MainActivity" 4
if tap_text "搜索"; then capture_current "02-main-search" "MainActivity" 2; fi
if tap_text "返回"; then :; fi
if tap_text "下载"; then capture_current "03-main-downloads" "MainActivity" 3; fi
if tap_text "我的"; then capture_current "04-main-profile" "MainActivity" 3; fi

# Standalone Activities.
launch_activity "05-bilibili-web-login" "BiliWebLoginActivity" 8
launch_activity "06-native-search" "SearchActivity" 3
if tap_text "搜索视频"; then
  adb shell input text "BiliDl"
  adb shell input keyevent 66
  capture_current "07-native-search-results" "SearchActivity" 8
fi
launch_activity "08-account-center" "AccountCenterActivity" 6
if tap_text "投稿"; then capture_current "09-account-publish" "AccountCenterActivity" 4; fi
if tap_text "收藏"; then capture_current "10-account-favorites" "AccountCenterActivity" 4; fi
launch_activity "11-personal-space-webview" "WebSpaceActivity" 6
launch_activity "12-bangumi-detail" "BangumiDetailActivity" 7 \
  --el "com.example.bilidl.extra.BANGUMI_SEASON_ID" 123456 \
  --el "com.example.bilidl.extra.BANGUMI_EP_ID" 1234567 \
  --es "com.example.bilidl.extra.BANGUMI_TITLE" "BiliDl 测试番剧"

# Native Media3 video and audio players, portrait and landscape.
launch_activity "13-local-video-player-portrait" "LocalPlaybackActivity" 5 \
  --es "com.example.bilidl.extra.PLAYER_URI" "$VIDEO_URI" \
  --es "com.example.bilidl.extra.PLAYER_TITLE" "BiliDl Audit Video.mp4" \
  --es "com.example.bilidl.extra.PLAYER_MIME" "video/mp4"
adb shell cmd window set-user-rotation lock 1 >/dev/null 2>&1 || {
  adb shell settings put system accelerometer_rotation 0
  adb shell settings put system user_rotation 1
}
launch_activity "14-local-video-player-landscape" "LocalPlaybackActivity" 5 \
  --es "com.example.bilidl.extra.PLAYER_URI" "$VIDEO_URI" \
  --es "com.example.bilidl.extra.PLAYER_TITLE" "BiliDl Audit Video.mp4" \
  --es "com.example.bilidl.extra.PLAYER_MIME" "video/mp4"
adb shell cmd window set-user-rotation lock 0 >/dev/null 2>&1 || adb shell settings put system user_rotation 0
launch_activity "15-local-audio-player" "LocalPlaybackActivity" 5 \
  --es "com.example.bilidl.extra.PLAYER_URI" "$AUDIO_URI" \
  --es "com.example.bilidl.extra.PLAYER_TITLE" "BiliDl Audit Audio.m4a" \
  --es "com.example.bilidl.extra.PLAYER_MIME" "audio/mp4"

# Local file tools, conversion, and local resource center.
launch_activity "16-media-information" "MediaInfoActivity" 5 \
  --es "com.example.bilidl.extra.MEDIA_INFO_URI" "$VIDEO_URI" \
  --es "com.example.bilidl.extra.MEDIA_INFO_TITLE" "BiliDl Audit Video.mp4" \
  --es "com.example.bilidl.extra.MEDIA_INFO_MIME" "video/mp4"
launch_activity "17-media-conversion" "MediaConversionActivity" 3 \
  --es "com.example.bilidl.extra.CONVERT_URI" "$VIDEO_URI" \
  --es "com.example.bilidl.extra.CONVERT_TITLE" "BiliDl Audit Video.mp4" \
  --es "com.example.bilidl.extra.CONVERT_MIME" "video/mp4"
if tap_text "MP4"; then capture_current "18-media-conversion-document-picker" "DocumentsUI" 3; fi
launch_activity "19-local-resource-center" "LocalResourceCenterActivity" 4

# Android share sheet.
adb shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
adb shell am start -W -a android.intent.action.SEND -t video/mp4 \
  --eu android.intent.extra.STREAM "$VIDEO_URI" --grant-read-uri-permission \
  > "$OUTPUT/20-system-share-sheet.start.txt" 2>&1 || true
capture_current "20-system-share-sheet" "ResolverActivity" 4

# Incoming share link and Bilibili video URL.
adb shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
adb shell am start -W -n "$PACKAGE/$COMPONENT.MainActivity" -a android.intent.action.SEND \
  --es android.intent.extra.TEXT "https://www.bilibili.com/video/BV1xx411c7mD" -t text/plain \
  > "$OUTPUT/21-incoming-share-link.start.txt" 2>&1 || true
capture_current "21-incoming-share-link" "MainActivity" 8
adb shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
adb shell am start -W -n "$PACKAGE/$COMPONENT.MainActivity" -a android.intent.action.VIEW \
  -d "https://www.bilibili.com/video/BV1xx411c7mD" \
  > "$OUTPUT/22-incoming-video-url.start.txt" 2>&1 || true
capture_current "22-incoming-video-url" "MainActivity" 10

python3 - "$OUTPUT" <<'PY'
import json,os,sys
out=sys.argv[1]
rows=[]
with open(os.path.join(out,'results.tsv'),encoding='utf-8') as source:
    for line in source:
        parts=line.rstrip('\n').split('\t',2)
        rows.append({'screen':parts[0],'status':parts[1],'foreground':parts[2] if len(parts)>2 else ''})
shots=sorted(x for x in os.listdir(out) if x.endswith('.png'))
report={'package':'com.sxsbsxs.bilidl','emulator':'Android API 35 / x86_64 / Pixel 2 profile',
        'screenshotCount':len(shots),'screenshots':shots,'launches':rows}
with open(os.path.join(out,'native-coverage.json'),'w',encoding='utf-8') as f:
    json.dump(report,f,ensure_ascii=False,indent=2)
with open(os.path.join(out,'native-coverage.md'),'w',encoding='utf-8') as f:
    f.write('# BiliDl Android native UI audit\n\n')
    f.write('- Emulator: Android API 35, x86_64, Pixel 2 profile\n')
    f.write('- Captured PNGs: %d\n\n' % len(shots))
    f.write('| Screen | Foreground check | Activity |\n|---|---|---|\n')
    for row in rows:
        f.write('| %s | %s | %s |\n' % (
            row['screen'],row['status'],row['foreground'].replace('|','/')))
    f.write('\nScreenshots and uiautomator XML are from the installed debug APK. Foreground mismatches are not counted as successful Activity launches.\n')
PY
cat "$OUTPUT/native-coverage.md"
