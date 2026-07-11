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
import com.untangle.core.common.model.Importance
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
 * 1. **Header Row**: 좌측 옵션 importance-tint `UntangleCheckbox`([checked]/[onToggleChecked]가 둘 다
 *    non-null일 때만 — chat 드래프트/신 todo 상세는 `null`로 미표시), inline title(title1, weight(1f),
 *    빈값 placeholder = [titlePlaceholder]), 우측 [headerMenu] 슬롯(예: ⋯ {나중으로, 삭제} — `null`이면 미배치).
 *    정본 `196:18938`엔 X(닫기)가 없어 제거 — dismiss는 스와이프/스크림([onDismissRequest]).
 * 2. **Chip row**(FlowRow): [PriorityPickerChip] + [EstimatePickerChip] — 정본대로 **현재값 반영**
 *    (`reflectValue=true`): 우선순위=⚑배지형(priority tint), 걸리는 시간=Active("N분" gray). 탭 시 각 dropdown.
 * 3. **메모**: "메모" 라벨(label2/label.neutral) + inline `UntangleTextField`(multiline, Figma TF/Memo
 *    `189:12834` — `background.gray` box, shape = shapes.md, placeholder "필요한 내용을 메모하세요").
 * 4. **[content]**: feature-specific 하단 섹션(예: todo = [할 일 쪼개기] + 하위작업 섹션 / chat = 없음).
 *
 * **모든 값은 hoisted** — [title]/[memo]/[priority]/[minutes]와 그 `onXxxChange` 콜백을 호출부가 소유한다.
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
 * @param priority 우선순위 chip(및 옵션 체크서클 tint)의 현재값(`Importance` — core:common 공유 enum #110);
 *   chip은 이 값을 ⚑배지로 반영. 색 매핑은 core:ui `priority(Importance)` 확장.
 * @param onPriorityChange 우선순위 dropdown 선택 콜백.
 * @param minutes 예상 시간(분, `null` = 미설정); 걸리는 시간 chip의 현재값.
 * @param onMinutesChange 예상 시간 dropdown 선택 콜백(`null` = 없음/해제).
 * @param checked non-null이면 header에 importance-tint 체크서클을 표시(하위호환 슬롯 — 현재 두 소비자 모두
 *   `null`을 넘겨 정본대로 체크 없는 헤더); `null`이면 체크서클 미표시.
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
    priority: Importance,
    onPriorityChange: (Importance) -> Unit,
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
            // 1. Header: [옵션 체크] + inline title(title1, weight 1f) + [headerMenu] (정본 196:18938 — X 없음).
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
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
                headerMenu?.invoke()
            }
            Spacer(Modifier.height(dimens.space5))

            // 2. Chip row [⚑ 우선순위][⏰ 걸리는 시간] — 정본대로 현재값 반영(reflectValue=true), 탭 시 dropdown.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                verticalArrangement = Arrangement.spacedBy(dimens.space2),
            ) {
                PriorityPickerChip(
                    priority = priority,
                    reflectValue = true,
                    onSelect = onPriorityChange,
                )
                EstimatePickerChip(
                    minutes = minutes,
                    reflectValue = true,
                    onSelect = onMinutesChange,
                )
            }
            Spacer(Modifier.height(dimens.space5))

            // 3. 메모 라벨 + inline 필드(항상 노출, multiline) — Figma TF/Memo `189:12834`:
            //    gray `md` box, assistive placeholder.
            Text(
                text = "메모",
                style = typography.label2,
                color = colors.label.neutral,
            )
            Spacer(Modifier.height(dimens.space2))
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

            // 4. Feature-specific section (todo: 쪼개기 + 하위작업 / chat: none).
            content()
        }
    }
}
