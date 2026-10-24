#!/usr/bin/env bash
set -euo pipefail

if [[ $# -gt 1 || ( $# -eq 1 && "$1" != "--check-only" ) ]]; then
  echo "Usage: bash .codex/cloud/setup.sh [--check-only]" >&2
  exit 2
fi
cloud_android_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd -P)"
cd "$cloud_android_root"
for cloud_tool in git bash rg python3 java; do
  command -v "$cloud_tool" >/dev/null || { echo "Missing tool: $cloud_tool" >&2; exit 1; }
done
python3 -B - <<'PY'
import os
from pathlib import Path
import platform
import sys

if sys.version_info < (3, 11):
    sys.exit('Python 3.11+ is required')
candidates = []
local = Path('local.properties')
if local.is_file():
    for line in local.read_text().splitlines():
        if line.strip().startswith('sdk.dir='):
            candidates.append(line.split('=', 1)[1].strip().replace('\\ ', ' '))
for name in ('ANDROID_HOME', 'ANDROID_SDK_ROOT'):
    if os.environ.get(name):
        candidates.append(os.environ[name])
if platform.system() == 'Darwin':
    candidates.append(str(Path.home() / 'Library/Android/sdk'))
for candidate in candidates:
    sdk = Path(candidate).expanduser()
    if any((sdk / 'platforms' / name / 'android.jar').is_file() for name in ('android-37.0', 'android-37')) and (sdk / 'build-tools/36.0.0').is_dir():
        print(f'Android SDK: {sdk}')
        break
else:
    sys.exit('Android SDK 37 and Build Tools 36.0.0 are required; configure sdk.dir or ANDROID_HOME')
PY
python3 -B scripts/sync-codex-harness.py --check
java -version
if [[ "${1:-}" != "--check-only" ]]; then
  ./gradlew --version
fi
echo "Environment checks complete; app builds and tests have not run."
