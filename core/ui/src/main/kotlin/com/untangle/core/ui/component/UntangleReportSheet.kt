package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * 도메인-free 신고/피드백 모달 (core:ui, 승격 기준 = 소비자 2곳 [#91]) — Claude "부정적인
 * 피드백 제공" 모달 패턴을 [UntangleBottomSheet] 셸로 번안한 공유 stateful 컴포넌트.
 *
 * 렌더 순서 (모두 [UntangleBottomSheet] 안 `imePadding` Column):
 * 1. **[title]** — 진입점별 주입("응답 신고하기" / "피드백 보내기"), `typography.title2`.
 * 2. **유형 라벨 + 드롭다운** — "어떤 유형의 문제를 보고하시겠습니까?" 필드 라벨 아래, 미선택 시
 *    placeholder "선택"을 보이는 full-width 앵커. 탭하면 공용 [AttributeDropdownMenu]가 [typeOptions]를
 *    펼치고, 선택된 행에 ✓ 표시. **유형 선택은 필수**(제출 게이트).
 * 3. **세부 정보 입력** — `UntangleTextField(singleLine = false)` 멀티라인(≈5줄 높이),
 *    placeholder "자세히 알려주세요 (선택)".
 * 4. **[notice] 캡션** — 하단 회색 보조 텍스트(`caption1` / `label.neutral`).
 * 5. **[취소] / [제출] 버튼 행** — 각 `weight(1f)`. [제출]은 **유형 선택 시에만 enabled**.
 *
 * **stateful 층**: 유형 선택(index)·세부 입력 draft·드롭다운 open 여부는 이 컴포넌트가 내부 소유하고
 * (프로세스 데스 생존을 위해 `rememberSaveable`), 제출 시에만 [onSubmit]으로 방출한다. 세부 입력이
 * 공백뿐이면 `null`로 방출한다. **가시성/제출 후 dismiss는 호출부 소관** — 이 컴포넌트는 [onSubmit] 호출만
 * 하고 스스로 닫지 않는다(스낵바 노출·시트 닫기 등 후처리는 호출측이 결정). 어떤 feature 도메인 타입도
 * 참조하지 않는다.
 *
 * 소비 예:
 * - **feature:chat** — 메시지/응답 신고: `title = "응답 신고하기"`, 유형 = 신고 사유 목록.
 * - **feature:settings** — 피드백 보내기: `title = "피드백 보내기"`, 유형 = 피드백 분류 목록.
 *
 * @param title 시트 헤더 문구(진입점별 주입).
 * @param typeOptions 유형 드롭다운 항목(라벨 문자열 리스트); 선택 결과는 이 리스트의 인덱스로 방출된다.
 * @param notice 버튼 위에 붙는 안내 캡션(회색 보조 텍스트).
 * @param onSubmit 제출 콜백 — `typeIndex` = 선택된 [typeOptions] 인덱스, `detailText` = 세부 입력(공백뿐이면 `null`).
 * @param onDismissRequest 시트 dismiss(스와이프/스크림/[취소]) 콜백.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UntangleReportSheet(
    title: String,
    typeOptions: List<String>,
    notice: String,
    onSubmit: (typeIndex: Int, detailText: String?) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    UntangleBottomSheet(onDismissRequest = onDismissRequest, modifier = modifier) {
        ReportSheetContent(
            title = title,
            typeOptions = typeOptions,
            notice = notice,
            onSubmit = onSubmit,
            onCancel = onDismissRequest,
        )
    }
}

/**
 * The report modal's body + its internal draft state, separated from the
 * [UntangleBottomSheet] shell so a static @Preview can render it inline (a
 * ModalBottomSheet does not render in the preview pane).
 */
@Composable
private fun ReportSheetContent(
    title: String,
    typeOptions: List<String>,
    notice: String,
    onSubmit: (typeIndex: Int, detailText: String?) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography

    // Stateful layer: which type is picked (null = none yet), the detail draft, and the
    // dropdown's open flag. rememberSaveable keeps the in-progress report across rotation.
    var selectedType by rememberSaveable { mutableStateOf<Int?>(null) }
    var detail by rememberSaveable { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    val canSubmit = selectedType != null

    Column(modifier = Modifier.fillMaxWidth().imePadding()) {
        // 1. Title (per-entry copy).
        Text(text = title, style = typography.title2, color = colors.label.strong)
        Spacer(Modifier.height(dimens.space4))

        // 2. Type field label + required dropdown.
        Text(
            text = "어떤 유형의 문제를 보고하시겠습니까?",
            style = typography.subtitle2,
            color = colors.label.strong,
        )
        Spacer(Modifier.height(dimens.space2))
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(UntangleTheme.shapes.lg)
                    .background(colors.background.darkgray)
                    .pressScaleClickable(onClick = { menuOpen = true })
                    .padding(horizontal = dimens.space5, vertical = dimens.space3),
            ) {
                Text(
                    text = selectedType?.let { typeOptions[it] } ?: "선택",
                    style = typography.body2,
                    color = if (canSubmit) colors.label.strong else colors.label.neutral,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                    tint = colors.label.neutral,
                )
            }
            AttributeDropdownMenu(
                expanded = menuOpen,
                options = typeOptions.mapIndexed { index, label ->
                    PickerOption(
                        value = index,
                        label = label,
                        icon = Icons.Outlined.ErrorOutline,
                        iconTint = colors.label.neutral,
                    )
                },
                selected = selectedType,
                onSelect = { selectedType = it },
                onDismiss = { menuOpen = false },
            )
        }
        Spacer(Modifier.height(dimens.space4))

        // 3. Multiline detail (optional). UntangleTextField centres its content, so the
        // min height gives a ~5-line textarea affordance (no dimens slot for this one-off).
        UntangleTextField(
            value = detail,
            onValueChange = { detail = it },
            placeholder = "자세히 알려주세요 (선택)",
            shape = UntangleTheme.shapes.lg,
            singleLine = false,
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
        )
        Spacer(Modifier.height(dimens.space3))

        // 4. Notice caption.
        Text(text = notice, style = typography.caption1, color = colors.label.neutral)
        Spacer(Modifier.height(dimens.space5))

        // 5. [취소] / [제출]. 제출은 유형 선택 시에만 enabled; 공백 세부는 null로 방출.
        Row(horizontalArrangement = Arrangement.spacedBy(dimens.space2)) {
            UntangleButton(
                text = "취소",
                onClick = onCancel,
                modifier = Modifier.weight(1f),
                style = UntangleButtonStyle.Solid,
                role = UntangleButtonRole.Assistive,
                size = UntangleButtonSize.Medium,
            )
            UntangleButton(
                text = "제출",
                onClick = { selectedType?.let { onSubmit(it, detail.trim().ifBlank { null }) } },
                modifier = Modifier.weight(1f),
                role = UntangleButtonRole.Primary,
                size = UntangleButtonSize.Medium,
                enabled = canSubmit,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleReportSheetPreview() {
    UntangleTheme {
        Column(modifier = Modifier.padding(22.dp)) {
            ReportSheetContent(
                title = "응답 신고하기",
                typeOptions = listOf("유해하거나 안전하지 않음", "정확하지 않음", "도움이 되지 않음", "기타"),
                notice = "신고 내용은 서비스 품질 개선을 위해서만 사용됩니다.",
                onSubmit = { _, _ -> },
                onCancel = {},
            )
        }
    }
}
