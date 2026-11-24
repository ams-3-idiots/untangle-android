/**
 * Untangle 계정 삭제 요청 폼 생성 스크립트 (Google Apps Script)
 *
 * 목적
 *   Google Play "데이터 안전 > 계정 삭제 URL" / App Store Connect 심사에 제출할
 *   **웹 계정 삭제 요청 창구**를 Google Forms로 만든다.
 *   앱을 지웠거나 로그인할 수 없는 사용자도 삭제를 요청할 수 있어야 하므로
 *   이 폼은 **로그인 없이 접근 가능**해야 한다(setRequireLogin 사용 금지).
 *
 *   인앱 경로(설정 > 계정 삭제 → DELETE /api/v1/me)는 그대로 유지되며,
 *   이 폼은 그 경로에 도달할 수 없는 사용자를 위한 보조 창구다.
 *
 * 사용법
 *   1. https://script.google.com 에서 새 프로젝트 생성
 *   2. 이 파일 내용을 Code.gs 에 붙여넣기
 *   3. 아래 CONFIG 의 OPERATOR_EMAIL / 처리 기한·보관 문구를 실제 값으로 확인
 *      (문구는 게시된 개인정보 처리방침과 **반드시** 일치시킬 것)
 *   4. createAccountDeletionForm 함수 선택 후 실행 → 권한 승인
 *   5. 실행 로그에 찍힌 "게시 URL"을 Play Console / App Store Connect 에 등록
 *   6. (선택) enableSubmitNotification 실행 → 접수 시 담당자 메일 알림
 *
 * 재실행
 *   CONFIG.EXISTING_FORM_ID 를 채우면 새 폼을 만들지 않고 기존 폼의 문항만
 *   갈아끼운다(URL 유지). 비워두면 매번 새 폼이 생성된다.
 *
 * 필요한 권한 범위: forms, spreadsheets(응답 시트), mail(알림 사용 시), script.scriptapp(트리거)
 */

const CONFIG = {
  /**
   * 비워두면 새 폼 생성. 값이 있으면 그 폼의 문항·설정만 갈아끼운다(게시 URL 유지).
   * 스토어에 URL을 등록한 뒤에는 반드시 이 값을 채운 채로 실행할 것.
   */
  EXISTING_FORM_ID: '1DsN_5zKz_bep09GUEqNEHws20NzAyiPPVlovlel6SC0',

  APP_NAME: 'Untangle',
  /** 접수 알림을 받을 운영 담당자 메일 (enableSubmitNotification 사용 시) */
  OPERATOR_EMAIL: 'operator@example.com', // 실행 전 실제 운영 담당자 메일로 바꾼다. 저장소에는 실제 주소를 두지 않는다

  PRIVACY_POLICY_URL: 'https://gb6105.notion.site/3a5d3a514461813f9c79fbc800bdcc67',
  TERMS_OF_SERVICE_URL: 'https://gb6105.notion.site/3a5d3a514461814fafdad8c8d2e5ae6d',

  /** 접수 후 처리 기한 안내 (스토어 정책상 명시 필요) */
  PROCESSING_DAYS: 30,

  /** 응답을 모을 스프레드시트도 함께 만들지 여부 */
  CREATE_RESPONSE_SHEET: true,
};

/**
 * 계정 삭제 시 함께 삭제되는 데이터 — 안내 문구에 사용한다.
 * 이 양식은 **계정 전체 삭제만** 접수하므로 사용자가 범위를 고르지 않는다.
 * 앱이 실제로 저장하는 항목과 일치시킬 것.
 */
const DELETED_DATA = [
  'AI 대화 기록',
  '프로필 정보',
  '계정 인증 정보',
];

const DELETION_REASONS = [
  '앱을 더 이상 사용하지 않음',
  '기대한 기능이 없음',
  '사용법이 어려움',
  '개인정보가 걱정됨',
  '오류가 잦음',
];

// ---------------------------------------------------------------------------
// 메인
// ---------------------------------------------------------------------------

function createAccountDeletionForm() {
  const form = CONFIG.EXISTING_FORM_ID
    ? FormApp.openById(CONFIG.EXISTING_FORM_ID)
    : FormApp.create(CONFIG.APP_NAME + ' 계정 삭제 요청');

  clearItems_(form);
  applySettings_(form);
  buildItems_(form);

  if (CONFIG.CREATE_RESPONSE_SHEET && !CONFIG.EXISTING_FORM_ID) {
    attachResponseSheet_(form);
  }

  logUrls_(form);
  return form;
}

// ---------------------------------------------------------------------------
// 폼 설정
// ---------------------------------------------------------------------------

function applySettings_(form) {
  form
    .setTitle(CONFIG.APP_NAME + ' 계정 삭제 요청')
    .setDescription(description_())
    .setConfirmationMessage(confirmationMessage_())
    .setAcceptingResponses(true)
    .setAllowResponseEdits(false)
    .setShowLinkToRespondAgain(false)
    .setProgressBar(false);

  // 로그인 없이 접근 가능해야 한다(스토어 정책). 개인 계정에서는 기본값이 이미 false 이고
  // Workspace 계정에서는 도메인 제한이 걸릴 수 있어 명시적으로 해제한다.
  tryCall_(function () {
    form.setRequireLogin(false);
  }, 'setRequireLogin(false)');

  // 응답자 이메일 **자동 수집은 켜지 않는다**.
  // 레거시 setCollectEmail(true) 는 최신 Forms 에서 "확인됨(Verified)" 모드로 매핑되어
  // 응답자에게 Google 로그인을 강제한다 → 로그인 없이 접근해야 하는 스토어 삭제 URL
  // 요건과 충돌한다. 이메일은 아래 명시 문항(이메일 형식 검증)으로 받는다.
  tryCall_(function () {
    if (typeof form.setEmailCollectionType === 'function') {
      form.setEmailCollectionType(FormApp.EmailCollectionType.DO_NOT_COLLECT);
    } else {
      form.setCollectEmail(false);
    }
  }, '이메일 자동 수집 해제');

  // 최신 Forms 게시 모델(있는 환경에서만 호출).
  tryCall_(function () {
    if (typeof form.setPublished === 'function') form.setPublished(true);
  }, 'setPublished(true)');
}

function description_() {
  return [
    CONFIG.APP_NAME + ' 계정 및 데이터 삭제를 요청하는 양식입니다.',
    '',
    '■ 앱에서 바로 삭제하기',
    '앱을 사용할 수 있다면 [설정 > 계정 삭제]에서 즉시 삭제할 수 있습니다.',
    '이 양식은 앱을 삭제했거나 로그인할 수 없어 앱 내에서 처리할 수 없는 경우를 위한 창구입니다.',
    '',
    '■ 처리 절차',
    '· 접수 후 ' + CONFIG.PROCESSING_DAYS + '일 이내에 처리하고 요청하신 이메일로 결과를 알려드립니다.',
    '· 본인 확인을 위해 가입(로그인)에 사용한 이메일과 요청 이메일이 같아야 하며,',
    '  다른 경우 추가 확인을 요청드릴 수 있습니다.',
    '· 계정 삭제 시 계정과 연결된 데이터는 복구할 수 없습니다.',
    '',
    '■ 보관 및 파기',
    '삭제 범위와 보관 기간은 개인정보 처리방침을 따릅니다.',
    '개인정보 처리방침: ' + CONFIG.PRIVACY_POLICY_URL,
    '이용약관: ' + CONFIG.TERMS_OF_SERVICE_URL,
  ].join('\n');
}

function confirmationMessage_() {
  return [
    '계정 삭제 요청이 접수되었습니다.',
    '접수일로부터 ' + CONFIG.PROCESSING_DAYS + '일 이내에 처리 결과를 회신드립니다.',
    '문의: ' + CONFIG.OPERATOR_EMAIL,
  ].join('\n');
}

// ---------------------------------------------------------------------------
// 문항
// ---------------------------------------------------------------------------

function buildItems_(form) {
  // 1. 본인 확인 --------------------------------------------------------------
  form
    .addMultipleChoiceItem()
    .setTitle('사용하신 플랫폼')
    .setChoiceValues(['Android', 'iOS', '둘 다'])
    .setRequired(true);

  form
    .addMultipleChoiceItem()
    .setTitle('로그인에 사용한 방식')
    .setHelpText('Android는 Google 로그인만 지원하며, iOS는 Google · Apple 로그인을 지원합니다.')
    .setChoiceValues(['Google 계정', 'Apple 계정', '기억나지 않음'])
    .setRequired(true);

  // Apple 의 '내 이메일 가리기'를 쓴 계정은 서버에 privaterelay 주소로 저장되어 있어,
  // 평소 쓰는 이메일을 적으면 계정을 찾을 수 없다. 찾는 경로까지 안내한다.
  form
    .addTextItem()
    .setTitle('로그인에 사용한 이메일 주소')
    .setHelpText(
      'Google 로그인은 해당 Google 계정 이메일을, Apple 로그인은 Apple ID 이메일을 입력해 주세요.\n' +
        "Apple 로그인 시 '내 이메일 가리기'를 사용하셨다면 @privaterelay.appleid.com 주소가 필요합니다. " +
        '(iPhone 설정 > 사용자 이름 > 로그인 및 보안 > 내 이메일 가리기 에서 확인할 수 있습니다.)'
    )
    .setRequired(true)
    .setValidation(FormApp.createTextValidation().requireTextIsEmail().build());

  // 2. 삭제 범위 고지 (선택 문항 없음 — 계정 전체 삭제만 접수) ------------------
  form
    .addSectionHeaderItem()
    .setTitle('삭제 범위')
    .setHelpText(
      '이 양식은 계정과 계정에 연결된 모든 데이터의 삭제를 요청합니다. 삭제되는 항목은 다음과 같습니다.\n' +
        DELETED_DATA.map(function (item) {
          return '· ' + item;
        }).join('\n')
    );

  // 3. 사유(선택) -------------------------------------------------------------
  form.addSectionHeaderItem().setTitle('참고 정보 (선택)');

  form
    .addMultipleChoiceItem()
    .setTitle('삭제 사유')
    .setHelpText('서비스 개선에만 사용하며, 답하지 않으셔도 삭제는 그대로 진행됩니다.')
    .setChoiceValues(DELETION_REASONS)
    .showOtherOption(true)
    .setRequired(false);

  form
    .addParagraphTextItem()
    .setTitle('추가로 전달하실 내용')
    .setRequired(false);

  form
    .addTextItem()
    .setTitle('회신받을 다른 이메일')
    .setHelpText('가입 이메일로 회신받기 어려운 경우에만 입력해 주세요.')
    .setRequired(false)
    .setValidation(FormApp.createTextValidation().requireTextIsEmail().build());

  // 4. 확인 -------------------------------------------------------------------
  const consent = form
    .addCheckboxItem()
    .setTitle('확인')
    .setHelpText(
      '계정을 삭제하면 저장된 할 일과 AI 대화 기록을 포함한 데이터를 복구할 수 없습니다. ' +
        '자세한 내용은 개인정보 처리방침(' +
        CONFIG.PRIVACY_POLICY_URL +
        ')을 확인해 주세요.'
    )
    .setChoiceValues(['위 내용을 확인했으며 삭제를 요청합니다.'])
    .setRequired(true);
  consent.setValidation(FormApp.createCheckboxValidation().requireSelectExactly(1).build());
}

// ---------------------------------------------------------------------------
// 접수 알림 (선택) — 실행하면 응답 제출 시 담당자에게 메일이 간다.
// ---------------------------------------------------------------------------

function enableSubmitNotification() {
  const form = CONFIG.EXISTING_FORM_ID
    ? FormApp.openById(CONFIG.EXISTING_FORM_ID)
    : FormApp.getActiveForm();
  if (!form) {
    throw new Error('폼을 찾을 수 없습니다. CONFIG.EXISTING_FORM_ID 를 채운 뒤 다시 실행하세요.');
  }

  // 같은 트리거가 중복 생성되지 않도록 기존 것을 정리한다.
  ScriptApp.getProjectTriggers().forEach(function (trigger) {
    if (trigger.getHandlerFunction() === 'onDeletionRequest') ScriptApp.deleteTrigger(trigger);
  });

  ScriptApp.newTrigger('onDeletionRequest').forForm(form).onFormSubmit().create();
  Logger.log('접수 알림 트리거를 등록했습니다: ' + CONFIG.OPERATOR_EMAIL);
}

/** 설치형 트리거 핸들러 — 직접 호출하지 않는다. */
function onDeletionRequest(e) {
  const lines = e.response.getItemResponses().map(function (itemResponse) {
    const answer = itemResponse.getResponse();
    return (
      '· ' +
      itemResponse.getItem().getTitle() +
      ': ' +
      (Array.isArray(answer) ? answer.join(', ') : answer)
    );
  });

  MailApp.sendEmail({
    to: CONFIG.OPERATOR_EMAIL,
    subject: '[' + CONFIG.APP_NAME + '] 계정 삭제 요청 접수',
    body: [
      '계정 삭제 요청이 접수되었습니다.',
      '접수 시각: ' + e.response.getTimestamp(),
      '',
      lines.join('\n'),
      '',
      '처리 기한: 접수일로부터 ' + CONFIG.PROCESSING_DAYS + '일 이내',
    ].join('\n'),
  });
}

// ---------------------------------------------------------------------------
// 헬퍼
// ---------------------------------------------------------------------------

/** 재실행 시 문항이 중복되지 않도록 기존 문항을 모두 지운다. */
function clearItems_(form) {
  const items = form.getItems();
  for (let i = items.length - 1; i >= 0; i--) {
    form.deleteItem(items[i]);
  }
}

function attachResponseSheet_(form) {
  const spreadsheet = SpreadsheetApp.create(CONFIG.APP_NAME + ' 계정 삭제 요청 응답');
  form.setDestination(FormApp.DestinationType.SPREADSHEET, spreadsheet.getId());
  Logger.log('응답 시트: ' + spreadsheet.getUrl());
}

/**
 * 계정 종류(개인 / Workspace)에 따라 지원되지 않는 설정이 있어
 * 실패해도 폼 생성 자체는 계속되도록 감싼다.
 */
function tryCall_(fn, label) {
  try {
    fn();
  } catch (err) {
    Logger.log('건너뜀 — ' + label + ': ' + err.message);
  }
}

function logUrls_(form) {
  Logger.log('폼 ID:   ' + form.getId());
  Logger.log('편집 URL: ' + form.getEditUrl());
  Logger.log('게시 URL: ' + form.getPublishedUrl() + '   ← 스토어에 등록할 주소');
}
