#!/usr/bin/env bash
set -euo pipefail

# Usage: ./scripts/release.sh <version> "<changelog_summary>"
# Example: ./scripts/release.sh 1.0.1 "Added offline episode notes sync and calendar polish"

if [ $# -lt 2 ]; then
  echo "Usage: $0 <version> \"<summary>\""
  exit 1
fi

VERSION="$1"
SUMMARY="$2"
DATE=$(date -u +%Y-%m-%d)
APK_NAME="ANI_LS-v${VERSION}-stable.apk"

# Bump versionCode and versionName in app/build.gradle.kts
CURRENT_CODE=$(grep -E 'versionCode\s*=' app/build.gradle.kts | head -n1 | grep -oE '[0-9]+')
NEXT_CODE=$((CURRENT_CODE + 1))

sed -i "s/versionCode = ${CURRENT_CODE}/versionCode = ${NEXT_CODE}/" app/build.gradle.kts
sed -i "s/versionName = \"[^\"]*\"/versionName = \"${VERSION}\"/" app/build.gradle.kts

# Compile & archive APK without removing older APKs in apk/
./gradlew :app:testDebugUnitTest :app:archiveStableApk
SHA256=$(sha256sum "apk/${APK_NAME}" | awk '{print $1}')
SIZE_HUMAN=$(du -h "apk/${APK_NAME}" | awk '{print $1}')

# Prepend new release entry to CHANGELOG.md automatically
TMP_CHANGELOG=$(mktemp)
cat > "$TMP_CHANGELOG" <<EOF
## [${VERSION}] — ${DATE} \`[STABLE]\`
**Artifact:** \`apk/${APK_NAME}\` (\`versionCode: ${NEXT_CODE}\`, \`${SIZE_HUMAN}\`, SHA-256: \`${SHA256:0:12}...\`)

### Changed
- ${SUMMARY}

---

EOF

# Insert right after the top header block in CHANGELOG.md
python3 - "$VERSION" "$DATE" "$APK_NAME" "$NEXT_CODE" "$SIZE_HUMAN" "$SHA256" "$SUMMARY" <<'PY'
import sys
ver, date, apk, code, size, sha, summary = sys.argv[1:]
with open("CHANGELOG.md", "r", encoding="utf-8") as f:
    content = f.read()
marker = "---\n\n"
entry = (
    f"## [{ver}] — {date} `[STABLE]`\n"
    f"**Artifact:** `apk/{apk}` (`versionCode: {code}`, `{size}`, SHA-256: `{sha}`)\n\n"
    f"### Changes\n"
    f"- {summary}\n\n"
    f"---\n\n"
)
if marker in content:
    head, tail = content.split(marker, 1)
    tail = tail.replace("`[STABLE]`", "`[ARCHIVED]`")
    updated = head + marker + entry + tail
else:
    content = content.replace("`[STABLE]`", "`[ARCHIVED]`")
    updated = content + "\n" + entry
with open("CHANGELOG.md", "w", encoding="utf-8") as f:
    f.write(updated)
PY
rm -f "$TMP_CHANGELOG"

echo "Built apk/${APK_NAME} (${SIZE_HUMAN}) and updated CHANGELOG.md"
