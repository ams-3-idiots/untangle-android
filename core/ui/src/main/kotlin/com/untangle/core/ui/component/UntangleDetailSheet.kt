package com.untangle.core.ui.component

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * 도메인-free 상세 편집 바텀시트 (core:ui, TEA-326 승격 [#84]; Figma 정본 재정합 `196:18938` [#99/#100]).
 * feature 상세/편집 시트의 공통 레이아웃을 slot 기반으로 일반화한 공유 셸.
 *
 * 렌더 순서 (모두 [UntangleBottomSheet] 안 `verticalScroll` + `imePadding` Column — 하위작업이 많아
 * 시트가 화면보다 길어도 내부 스크롤로 잘리지 않는다; 시트는 `skipPartiallyExpanded=true`로 완전확장):
 * 1. **Header Row**: 좌측 옵션 `UntangleCheckbox`([checked]/[onToggleChecked]가 둘 다
 *    non-null일 때만 — chat 드래프트/신 todo 상세는 `null`로 미표시), inline title(title1, weight(1f),
 *    빈값 placeholder = [titlePlaceholder]), 우측 [headerMenu] 슬롯(예: ⋯ {나중으로, 삭제} — `null`이면 미배치).
 *    정본 `196:18938`엔 X(닫기)가 없어 제거 — dismiss는 스와이프/스크림([onDismissRequest]).
 *    제목은 **한 번에 끝내는 값**이라 IME 액션이 `Done`(✓)이다 — Enter가 줄바꿈을 넣지 않고 키보드를
 *    내린다(#145). `singleLine`은 그대로 false: Compose는 멀티라인이어도 `imeAction`이 `Default`가
 *    아니면 `IME_FLAG_NO_ENTER_ACTION`을 걸지 않으므로, 긴 제목의 wrap을 잃지 않고 Enter 키만 바뀐다.
 * 2. **메모**: 제목 바로 아래 inline `UntangleTextField`(라벨 없이, multiline, Figma TF/Memo
 *    `189:12834` — `background.gray` box, shape = shapes.md, placeholder "필요한 내용을 메모하세요").
 *    메모는 여러 줄을 쓰는 필드라 **Enter = 줄바꿈을 유지**하고(제목과 다른 선택 — #145), 대신 셸
 *    어디든 **빈 여백을 탭하면 키보드가 내려간다**(아래 `detectTapGestures`).
 * 3. **Chip row**(FlowRow): [EstimatePickerChip] 하나 — 정본대로 **현재값 반영**(`reflectValue=true`,
 *    Active "N분" gray). 탭 시 dropdown. **우선순위 chip은 제거됨(#138)** — 우선순위 UI는 제품에서
 *    은퇴했고(`tasks.importance` 컬럼·서버 계약은 그대로 유지, 저장만 계속), 편집 경로만 끊었다.
 * 4. **[content]**: feature-specific 하단 섹션(예: todo = [할 일 쪼개기] + 하위작업 섹션 / chat = 없음).
 *
 * **모든 값은 hoisted** — [title]/[memo]/[minutes]와 그 `onXxxChange` 콜백을 호출부가 소유한다.
 * **저장 정책은 호출부 소관**: todo는 매 onChange마다 즉시 `UpdateDetails`(§2 zero-latency), chat 카드
 * 상세는 드래프트 상태만 갱신. 이 컴포넌트는 상태를 담지 않는다(도메인-free — feature 타입 미참조).
 *
 * 소비 예:
 * - **feature:todo** — [headerMenu]({나중으로,삭제} 드롭다운)/[content](쪼개기 + 하위작업 섹션) 주입,
 *   `checked = null`(정본 상세엔 제목 옆 체크가 없음 — 완료 토글은 카드에서).
 * - **feature:chat** — `checked = null`·`headerMenu = null`·`content = {}`(하단 섹션 없음).
 *
 * @param onDismissRequest 시트 dismiss(스와이프/스크림) 콜백.
 * @param title inline 제목 필드 텍스트(hoisted).
 * @param onTitleChange 제목 편집 콜백.
 * @param memo inline 메모 필드 텍스트(hoisted).
 * @param onMemoChange 메모 편집 콜백.
 * @param minutes 예상 시간(분, `null` = 미설정); 걸리는 시간 chip의 현재값.
 * @param onMinutesChange 예상 시간 dropdown 선택 콜백(`null` = 없음/해제).
 * @param checked non-null이면 header에 체크서클을 표시(하위호환 슬롯 — 현재 두 소비자 모두
 *   `null`을 넘겨 정본대로 체크 없는 헤더); `null`이면 체크서클 미표시. 틴트는 아톰 기본 중립색
 *   (#138에서 importance tint 제거).
 * @param onToggleChecked 체크서클 토글 콜백; [checked]와 함께 non-null이어야 체크서클이 렌더된다.
 * @param titlePlaceholder 제목이 빈 동안 표시할 힌트.
 * @param headerMenu 헤더 우측 슬롯(예: todo ⋯ {나중으로,삭제} `DropdownMenu` 래핑); `null`이면 미배치(chat).
 * @param content chip/메모 아래에 붙는 feature-specific 섹션(기본 비어 있음 — chat).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UntangleDetailSheet(
    onDismissRequest: () -> Unit,
    title: String,
    onTitleChange: (String) -> Unit,
    memo: String,
    onMemoChange: (String) -> Unit,
    minutes: Int?,
    onMinutesChange: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
    onToggleChecked: (() -> Unit)? = null,
    titlePlaceholder: String = "할 일 제목",
    headerMenu: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    UntangleBottomSheet(onDismissRequest = onDismissRequest, modifier = modifier) {
        // ⚠️ 포커스·키보드 핸들은 **반드시 시트 콘텐츠 안에서** 읽는다. `ModalBottomSheet`은 자체
        // window(별도 `AndroidComposeView`)에 그려지므로, 바깥 컴포지션에서 읽은 `LocalFocusManager`·
        // `LocalSoftwareKeyboardController`는 메인 window를 가리켜 IME를 내리지 못한다
        // (#145 실측: `hideSoftInputFromWindow` = false·`isActive` = false, 서브되는 뷰가 다른 뷰였다).
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        // 순서 주의: `hide()`는 현재 입력 세션에 위임하므로 포커스를 먼저 풀면 no-op이 된다.
        val dismissKeyboard: () -> Unit = {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }

        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .imePadding(),
        ) {
            // 빈 여백 탭 → 키보드 내림(#145). 메모는 Enter가 줄바꿈이라 이게 유일한 dismiss 경로다.
            // 자식(필드·버튼·행)이 탭을 먼저 소비하므로 실제로는 빈 곳에서만 발화한다. 스크롤 Column이
            // 아니라 **안쪽 래퍼**에 다는 이유: 스크롤 드래그와 탭 감지가 같은 노드에서 경합하지 않게.
            Column(
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures { dismissKeyboard() }
                },
            ) {
                // 1. Header: [옵션 체크] + inline title(title1, weight 1f) + [headerMenu] (정본 196:18938 — X 없음).
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                ) {
                    if (checked != null && onToggleChecked != null) {
                        // 아톰 기본(중립) 색 — 우선순위 tint는 #138에서 제거.
                        UntangleCheckbox(checked = checked, onToggle = onToggleChecked)
                    }
                    BasicTextField(
                        value = title,
                        // 제목엔 줄바꿈을 담지 않는다(#145). 소프트 키보드는 아래 `Done`으로 이미
                        // 개행 대신 ✓를 내보내지만, 물리 키보드 Enter·여러 줄 붙여넣기는 그 경로를
                        // 지나지 않아 여기서 공백으로 접는다(저장 시 UseCase가 trim).
                        onValueChange = { onTitleChange(it.replace("\n", " ")) },
                        textStyle = typography.title1.copy(color = colors.label.strong),
                        cursorBrush = SolidColor(colors.primary.normal),
                        // Enter = ✓(완료), 줄바꿈 아님(#145). singleLine은 건드리지 않아 긴 제목은 계속 wrap.
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { dismissKeyboard() }),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (title.isEmpty()) {
                                Text(text = titlePlaceholder, color = colors.label.assistive, style = typography.title1)
                            }
                            inner()
                        },
                    )
                    headerMenu?.invoke()
                }
                Spacer(Modifier.height(dimens.space5))

                // 2. 메모 inline 필드(제목 바로 아래, 라벨 없이 항상 노출, multiline) — Figma TF/Memo
                //    `189:12834`: gray `md` box, assistive placeholder. Enter = 줄바꿈 유지(#145).
                UntangleTextField(
                    value = memo,
                    onValueChange = onMemoChange,
                    placeholder = "필요한 내용을 메모하세요",
                    textStyle = typography.body2.copy(color = colors.label.normal),
                    shape = UntangleTheme.shapes.md,
                    backgroundColor = colors.background.gray,
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(dimens.space5))

                // 3. Chip row [⏰ 걸리는 시간] — 정본대로 현재값 반영(reflectValue=true), 탭 시 dropdown.
                //    우선순위 chip은 #138에서 제거(UI 은퇴, 저장 계약은 불변). FlowRow는 후속 chip
                //    추가 여지를 남겨 유지.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                    verticalArrangement = Arrangement.spacedBy(dimens.space2),
                ) {
                    EstimatePickerChip(
                        minutes = minutes,
                        reflectValue = true,
                        onSelect = onMinutesChange,
                    )
                }
                Spacer(Modifier.height(dimens.space5))

                // 4. Feature-specific section (todo: 쪼개기 + 하위작업 / chat: none).
                content()
            }
        }
    }
}
