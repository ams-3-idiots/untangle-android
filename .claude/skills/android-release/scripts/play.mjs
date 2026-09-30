#!/usr/bin/env node
// play.mjs — Google Play Developer API (Edits) 로 상태 조회·AAB 업로드·트랙 초안 설정. 외부 의존 없음(Node 18+).
//
//   node play.mjs status
//   node play.mjs check  --version-code 11
//   node play.mjs upload --aab <path> --version-code 11 --version-name 2.2.5 \
//                        --notes docs/release/notes/11.ko-KR.txt --tracks internal,production \
//                        [--status draft|completed] [--drop-codes 10] [--skip-upload yes]
//   --skip-upload: 이미 라이브러리에 있는 versionCode 를 다른 트랙에 붙일 때(트랙마다 status 가 다를 때 두 번째 호출).
//
// 자격증명: PLAY_SA_JSON (기본 ~/.playconsole/play-publisher-sa.json). 저장소에 두지 않는다.
// ⚠️ 이 앱에서 API commit 은 **자동으로 검토에 제출된다**(2026-09-26 실측: changesNotSentForReview 를 붙이면
//    400 "Changes are sent for review automatically. The query parameter changesNotSentForReview must not be set").
//    관리형 게시가 켜져 있어 검토 통과 뒤에도 사람이 '게시'를 눌러야 나가지만, "검토 제출은 사람이" 원칙과 충돌한다.
//    그래서 production 트랙은 --submit-for-review yes 없이는 거부한다. 콘솔에 미제출 변경사항(게시 개요)이 있으면
//    어떤 트랙이든 API commit 이 그것까지 함께 제출할 수 있으니 먼저 게시 개요를 확인하라.
// --status 기본 draft. completed(= 전체 출시)는 관리형 게시가 켜져 있을 때만 쓴다 — 검토·게시 전까지 사용자에게 안 나간다.
// --drop-codes: 트랙에 남아 있는 해당 versionCode 의 릴리스(초안·대기 중 포함)를 걷어낸다. 크래시 빌드를 교체할 때 쓴다.
//
// ⚠️ 권한 경계는 PUT 이 아니라 commit 에서 걸린다: 서비스 계정에 프로덕션 권한이 없으면
//    tracks/production PUT 은 200 을 돌려주고 commit 이 403 이 된다. PUT 성공을 권한 확인으로 읽지 마라.
import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const PKG = 'untangle.ai.kr';
const API = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PKG}`;
const UPLOAD_API = `https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/${PKG}`;
const NOTES_LIMIT = 500;

const [cmd, ...rest] = process.argv.slice(2);
const args = {};
for (let i = 0; i < rest.length; i += 2) args[rest[i].replace(/^--/, '')] = rest[i + 1];

const die = (msg, code = 1) => { console.error(`✗ ${msg}`); process.exit(code); };

async function token() {
  const saPath = process.env.PLAY_SA_JSON || path.join(os.homedir(), '.playconsole/play-publisher-sa.json');
  if (!fs.existsSync(saPath)) die(`서비스 계정 키가 없다: ${saPath} (PLAY_SA_JSON 으로 지정)`);
  const sa = JSON.parse(fs.readFileSync(saPath, 'utf8'));
  const b64 = (o) => Buffer.from(JSON.stringify(o)).toString('base64url');
  const now = Math.floor(Date.now() / 1000);
  const unsigned = `${b64({ alg: 'RS256', typ: 'JWT' })}.${b64({
    iss: sa.client_email, scope: 'https://www.googleapis.com/auth/androidpublisher',
    aud: 'https://oauth2.googleapis.com/token', iat: now, exp: now + 3000,
  })}`;
  const sig = crypto.sign('sha256', Buffer.from(unsigned), sa.private_key).toString('base64url');
  const r = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST', headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: `grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer&assertion=${unsigned}.${sig}`,
  });
  const j = await r.json();
  if (!j.access_token) die(`토큰 발급 실패: ${JSON.stringify(j)}`);
  return j.access_token;
}

const TOKEN = await token();
const H = { Authorization: `Bearer ${TOKEN}` };
async function call(method, url, body, headers = {}) {
  const r = await fetch(url, { method, headers: { ...H, ...headers }, body });
  const text = await r.text();
  let json; try { json = text ? JSON.parse(text) : {}; } catch { json = { raw: text }; }
  return { status: r.status, json };
}
const openEdit = async () => {
  const { status, json } = await call('POST', `${API}/edits`);
  if (!json.id) die(`edit 생성 실패 HTTP ${status}: ${JSON.stringify(json)}`);
  return json.id;
};
const discard = (id) => call('DELETE', `${API}/edits/${id}`);

async function snapshot() {
  const id = await openEdit();
  const bundles = (await call('GET', `${API}/edits/${id}/bundles`)).json.bundles || [];
  const tracks = (await call('GET', `${API}/edits/${id}/tracks`)).json.tracks || [];
  await discard(id);
  return { bundles, tracks };
}

if (cmd === 'status') {
  const { bundles, tracks } = await snapshot();
  console.log(`업로드된 번들 versionCode: ${bundles.map((b) => b.versionCode).sort((a, b) => a - b).join(', ')}`);
  for (const t of tracks) for (const r of t.releases || [])
    console.log(`  ${t.track.padEnd(11)} ${String(r.status).padEnd(10)} ${r.name ?? ''} [${(r.versionCodes || []).join(',')}]`);
} else if (cmd === 'check') {
  // 가드: 정본은 release 브랜치다. 이건 누군가 release 를 우회해 번호를 소비했는지 잡는 용도다.
  const want = Number(args['version-code'] || die('--version-code 필요'));
  const { bundles } = await snapshot();
  const codes = bundles.map((b) => b.versionCode);
  const max = Math.max(0, ...codes);
  // ⚠️ 폐기된 edit 에 업로드된 번호는 이 목록에 안 나오지만 이미 사용된 것으로 취급된다 — 통과가 미사용을 보장하지 않는다.
  if (codes.includes(want)) die(`versionCode ${want} 는 이미 소비됐다(Play 라이브러리에 존재). 재사용 불가 — ${max + 1} 이상으로 새 release PR`, 3);
  if (want <= max) die(`versionCode ${want} ≤ Play 최대 ${max}. release 브랜치가 스토어보다 뒤처져 있다 — 누군가 release 를 우회해 업로드했다`, 3);
  console.log(`✓ versionCode ${want} 사용 가능 (Play 최대 ${max})`);
} else if (cmd === 'upload') {
  const skipUpload = args['skip-upload'] === 'yes';
  const aab = skipUpload ? null : (args.aab || die('--aab 필요'));
  const code = Number(args['version-code'] || die('--version-code 필요'));
  const name = args['version-name'] || die('--version-name 필요');
  const notes = fs.readFileSync(args.notes || die('--notes 필요'), 'utf8').trim();
  const tracks = (args.tracks || 'internal').split(',').map((s) => s.trim()).filter(Boolean);
  const status = args.status || 'draft';
  if (!['draft', 'completed'].includes(status)) die(`--status 는 draft|completed`);
  const drop = (args['drop-codes'] || '').split(',').map((s) => s.trim()).filter(Boolean);
  if (tracks.includes('production') && args['submit-for-review'] !== 'yes')
    die('production commit 은 곧 검토 제출이다 — 사람이 제출하려면 콘솔에서 업로드하라(SKILL.md B5). 의도적으로 제출하려면 --submit-for-review yes');
  if (aab && !fs.existsSync(aab)) die(`AAB 가 없다: ${aab}`);
  if (!notes) die('출시 노트가 비어 있다');
  if ([...notes].length > NOTES_LIMIT) die(`출시 노트 ${[...notes].length}자 — Play 한도 ${NOTES_LIMIT}자`);

  // 1) 업로드는 첫 트랙 edit 에서 한 번만. 이 edit 가 commit 되는 순간 versionCode 가 소비된다.
  let uploaded = false;
  if (skipUpload) {
    const { bundles } = await snapshot();
    if (!bundles.some((b) => b.versionCode === code)) die(`--skip-upload 인데 라이브러리에 versionCode ${code} 가 없다`);
    uploaded = true;
  }
  for (const track of tracks) {
    const id = await openEdit();
    if (!uploaded) {
      console.log(`▶︎ AAB 업로드 (${(fs.statSync(aab).size / 1e6).toFixed(1)}MB)`);
      const up = await call('POST', `${UPLOAD_API}/edits/${id}/bundles?uploadType=media`, fs.readFileSync(aab), { 'content-type': 'application/octet-stream' });
      if (up.status !== 200) { await discard(id); die(`업로드 실패 HTTP ${up.status}: ${JSON.stringify(up.json)}`); }
      if (up.json.versionCode !== code) { await discard(id); die(`AAB 의 versionCode ${up.json.versionCode} ≠ 기대값 ${code} — 다른 커밋을 빌드했다. ⚠️ 업로드된 ${up.json.versionCode} 는 edit 폐기와 무관하게 소비됐다`); }
      console.log(`   versionCode ${up.json.versionCode} 확인 · sha256 ${up.json.sha256.slice(0, 12)}…`);
    }
    const cur = (await call('GET', `${API}/edits/${id}/tracks/${track}`)).json;
    const keep = (cur.releases || []).filter((r) => r.status !== 'draft' && !(r.versionCodes || []).some((c) => drop.includes(String(c))));
    const dropped = (cur.releases || []).filter((r) => !keep.includes(r));
    for (const r of dropped) console.log(`   ${track}: 걷어냄 ${r.name ?? ''} [${(r.versionCodes || []).join(',')}] (${r.status})`);
    if (status === 'completed' && keep.some((r) => r.status === 'completed')) {
      await discard(id); die(`${track} 에 이미 completed 릴리스가 있다 [${keep.filter((r) => r.status === 'completed').map((r) => r.versionCodes).join(',')}] — 교체하려면 --drop-codes 로 명시하라`);
    }
    const release = { name: `${code} (${name})`, versionCodes: [String(code)], status, releaseNotes: [{ language: 'ko-KR', text: notes }] };
    const put = await call('PUT', `${API}/edits/${id}/tracks/${track}`, JSON.stringify({ track, releases: [...keep, release] }), { 'content-type': 'application/json' });
    if (put.status !== 200) { await discard(id); die(`${track} 트랙 설정 실패 HTTP ${put.status}: ${JSON.stringify(put.json)}`); }
    const c = await call('POST', `${API}/edits/${id}:commit`);
    if (c.status !== 200) {
      await discard(id);
      if (c.status === 403) {
        console.error(`✗ ${track}: commit 403 — 서비스 계정에 이 트랙 출시 권한이 없다.`);
        console.error(`  Play 콘솔 > 테스트 및 출시 > ${track === 'production' ? '프로덕션' : track} > 버전 수정 > "라이브러리에서 추가"로 ${code} 를 붙이고 노트를 넣어 임시보관함에 저장하라.`);
        if (!uploaded) process.exit(4);
        continue;
      }
      die(`${track} commit 실패 HTTP ${c.status}: ${JSON.stringify(c.json)}`);
    }
    uploaded = true;
    console.log(`✓ ${track}: ${code} (${name}) ${status} 저장`);
  }
  if (!uploaded) die('어느 트랙에도 반영되지 않았다(번호 미소비)', 4);
} else {
  console.log('사용법: node play.mjs status | check --version-code N | upload --aab P --version-code N --version-name V --notes F [--tracks internal,production]');
  process.exit(cmd ? 1 : 0);
}
