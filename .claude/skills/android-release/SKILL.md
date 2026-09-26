---
name: android-release
description: "Untangle Android 스토어 배포 절차 — release 브랜치를 버전 정본으로 삼아 versionCode 를 올리고, release PR 을 만들고, 머지된 release 커밋을 서명 AAB 로 빌드해 Play 에 초안으로 올린다. '배포', '릴리즈', '스토어 올려', 'Play 업로드', '버전 올려', 'release 브랜치', 'versionCode' 요청 시 사용. 경계: 심사 제출(검토를 위해 전송)은 하지 않는다 — 사람이 Play 콘솔에서 누른다. iOS 는 Xcode Cloud(release 브랜치 트리거) 소관이라 이 스킬 밖이다."
---

# Android Release — release 브랜치가 정본인 배포

## 0. 원칙 (먼저 읽어라)

1. **버전 정본 = `origin/release` 의 `app/build.gradle.kts`.** 스토어를 보고 버전을 정하지 않는다. 다음 versionCode 는 항상 `release 값 + 1`.
2. **스토어로 가는 길은 하나뿐**: `release` 에 머지된 커밋을 이 스킬 B 단계로 빌드·업로드. 로컬에서 Play 콘솔에 AAB 를 직접 올리거나, release 를 거치지 않은 커밋을 올리면 정본이 깨진다(2026-09 에 versionCode 7~10 이 전부 release 를 우회해 release 가 6 에 멈춰 있었다).
3. **versionCode 는 한 번 소비되면 끝**이다. **commit 이 아니라 업로드 순간** 소비된다 — edit 를 commit 하지 않고 폐기해도 그 번호는 "이미 사용됨"이다(2026-09-26 의 11: API 업로드 후 commit 400 → edit 폐기 → 콘솔 업로드가 "11 버전 코드는 이미 사용되었습니다"). 초안에서 빼거나 교체해도 재사용 불가(2026-09-19 의 8). 그리고 이렇게 소비된 번호는 `play.mjs status/check` 의 번들 목록에 **보이지 않는다** — check 통과가 미사용을 보장하지 않는다. versionName 은 자유 문자열 — iOS 마케팅 버전과 같게 사람이 정한다.
4. **빌드하는 코드와 버전은 같은 커밋**이어야 한다. B 단계는 `origin/release` HEAD 를 그대로 빌드하고 파일을 고치지 않는다.
5. **심사 제출은 사람**이 한다. 이 스킬은 트랙에 `draft` 까지만 만든다.
6. 머지는 사람이 한다 — release PR 머지가 곧 배포 승인이다. **머지를 물을 때는 반드시 마케팅 버전(versionName)과 릴리즈 버전(versionCode)을 현재 release 대비로 먼저 보여준다**(A6 형식).

## A. 준비 — main → release PR

```bash
git fetch origin
S=.claude/skills/android-release/scripts
read -r CODE NAME < <($S/version.sh origin/release); echo "release 정본: $CODE ($NAME) → 다음 $((CODE+1))"
```

1. **versionName 결정**: 사용자에게 받는다(iOS 마케팅 버전과 정렬). 안 주면 현재 값 유지 여부를 묻는다.
2. **작업 트리 분리** — 본 체크아웃에 사용자 미커밋 파일이 흔하므로 워크트리에서 한다:
   ```bash
   NEW=$((CODE+1)); W=../Untangle-release-$NEW
   # 브랜치 이름은 release-prep/ — `release/…` 는 `release` 브랜치와 ref 이름이 충돌해 만들 수 없다
   git worktree add -b release-prep/$NAME-$NEW "$W" origin/main && cp local.properties "$W"/ && cd "$W"
   .claude/skills/android-release/scripts/bump.sh $NEW <versionName>
   git commit -am "chore(release): <versionName> ($NEW)으로 올린다"
   ```
   `bump.sh` 는 `release + 1` 이 아니면 거부한다.
3. **검증** (전부 통과해야 PR):
   ```bash
   ./gradlew testDevDebugUnitTest :app:bundleProdRelease
   ```
   **기동 스모크 — 건너뛰지 마라.** 2026-09-26 의 10 (2.2.5) 은 유닛 테스트 전부 green 인데 `UntangleApplication` 의 `lateinit var taskSync` 에 `@Inject` 가 빠져 **앱이 켜지자마자 죽었다**(Play 사전 출시 보고서가 "16KB 페이지 크기" 경고로 잡음). 유닛 테스트는 Application 을 띄우지 않는다.
   ```bash
   adb devices   # 기기/에뮬레이터가 있으면:
   ./gradlew :app:connectedDevDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.untangle.app.ApplicationStartupTest
   ```
   기기가 없으면 PR 본문에 "기동 스모크 미실행"을 적고, B6 의 사전 출시 보고서 확인을 필수로 표시한다.
4. **권한 변화**:
   ```bash
   .claude/skills/android-release/scripts/permission-diff.sh origin/release HEAD   # exit 2 = 새 권한 있음
   ```
   새 권한이 있으면 Play 앱 콘텐츠 선언이 필요하다. 포그라운드 서비스는 **동영상 링크까지 필수**라 사람이 미리 준비해야 한다 — PR 본문 맨 위에 적는다.
5. **출시 노트** `docs/release/notes/<versionCode>.ko-KR.txt` (≤ 500자). 근거는 `git log origin/release..HEAD --no-merges --format=%s | grep -E '^(feat|fix)'`. 형식: `[섹션]` + `• ` 불릿 + "~해요" 종결. 사용자 눈에 보이는 이름(버튼·위젯 이름)은 `strings.xml` 에서 확인해 그대로 쓴다. 초안은 사용자에게 확인받는다. 노트 파일도 같은 커밋 흐름에 넣는다.
6. **PR + 머지 요청** — 버전 표를 먼저 만든다:
   ```bash
   SUMMARY=$(.claude/skills/android-release/scripts/merge-summary.sh HEAD)   # exit 1 = 릴리즈 버전 규칙 위반 → 멈춘다
   git push -u origin HEAD
   gh pr create --base release --title "release: <versionName> ($NEW)" \
     --body "$(printf '## 버전\n%s\n\n## 포함 PR\n…\n## 권한 변화\n…\n## 기동 스모크\n…\n## 출시 노트\n…' "$SUMMARY")"
   ```
   PR 본문 **맨 위는 항상 버전 표**다. 그리고 여기서 멈추고 사람에게 머지를 묻는다. **머지 요청 메시지는 이 형식으로 시작한다** — 버전 표를 빼거나 문장 속에 섞지 않는다:
   ```
   release PR #<번호> 을 머지할까요?

   | | 현재 release | 이번 PR |
   |---|---|---|
   | 마케팅 버전 (versionName) | 2.2.5 | **2.2.6** |
   | 릴리즈 버전 (versionCode) | 11 | **12** |
   | iOS release 마케팅 버전 | 2.2.6 | 정렬됨 |

   - 포함: <사용자에게 보이는 변경 2~4줄>
   - 권한 변화: <없음 | 새 권한과 필요한 Play 선언>
   - 기동 스모크: <통과 | 미실행(기기 없음)>
   ```
   (`merge-summary.sh` 출력을 그대로 붙인다. 바뀌지 않은 값은 "(유지)", iOS 와 마케팅 버전이 다르면 "⚠️ 다름" — 의도한 차이인지 같이 묻는다.)

## B. 배포 — release 머지 후

```bash
git fetch origin
S=.claude/skills/android-release/scripts
read -r CODE NAME < <($S/version.sh origin/release)
W=../Untangle-publish-$CODE
git worktree add --detach "$W" origin/release && cp local.properties "$W"/ && cd "$W"
```

1. **정본 확인**: `git log -1 origin/release` 가 방금 머지한 release PR 인지, `$CODE`/`$NAME` 이 PR 제목과 같은지.
2. **이미 올린 번호인지 — 태그**: `git tag -l 'android/v*'` 에 `android/v$NAME-$CODE` 가 있으면 이미 배포됐다. 멈춘다.
3. **우회 탐지 가드(읽기 전용)**: `node $S/play.mjs check --version-code $CODE`
   정본은 브랜치이고, 이 검사는 누가 release 를 우회해 번호를 소비했는지만 잡는다. exit 3 이면 멈추고 사람에게 보고한다.
4. **빌드** — release HEAD 그대로, 파일 수정 금지:
   ```bash
   ./gradlew :app:bundleProdRelease
   ```
5. **업로드** — 먼저 Play 콘솔 > **게시 개요**를 연다.
   - **이 앱의 API commit 은 자동으로 검토에 제출된다**(끌 수 없음, 2026-09-26 실측). 그래서 **production 은 API 로 올리지 않는다** — `play.mjs` 가 `--submit-for-review yes` 없이는 거부한다.
   - 게시 개요에 **미제출 변경사항이 있으면 API commit 이 그것까지 제출할 수 있다** → 그때는 internal 도 API 로 올리지 말고 전부 콘솔로 한다.
   - **기본 경로 (콘솔)**: 테스트 및 출시 > 프로덕션 > (기존 초안이 있으면 "버전 수정", 없으면 "새 버전 만들기") > **업로드**로 `app/build/outputs/bundle/prodRelease/app-prod-release.aab` 선택 → 교체할 옛 번들은 "app bundle 삭제" → 출시명 `$CODE ($NAME)` · 노트 `<ko-KR>…</ko-KR>` 전체 문자열 → **임시보관함에 저장**. 이 단계는 사람이 파일을 드래그하는 것이 가장 확실하다. 브라우저 자동화로 할 때 **Aside 류 에이전트의 filechooser/setInputFiles 는 브라우저에 0바이트·읽기 불가 파일을 넘긴다**(2026-09-26 실측: 1KB~13MB 모두, tmp/artifacts 모두) → Play 는 원인 없는 "업로드하는 중에 오류"만 띄운다. 우회: 페이지 JS 에서 base64 청크로 `File` 을 만들어 `DataTransfer` 로 `input[type=file][accept*=aab]` 에 넣고 `change` 를 발생시킨다.
   - **게시 개요가 비어 있을 때만** internal 초안을 API 로:
     ```bash
     node $S/play.mjs upload --aab app/build/outputs/bundle/prodRelease/app-prod-release.aab \
       --version-code $CODE --version-name $NAME --notes docs/release/notes/$CODE.ko-KR.txt --tracks internal
     ```
     스크립트가 업로드 응답의 versionCode 를 기대값과 대조한다. 업로드가 끝났다면 이후 실패로 edit 를 폐기해도 **번호는 소비된다**(원칙 3). 이미 올린 번호를 다른 트랙에 붙일 땐 `--skip-upload yes`, 트랙의 옛 릴리스를 걷을 땐 `--drop-codes <code>`.
6. **사람에게 넘길 확인 목록**:
   - Play 콘솔 > 게시 개요 > "발견된 문제" / 사전 출시 보고서 — **비정상 종료 경고를 "무시하고 계속하기" 하지 말 것**.
   - 앱 콘텐츠 선언(A4 에서 나온 것).
   - "검토를 위해 전송"은 사람이 누른다.
7. **기록**:
   ```bash
   git tag android/v$NAME-$CODE origin/release && git push origin android/v$NAME-$CODE
   gh pr create --base main --head release --title "chore: release $NAME ($CODE) 버전을 main 에 반영"
   ```
   main 의 `build.gradle.kts` 도 release 와 같아야 다음 A 단계 워크트리에서 혼동이 없다.
8. 워크트리 정리: `git worktree remove "$W"`.

## 실패·재시도 규칙

| 상황 | 번호 | 조치 |
|---|---|---|
| 빌드/테스트 실패, 업로드 전 | 미소비 | 고쳐서 같은 번호로 재시도 (release 에 수정 PR) |
| 업로드 응답 versionCode 불일치 | 업로드된 그 번호는 **소비** | 빌드한 커밋 확인, 소비된 번호면 `+1` 새 release PR |
| 업로드 후 트랙 설정·commit 실패 (edit 폐기) | **소비** (라이브러리에 안 보임) | `+1` 새 release PR |
| 업로드 edit 가 commit 됨, 이후 문제 발견 (예: 기동 크래시) | **소비** | 수정 → A 단계부터 `+1` 로 새 release PR. 문제 번호는 제출하지 않는다 |
| production commit 403 | internal 에서 이미 소비 | 콘솔에서 라이브러리 추가(B5) |

소비 여부: `play.mjs status` 의 "업로드된 번들" 목록에 있으면 확실히 소비다. **없어도 미사용이라는 보장은 없다** — 폐기된 edit 에 업로드된 번호는 목록에 안 나오고, 콘솔 업로드 시 "이미 사용되었습니다"로만 드러난다.

## 초기 정렬 기록 (2026-09-26, 다시 할 일 아님)

`origin/release` 는 9/7 의 versionCode 6 에 멈춰 있었고, 7~10 은 release 를 우회해 올라갔다. 실제로 업로드된 10 (2.2.5) 의 커밋 `a6357670` 을 release 에 머지해 "release = 스토어에 올라간 것"으로 맞췄다. 10 은 기동 크래시 빌드라 **제출하지 않는다** — 수정(`00ceebf0`)은 11 로 나간다. 이후는 `bump.sh` 규칙(release + 1) 그대로다.

## 자격증명·권한

- 서명: `local.properties` 의 `UNTANGLE_UPLOAD_STORE_FILE/…PASSWORD/…KEY_ALIAS/…KEY_PASSWORD`. 워크트리에 복사해야 한다(gitignore).
- Play API: 서비스 계정 `play-publisher@untangle-a5c8e.iam.gserviceaccount.com`, 키 `~/.playconsole/play-publisher-sa.json`(`PLAY_SA_JSON` 으로 변경 가능). 2026-09-26 에 프로덕션 출시 권한까지 받았다(정책 선언·딥 링크 관리 동반). 다만 API commit 이 곧 검토 제출이라 production 은 B5 대로 콘솔을 기본으로 한다.
- 키 파일은 절대 커밋하지 않는다.

## 트러블슈팅

- **`git pull` 이 미추적 파일 때문에 거부**: 본 체크아웃을 건드리지 말고 워크트리로 진행.
- **Room KSP 에서 `libsqlitejdbc ... library load disallowed by system policy`**: 샌드박스형 에이전트 셸에서만 난다(생성 파일이 quarantine 되고 syspolicyd 가 평가 실패). 일반 터미널에서 돌리면 안 난다. 불가피하면 sqlite-jdbc jar 의 `org/sqlite/native/Mac/aarch64/libsqlitejdbc.jnilib` 를 꺼내 `xattr -c` 후 `JAVA_TOOL_OPTIONS="-Dorg.sqlite.lib.path=<dir> -Dorg.sqlite.lib.name=libsqlitejdbc.jnilib"` 로 지정하고, "already loaded in another classloader" 가 나면 KSP 태스크를 하나씩 따로 돌린 뒤 전체 빌드한다.
- **Play 검토 미리보기에서 "포그라운드 서비스 권한을 사용하는지 알려 주셔야 합니다"**: 앱 콘텐츠 선언 누락. A4 를 건너뛴 것이다.
