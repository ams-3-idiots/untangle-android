package com.untangle.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 정합 정본: Figma [Component] Sheet/Add `2273:77005`.
 * 제목·메모 초안은 시트 안 `rememberSaveable`이 쥐고 [onSubmit]으로만 나간다.
 * [overlay]는 이 시트 window 안에서 그려지며, 그 위에 띄운 시트가 닫힐 때 받은 콜백을 부르면
 * 이 window가 포커스를 되찾은 뒤 제목에 키보드를 다시 붙인다.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddTaskSheet(
    minutes: Int?,
    onMinutesChange: (Int?) -> Unit,
    onSubmit: (title: String, memo: String) -> Unit,
    onDismiss: () -> Unit,
    showSubmitButton: Boolean,
    leadingChip: (@Composable () -> Unit)? = null,
    overlay: @Composable (refocusTitle: () -> Unit) -> Unit = {},
) {
    var titleDraft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var memoDraft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var memoVisible by rememberSaveable { mutableStateOf(false) }

    // 시트는 펼친 채 시작하고, 위치는 키보드 진행률에 묶어 함께 오르내린다 — 시트 자체 애니메이션 도중
    // IME가 움직이면 앵커가 매 프레임 바뀌어 애니메이션이 재시작만 반복되고 시트가 키보드에 가려진다.
    val ride = remember { ImeRide() }
    val density = LocalDensity.current
    val sheetState = remember {
        SheetState(
            skipPartiallyExpanded = true,
            positionalThreshold = { with(density) { 56.dp.toPx() } },
            velocityThreshold = { with(density) { 125.dp.toPx() } },
            initialValue = SheetValue.Expanded,
            confirmValueChange = { it != SheetValue.Hidden || !ride.startExit() },
        )
    }
    val titleFocus = remember { FocusRequester() }
    val memoFocus = remember { FocusRequester() }
    // 칩 탭만 세우는 1회성 요청 — memoVisible을 키로 쓰면 구성 변경 복원 때도 발화해 제목 포커스와 경합한다.
    var pendingMemoFocus by remember { mutableStateOf(false) }
    var pendingTitleFocus by remember { mutableStateOf(true) }

    LaunchedEffect(pendingMemoFocus) {
        if (pendingMemoFocus) {
            memoFocus.requestFocus()
            pendingMemoFocus = false
        }
    }

    val submit = {
        val trimmed = titleDraft.text.trim()
        if (trimmed.isNotEmpty()) onSubmit(trimmed, memoDraft.text)
    }

    val dimens = UntangleTheme.dimens
    UntangleBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.graphicsLayer { translationY = size.height * ride.hiddenFraction() },
        contentPadding = PaddingValues(start = dimens.space6, end = dimens.space6, top = dimens.space5),
        showDragHandle = false,
        // 배경 어둡기도 같은 진행률을 따른다 — 시트보다 먼저 깔리거나 늦게 걷히지 않게.
        scrimColor = UntangleTheme.colors.scrim.let { it.copy(alpha = it.alpha * (1f - ride.hiddenFraction())) },
    ) {
        // 핸들은 이 시트의 window 안에서 읽는다 — 바깥에서 읽으면 메인 window를 가리킨다.
        val keyboard = LocalSoftwareKeyboardController.current
        val windowInfo = LocalWindowInfo.current
        val focusManager = LocalFocusManager.current
        val ime = WindowInsets.ime
        val imeTarget = WindowInsets.imeAnimationTarget
        val sheetDensity = LocalDensity.current
        SideEffect { ride.bind(ime, imeTarget, sheetDensity) }
        LaunchedEffect(Unit) {
            // ponytail: IME가 끝내 오지 않으면(하드웨어 키보드) 이 시간 뒤 시트가 튀어나온다.
            withTimeoutOrNull(IME_ENTER_TIMEOUT_MS) { snapshotFlow { ride.entered() }.first { it } }
            ride.phase = ImeRide.Phase.Idle
        }
        LaunchedEffect(ride.phase) {
            if (ride.phase == ImeRide.Phase.Exit) {
                keyboard?.hide()
                focusManager.clearFocus(force = true)
                snapshotFlow { ride.imeBottom() }.first { it == 0 }
                onDismiss()
            }
        }
        LaunchedEffect(pendingTitleFocus) {
            if (pendingTitleFocus) {
                // 이 창이 포커스를 얻은 뒤에 요청해야 키보드가 이 창에 붙는다(처음 열 때와 위에 띄운 창이 닫힐 때).
                snapshotFlow { windowInfo.isWindowFocused }.first { it }
                titleFocus.requestFocus()
                keyboard?.show()
                pendingTitleFocus = false
            }
        }

        AddTaskSheetContent(
            title = titleDraft,
            onTitleChange = { titleDraft = it },
            memo = memoDraft,
            onMemoChange = { memoDraft = it },
            memoVisible = memoVisible,
            onMemoToggle = {
                memoVisible = !memoVisible
                // 접을 때 포커스를 제목으로 넘긴다 — 사라진 필드와 함께 포커스를 죽이면 IME가 접혔다 다시 올라온다.
                if (memoVisible) pendingMemoFocus = true else titleFocus.requestFocus()
            },
            titleFocus = titleFocus,
            memoFocus = memoFocus,
            minutes = minutes,
            onMinutesChange = onMinutesChange,
            showSubmitButton = showSubmitButton,
            leadingChip = leadingChip,
            onSubmit = submit,
        )
        overlay { pendingTitleFocus = true }
    }
}

private const val IME_ENTER_TIMEOUT_MS = 1_000L

/** 시트를 키보드 높이 진행률만큼 화면 아래로 밀어 둔다. 진입·퇴장 동안만 쓰고 그 사이에는 0이다. */
private class ImeRide {
    enum class Phase { Enter, Idle, Exit }

    var phase by mutableStateOf(Phase.Enter)
    // 상태로 둔다 — 시트 바깥(배경 어둡기)도 이 값을 읽어 다시 그려야 한다.
    private var ime by mutableStateOf<WindowInsets?>(null)
    private var target by mutableStateOf<WindowInsets?>(null)
    private var density by mutableStateOf<Density?>(null)
    private var exitFrom = 0

    fun bind(ime: WindowInsets, target: WindowInsets, density: Density) {
        this.ime = ime
        this.target = target
        this.density = density
    }

    fun imeBottom(): Int = density?.let { ime?.getBottom(it) } ?: 0
    private fun targetBottom(): Int = density?.let { target?.getBottom(it) } ?: 0

    fun entered(): Boolean = targetBottom().let { it > 0 && imeBottom() >= it }

    /** 키보드가 떠 있으면 키보드와 함께 내려가는 퇴장을 시작하고 true. 아니면 시트 기본 닫힘에 맡긴다. */
    fun startExit(): Boolean {
        if (phase == Phase.Exit) return true
        val from = imeBottom()
        if (from == 0) return false
        exitFrom = from
        phase = Phase.Exit
        return true
    }

    fun hiddenFraction(): Float = when (phase) {
        Phase.Idle -> 0f
        Phase.Enter -> targetBottom().let { if (it == 0) 1f else 1f - (imeBottom().toFloat() / it).coerceIn(0f, 1f) }
        Phase.Exit -> 1f - (imeBottom().toFloat() / exitFrom).coerceIn(0f, 1f)
    }
}

@Composable
private fun AddTaskSheetContent(
    title: TextFieldValue,
    onTitleChange: (TextFieldValue) -> Unit,
    memo: TextFieldValue,
    onMemoChange: (TextFieldValue) -> Unit,
    memoVisible: Boolean,
    onMemoToggle: () -> Unit,
    titleFocus: FocusRequester,
    memoFocus: FocusRequester,
    minutes: Int?,
    onMinutesChange: (Int?) -> Unit,
    showSubmitButton: Boolean,
    leadingChip: (@Composable () -> Unit)?,
    onSubmit: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val titleStyle = UntangleTheme.typography.title2

    Column(modifier = Modifier.imePadding().padding(bottom = dimens.space4)) {
        UntangleTextField(
            value = title,
            onValueChange = onTitleChange,
            placeholder = stringResource(R.string.ui_add_sheet_title_placeholder),
            textStyle = titleStyle.copy(fontWeight = FontWeight.Medium, color = colors.label.strong),
            placeholderStyle = titleStyle.copy(fontWeight = FontWeight.Normal),
            backgroundColor = Color.Transparent,
            contentPadding = PaddingValues(0.dp),
            cursorColor = colors.label.strong,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            focusRequester = titleFocus,
            modifier = Modifier.fillMaxWidth().heightIn(min = dimens.space8),
        )

        // 메모는 Enter = 줄바꿈 — 제목과 달리 IME Done 액션을 주지 않는다.
        if (memoVisible) {
            Spacer(Modifier.height(dimens.space1))
            UntangleTextField(
                value = memo,
                onValueChange = onMemoChange,
                placeholder = stringResource(R.string.ui_memo_label),
                textStyle = UntangleTheme.typography.body2.copy(color = colors.label.neutral),
                backgroundColor = Color.Transparent,
                contentPadding = PaddingValues(0.dp),
                singleLine = false,
                focusRequester = memoFocus,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(if (memoVisible) dimens.space2 else dimens.space5))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.space2),
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                if (leadingChip != null) item { leadingChip() }
                item {
                    EstimatePickerChip(minutes = minutes, reflectValue = true, onSelect = onMinutesChange)
                }
                item {
                    MemoToggleChip(hasMemo = memoVisible || memo.text.isNotBlank(), onClick = onMemoToggle)
                }
            }
            if (showSubmitButton) {
                UntangleIconButton(
                    icon = UntangleIcons.Send,
                    onClick = onSubmit,
                    contentDescription = stringResource(R.string.ui_cd_add),
                    style = UntangleIconButtonStyle.Solid,
                    enabled = title.text.isNotBlank(),
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun AddTaskSheetEmptyPreview() {
    UntangleTheme {
        Column(modifier = Modifier.padding(horizontal = UntangleTheme.dimens.space6)) {
            AddTaskSheetContent(
                title = TextFieldValue(),
                onTitleChange = {},
                memo = TextFieldValue(),
                onMemoChange = {},
                memoVisible = false,
                onMemoToggle = {},
                titleFocus = remember { FocusRequester() },
                memoFocus = remember { FocusRequester() },
                minutes = null,
                onMinutesChange = {},
                showSubmitButton = false,
                leadingChip = null,
                onSubmit = {},
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun AddTaskSheetFilledPreview() {
    UntangleTheme {
        Column(modifier = Modifier.padding(horizontal = UntangleTheme.dimens.space6)) {
            AddTaskSheetContent(
                title = TextFieldValue("은행 들르기"),
                onTitleChange = {},
                memo = TextFieldValue("신분증 챙기기"),
                onMemoChange = {},
                memoVisible = true,
                onMemoToggle = {},
                titleFocus = remember { FocusRequester() },
                memoFocus = remember { FocusRequester() },
                minutes = 30,
                onMinutesChange = {},
                showSubmitButton = true,
                leadingChip = {
                    AttributeChip(
                        label = "오늘 오후 2:00",
                        icon = UntangleIcons.Calendar,
                        onClick = {},
                        background = UntangleTheme.colors.background.gray,
                        contentColor = UntangleTheme.colors.label.neutral,
                        textStyle = UntangleTheme.typography.label1,
                    )
                },
                onSubmit = {},
            )
        }
    }
}
