package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxShape
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonShape
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.EstimatePickerChip
import com.untangle.core.ui.component.MemoToggleChip
import com.untangle.core.ui.component.UntangleDetailSheet
import com.untangle.core.ui.component.UntangleInputBar
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.presentation.TodoContract
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddTodoSheet(
    onSubmit: (title: String, minutes: Int?, memo: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    var titleDraft by rememberSaveable { mutableStateOf("") }
    var memoDraft by rememberSaveable { mutableStateOf("") }
    var minutesDraft by rememberSaveable { mutableStateOf<Int?>(null) }
    var memoVisible by rememberSaveable { mutableStateOf(false) }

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

    UntangleBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.imePadding()) {
            Text(
                text = stringResource(R.string.todo_add_sheet_title),
                style = UntangleTheme.typography.title2,
                color = colors.label.strong,
            )
            Spacer(Modifier.height(dimens.space4))

            // controlled 모드는 self-clear가 없어 전송 시 호출부가 비운다.
            UntangleInputBar(
                value = titleDraft,
                onValueChange = { titleDraft = it },
                onSend = { title ->
                    onSubmit(title, minutesDraft, memoDraft)
                    titleDraft = ""
                    memoDraft = ""
                },
                placeholder = stringResource(R.string.todo_add_sheet_title_placeholder),
                focusRequester = titleFocus,
            )

            // 메모는 Enter = 줄바꿈 — 제목과 달리 IME Done 액션을 주지 않는다.
            if (memoVisible) {
                Spacer(Modifier.height(dimens.space2))
                UntangleTextField(
                    value = memoDraft,
                    onValueChange = { memoDraft = it },
                    placeholder = stringResource(R.string.todo_add_sheet_memo_placeholder),
                    textStyle = UntangleTheme.typography.body2.copy(color = colors.label.normal),
                    shape = UntangleTheme.shapes.md,
                    backgroundColor = colors.background.gray,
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
                    hasMemo = memoVisible || memoDraft.isNotBlank(),
                    onClick = {
                        memoVisible = !memoVisible
                        if (memoVisible) pendingMemoFocus = true else titleFocus.requestFocus()
                    },
                )
            }
        }
    }
}
