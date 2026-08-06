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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R

/**
 * 도메인-free 상세 편집 바텀시트 (Figma 정본 `196:18938`) — 공통 레이아웃의 slot 기반
 * 공유 셸. 렌더 순서: 헤더(옵션 체크 + inline title + [headerMenu]) → inline 메모 →
 * chip row → [content], 전부 `verticalScroll` + `imePadding` Column 안(긴 시트도 내부
 * 스크롤로 잘리지 않는다). 정본엔 X(닫기)가 없다 — dismiss는 스와이프/스크림.
 *
 * 키보드 규약: 제목은 IME `Done`(✓) · 메모는 **Enter = 줄바꿈 유지** · 셸 어디든
 * **빈 여백 탭 = 키보드 내림**(셸 소유 동작이라 모든 소비 시트가 공유).
 *
 * **모든 값은 hoisted** — 콜백을 호출부가 소유하고 **저장 정책도 호출부 소관**(즉시
 * 반영 vs 드래프트). 이 컴포넌트는 상태를 담지 않는다(feature 타입 미참조).
 *
 * @param minutes 예상 시간(분, `null` = 미설정).
 * @param checked non-null이면(그리고 [onToggleChecked]도 non-null) header에 체크서클
 *   표시; `null`이면 미표시. 틴트는 아톰 기본 중립색.
 * @param headerMenu 헤더 우측 슬롯; `null`이면 미배치.
 * @param content chip/메모 아래에 붙는 feature-specific 섹션(기본 비어 있음).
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
    titlePlaceholder: String = stringResource(R.string.ui_detail_sheet_title_placeholder),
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
        // (실측: `hideSoftInputFromWindow` = false·`isActive` = false, 서브되는 뷰가 다른 뷰).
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
            // 빈 여백 탭 → 키보드 내림. 메모는 Enter가 줄바꿈이라 이게 유일한 dismiss 경로다.
            // 자식(필드·버튼·행)이 탭을 먼저 소비하므로 실제로는 빈 곳에서만 발화한다. 스크롤 Column이
            // 아니라 **안쪽 래퍼**에 다는 이유: 스크롤 드래그와 탭 감지가 같은 노드에서 경합하지 않게.
            Column(
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures { dismissKeyboard() }
                },
            ) {
                // 1. Header: [옵션 체크] + inline title + [headerMenu].
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                ) {
                    if (checked != null && onToggleChecked != null) {
                        UntangleCheckbox(checked = checked, onToggle = onToggleChecked)
                    }
                    BasicTextField(
                        value = title,
                        // 물리 키보드 Enter·여러 줄 붙여넣기는 IME Done 경로를 지나지 않아
                        // 여기서 개행을 공백으로 접는다(저장 시 UseCase가 trim).
                        onValueChange = { onTitleChange(it.replace("\n", " ")) },
                        textStyle = typography.title1.copy(color = colors.label.strong),
                        cursorBrush = SolidColor(colors.primary.normal),
                        // Enter = ✓(완료). singleLine은 false 유지 — Compose는 멀티라인이어도
                        // imeAction이 Default가 아니면 IME_FLAG_NO_ENTER_ACTION을 걸지 않으므로
                        // 긴 제목의 wrap을 잃지 않고 Enter 키만 바뀐다.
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

                // 2. 메모 inline 필드(항상 노출, multiline) — Figma TF/Memo `189:12834`.
                //    Enter = 줄바꿈 유지.
                UntangleTextField(
                    value = memo,
                    onValueChange = onMemoChange,
                    placeholder = stringResource(R.string.ui_detail_sheet_memo_placeholder),
                    textStyle = typography.body2.copy(color = colors.label.normal),
                    shape = UntangleTheme.shapes.md,
                    backgroundColor = colors.background.gray,
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(dimens.space5))

                // 3. Chip row [⏰ 걸리는 시간] — 현재값 반영(reflectValue=true), 탭 시 dropdown.
                //    FlowRow는 후속 chip 추가 여지를 남겨 유지.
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
