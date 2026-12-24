#!/bin/sh
# Fetches the binary assets that are not stored in git: the Vazirmatn font
# files and the Gradle wrapper jar.
set -eu
cd "$(dirname "$0")/.."

FONT_DIR="app/src/main/res/font"
mkdir -p "$FONT_DIR"
if [ ! -f "$FONT_DIR/vazirmatn_regular.ttf" ]; then
  echo "Downloading Vazirmatn v33.003..."
  TMP="$(mktemp -d)"
  curl -fsSL -o "$TMP/vazirmatn.zip" \
    "https://github.com/rastikerdar/vazirmatn/releases/download/v33.003/vazirmatn-v33.003.zip"
  unzip -q -o "$TMP/vazirmatn.zip" -d "$TMP"
  cp "$TMP/fonts/ttf/Vazirmatn-Regular.ttf" "$FONT_DIR/vazirmatn_regular.ttf"
  cp "$TMP/fonts/ttf/Vazirmatn-Bold.ttf" "$FONT_DIR/vazirmatn_bold.ttf"
  cp "$TMP/fonts/ttf/Vazirmatn-ExtraBold.ttf" "$FONT_DIR/vazirmatn_extrabold.ttf"
  rm -rf "$TMP"
  echo "Fonts installed in $FONT_DIR"
fi

if [ ! -f "gradle/wrapper/gradle-wrapper.jar" ]; then
  if command -v gradle >/dev/null 2>&1; then
    echo "Generating Gradle wrapper..."
    gradle wrapper --gradle-version 8.14.3
  else
    echo "Gradle wrapper jar missing and no gradle on PATH."
    echo "Install Gradle 8.14, then run: gradle wrapper"
    exit 1
  fi
fi
RAW_DIR="app/src/main/res/raw"
mkdir -p "$RAW_DIR"
if [ ! -f "$RAW_DIR/ytdlp" ]; then
  echo "Downloading yt-dlp 2026.12.12..."
  curl -fsSL -o "$RAW_DIR/ytdlp" \
    "https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp"
fi
echo "Assets ready. Build with ./gradlew assembleDebug"
