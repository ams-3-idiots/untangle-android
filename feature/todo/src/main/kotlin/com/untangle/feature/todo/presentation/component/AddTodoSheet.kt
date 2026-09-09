package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.EstimatePickerChip
import com.untangle.core.ui.component.MemoToggleChip
import com.untangle.core.ui.component.ReminderTimeChip
import com.untangle.core.ui.component.ReminderToggleChip
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.todo.isPastReminder
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddTodoSheet(
    onSubmit: (title: String, minutes: Int?, memo: String?, remindAt: LocalTime?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    // 제목·메모의 IME 조합 범위는 필드를 소유한 이 시트가 든다 — 아톰은 상태를 갖지 않는다.
    var titleDraft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var memoDraft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var minutesDraft by rememberSaveable { mutableStateOf<Int?>(15) }
    var memoVisible by rememberSaveable { mutableStateOf(false) }
    // LocalTime은 Saveable이 아니라 자정 기준 분으로 싣는다.
    var remindMinutes by rememberSaveable { mutableStateOf<Int?>(null) }
    val remindAt = remindMinutes?.let { LocalTime.of(it / 60, it % 60) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val titleFocus = remember { FocusRequester() }
    val memoFocus = remember { FocusRequester() }
    // 칩 탭만 세우는 1회성 요청 — memoVisible 키의 LaunchedEffect였다면 프로세스 데스 복원 때도
    // 발화해 아래 제목 포커스와 경합한다.
    var pendingMemoFocus by remember { mutableStateOf(false) }

    LaunchedEffect(sheetState) {
        // 포커스는 시트 안착 후. 첫 프레임에 요청하면 IME가 진입 애니메이션과 겹쳐
        // 시트 → 키보드 → 시트로 출렁인다.
        snapshotFlow { sheetState.currentValue }.first { it == SheetValue.Expanded }
        titleFocus.requestFocus()
    }
    LaunchedEffect(pendingMemoFocus) {
        if (pendingMemoFocus) {
            memoFocus.requestFocus()
            pendingMemoFocus = false
        }
    }

    // 저장 트리거는 제목 필드의 return(Done) 하나뿐 — 전송 버튼이 없다.
    val submitTitle: () -> Unit = {
        val trimmed = titleDraft.text.trim()
        if (trimmed.isNotEmpty()) {
            onSubmit(trimmed, minutesDraft, memoDraft.text, remindAt)
            onDismiss()
        }
    }

    // 핸들을 감추고 그 자리를 여백으로 돌려준다 — 제목이 시트 위쪽에 바짝 붙으면 답답해 보인다.
    UntangleBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 32.dp, bottom = 30.dp),
        showDragHandle = false,
    ) {
        Column(modifier = Modifier.imePadding()) {
            UntangleTextField(
                value = titleDraft,
                onValueChange = { titleDraft = it },
                placeholder = stringResource(R.string.todo_add_sheet_title_placeholder),
                textStyle = UntangleTheme.typography.title2.copy(
                    fontWeight = FontWeight.Medium,
                    color = colors.label.strong,
                ),
                backgroundColor = Color.Transparent,
                contentPadding = PaddingValues(0.dp),
                cursorColor = colors.label.strong,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submitTitle() }),
                focusRequester = titleFocus,
                modifier = Modifier.fillMaxWidth(),
            )

            // 메모는 Enter = 줄바꿈 — 제목과 달리 IME Done 액션을 주지 않는다.
            if (memoVisible) {
                Spacer(Modifier.height(dimens.space2))
                UntangleTextField(
                    value = memoDraft,
                    onValueChange = { memoDraft = it },
                    placeholder = stringResource(R.string.todo_memo_label),
                    textStyle = UntangleTheme.typography.body4.copy(
                        fontSize = 15.sp,
                        color = colors.label.neutral,
                    ),
                    backgroundColor = Color.Transparent,
                    contentPadding = PaddingValues(0.dp),
                    singleLine = false,
                    focusRequester = memoFocus,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(dimens.space3))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                verticalArrangement = Arrangement.spacedBy(dimens.space2),
            ) {
                EstimatePickerChip(
                    minutes = minutesDraft,
                    reflectValue = true,
                    onSelect = { minutesDraft = it },
                )
                // 접을 때 포커스를 제목으로 넘긴다 — 사라진 필드와 함께 포커스를 죽이면
                // IME가 접혔다 다시 올라와 시트가 출렁인다.
                MemoToggleChip(
                    hasMemo = memoVisible || memoDraft.text.isNotBlank(),
                    onClick = {
                        memoVisible = !memoVisible
                        if (memoVisible) pendingMemoFocus = true else titleFocus.requestFocus()
                    },
                )
                ReminderToggleChip(
                    enabled = remindAt != null,
                    onClick = {
                        remindMinutes = if (remindAt == null) {
                            LocalTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(1).toSecondOfDay() / 60
                        } else {
                            null
                        }
                    },
                )
                if (remindAt != null) {
                    ReminderTimeChip(
                        time = remindAt,
                        isPast = remindAt.isPastReminder(),
                        onSelect = { remindMinutes = it.toSecondOfDay() / 60 },
                    )
                }
            }
        }
    }
}
