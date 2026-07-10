package com.untangle.core.ui.component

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.PriorityLevel
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * 도메인-free 상세 편집 바텀시트 (core:ui, TEA-326 승격 [#84]) — feature:todo `EditTodoSheet`의
 * 레이아웃을 slot 기반으로 일반화한 공유 셸.
 *
 * 렌더 순서 (모두 [UntangleBottomSheet] 안 `verticalScroll` + `imePadding` Column):
 * 1. **Header Row**(SpaceBetween): 좌측 X `UntangleIconButton`(`UntangleIcons.X`, Neutral) → [onDismissRequest],
 *    우측 [headerMenu] (null이면 미배치 — X만 좌측에 남음).
 * 2. **Check + inline title Row**: [checked]/[onToggleChecked]가 둘 다 non-null이면 importance-tint
 *    `UntangleCheckbox`(색 = `colors.priority(priority).strong`) 표시(둘 중 하나라도 null이면 생략 —
 *    chat 드래프트 등 체크 개념이 없는 소비자), 그 옆 `BasicTextField`(title1, weight(1f), 빈값
 *    placeholder = [titlePlaceholder]).
 * 3. **inline 메모**: `UntangleTextField`(multiline, Figma TF/Memo — `background.gray` box, shape = shapes.md,
 *    resting 값은 `label.neutral`).
 * 4. **Chip row**(FlowRow): [PriorityPickerChip] + [EstimatePickerChip] (둘 다 `reflectValue=false` —
 *    현재값은 dropdown ✓로 표시하는 상세/편집 관례).
 * 5. **[content]**: feature-specific 하단 섹션(예: todo = [할 일 쪼개기] + 하위작업 / chat = 없음).
 *
 * **모든 값은 hoisted** — [title]/[memo]/[priority]/[minutes]와 그 `onXxxChange` 콜백을 호출부가 소유한다.
 * **저장 정책은 호출부 소관**: todo는 매 onChange마다 즉시 `UpdateDetails`(§2 zero-latency), chat 카드
 * 상세는 드래프트 상태만 갱신. 이 컴포넌트는 상태를 담지 않는다(도메인-free — feature 타입 미참조).
 *
 * 소비 예:
 * - **feature:todo** — `checked`/`onToggleChecked`/[headerMenu]({보관,삭제} 드롭다운)/[content](쪼개기+하위작업) 주입.
 * - **feature:chat** — `checked = null`(체크서클 미표시)·`headerMenu = null`·`content = {}`(하단 섹션 없음).
 *
 * @param onDismissRequest 시트 dismiss(스와이프/스크림/헤더 X) 콜백.
 * @param title inline 제목 필드 텍스트(hoisted).
 * @param onTitleChange 제목 편집 콜백.
 * @param memo inline 메모 필드 텍스트(hoisted).
 * @param onMemoChange 메모 편집 콜백.
 * @param priority 우선순위 chip 및 체크서클 tint의 현재값.
 * @param onPriorityChange 우선순위 dropdown 선택 콜백.
 * @param minutes 예상 시간(분, `null` = 미설정); 걸리는 시간 chip의 현재값.
 * @param onMinutesChange 예상 시간 dropdown 선택 콜백(`null` = 없음/해제).
 * @param checked non-null이면 importance-tint 체크서클을 표시(todo); `null`이면 체크서클 미표시(chat 드래프트).
 * @param onToggleChecked 체크서클 토글 콜백; [checked]와 함께 non-null이어야 체크서클이 렌더된다.
 * @param titlePlaceholder 제목이 빈 동안 표시할 힌트.
 * @param headerMenu 헤더 우측 슬롯(예: todo ⋯ {보관,삭제} `DropdownMenu` 래핑); `null`이면 미배치(chat).
 * @param content chip row 아래에 붙는 feature-specific 섹션(기본 비어 있음 — chat).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UntangleDetailSheet(
    onDismissRequest: () -> Unit,
    title: String,
    onTitleChange: (String) -> Unit,
    memo: String,
    onMemoChange: (String) -> Unit,
    priority: PriorityLevel,
    onPriorityChange: (PriorityLevel) -> Unit,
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
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .imePadding(),
        ) {
            // 1. Header: X (close) — optional trailing menu slot (null → X stays left via SpaceBetween).
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UntangleIconButton(
                    icon = UntangleIcons.X,
                    onClick = onDismissRequest,
                    contentDescription = "닫기",
                    style = UntangleIconButtonStyle.Neutral,
                )
                headerMenu?.invoke()
            }
            Spacer(Modifier.height(dimens.space4))

            // 2. Optional importance-tinted check + inline title editor (title1 — the 시트/상세 slot).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.space3),
            ) {
                if (checked != null && onToggleChecked != null) {
                    UntangleCheckbox(
                        checked = checked,
                        onToggle = onToggleChecked,
                        color = colors.priority(priority).strong,
                    )
                }
                BasicTextField(
                    value = title,
                    onValueChange = onTitleChange,
                    textStyle = typography.title1.copy(color = colors.label.strong),
                    cursorBrush = SolidColor(colors.primary.normal),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (title.isEmpty()) {
                            Text(text = titlePlaceholder, color = colors.label.assistive, style = typography.title1)
                        }
                        inner()
                    },
                )
            }
            Spacer(Modifier.height(dimens.space4))

            // 3. Inline 메모 field, always visible (multiline) — Figma TF/Memo `189:12834`:
            //    gray `md` box, assistive placeholder, resting value muted to label.neutral.
            UntangleTextField(
                value = memo,
                onValueChange = onMemoChange,
                placeholder = "필요한 내용을 메모하세요",
                textStyle = typography.body2.copy(color = colors.label.neutral),
                shape = UntangleTheme.shapes.md,
                backgroundColor = colors.background.gray,
                singleLine = false,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(dimens.space3))

            // 4. Chip row [⚑ 우선순위][⏰ 걸리는 시간] → shared [사진4] dropdown, immediate apply.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                verticalArrangement = Arrangement.spacedBy(dimens.space2),
            ) {
                PriorityPickerChip(
                    priority = priority,
                    reflectValue = false,
                    onSelect = onPriorityChange,
                )
                EstimatePickerChip(
                    minutes = minutes,
                    reflectValue = false,
                    onSelect = onMinutesChange,
                )
            }
            Spacer(Modifier.height(dimens.space4))

            // 5. Feature-specific section (todo: 쪼개기 + 하위작업 / chat: none).
            content()
        }
    }
}
