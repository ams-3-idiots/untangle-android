package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import kotlin.math.abs
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

private val WHEEL_DEFAULT_HEIGHT = 220.dp

/** 기본 항목 높이 — 부모가 하이라이트 띠를 그릴 때 쓴다. [itemHeight]를 넘긴 호출부는 그 값이 답이다. */
val UntangleWheelItemHeight: Dp
    @Composable get() = UntangleTheme.dimens.space9

/**
 * iOS 기본 휠과 같은 단일 열 피커. Figma [Window] Wheel `732:514`.
 * 라벨 포맷은 [itemContent] 슬롯이 결정한다 — designsystem은 값의 의미를 모른다.
 */
@Composable
fun <T> UntangleWheelPicker(
    items: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    showHighlight: Boolean = true,
    itemHeight: Dp = UntangleTheme.dimens.space9,
    fadeColor: Color = UntangleTheme.colors.background.basic,
    itemContent: @Composable (item: T, isSelected: Boolean) -> Unit,
) {
    val colors = UntangleTheme.colors
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    // 중앙 항목은 리스트가 이미 들고 있는 레이아웃 정보에서 파생한다 — 항목마다
    // `onGloballyPositioned`를 걸고 `boundsInRoot()`로 좌표를 변환하면 스크롤 중 매 프레임,
    // 보이는 항목 수만큼 그 계산이 돈다(두 열이면 두 배).
    val centeredIndex by remember(items) {
        derivedStateOf {
            val info = listState.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo
                .minByOrNull { abs(it.offset + it.size / 2 - center) }
                ?.index
                ?.coerceIn(items.indices)
                ?: 0
        }
    }

    // `LaunchedEffect(listState)`는 스크롤 상태가 그대로면 재시작되지 않아 최초 컴포지션의
    // 람다를 붙든다 — 그 람다가 캡처한 형제 열의 값은 진입 시점에 얼어붙는다.
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentItems by rememberUpdatedState(items)

    // 호출부가 고친 값이나 바꾼 목록도 따라간다 — 항목에 key가 없어 목록이 바뀌면 같은 칸 번호에 머문다.
    // 멈춘 자리를 알린 값이면 이미 그 자리라 움직이지 않는다.
    LaunchedEffect(selected, items) {
        val index = items.indexOf(selected).coerceAtLeast(0)
        if (index != centeredIndex) listState.scrollToItem(index)
    }

    // 통보는 스크롤이 멎을 때 한 번뿐이다. 스냅이 걸려 있어 멎은 자리는 언제나 띠 안이므로
    // 결과는 지나는 항목마다 알리는 것과 같고, 소비자가 프레임마다 상태를 갱신하지 않는다.
    // `drop(1)`은 진입 시점의 "멈춰 있음"을 버린다 — 그것까지 통보하면 초기 스크롤이 자리를
    // 잡기 전의 첫 항목이 확정돼 값이 한 번 비었다가 되돌아온다.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .filter { !it }
            .drop(1)
            .collect { currentItems.getOrNull(centeredIndex)?.let(currentOnSelect) }
    }

    BoxWithConstraints(modifier = modifier) {
        val pickerHeight = if (constraints.maxHeight == Constraints.Infinity) {
            WHEEL_DEFAULT_HEIGHT
        } else {
            with(density) { constraints.maxHeight.toDp() }
        }
        val edgePadding = ((pickerHeight - itemHeight) / 2).coerceAtLeast(0.dp)
        // 페이드는 여백 전체가 아니라 가장자리 한 칸 반만 덮는다 — 여백만큼 덮으면 바로 옆 항목까지
        // 배경색에 묻혀 읽히지 않는다.
        val fadeHeight = edgePadding.coerceAtMost(itemHeight * 1.5f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(pickerHeight),
        ) {
            // 열이 여럿이면 띠가 열마다 끊겨 보인다 — 그때는 부모가 하나로 그린다.
            if (showHighlight) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .height(itemHeight)
                        .clip(UntangleTheme.shapes.pill)
                        .background(colors.background.gray),
                )
            }

            LazyColumn(
                state = listState,
                flingBehavior = rememberSnapFlingBehavior(listState),
                contentPadding = PaddingValues(vertical = edgePadding),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(items) { index, item ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(itemHeight)
                            .pointerInput(index) {
                                detectTapGestures(
                                    onTap = { scope.launch { listState.animateScrollToItem(index) } },
                                )
                            },
                    ) {
                        itemContent(item, index == centeredIndex)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(fadeHeight)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(fadeColor, fadeColor.copy(alpha = 0f)),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(fadeHeight)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(fadeColor.copy(alpha = 0f), fadeColor),
                        ),
                    ),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleWheelPickerPreview() {
    UntangleTheme {
        val items = (1..8).toList()
        UntangleWheelPicker(
            items = items,
            selected = items[2],
            onSelect = {},
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
        ) { item, isSelected ->
            Text(
                text = item.toString(),
                style = if (isSelected) UntangleTheme.typography.subtitle1 else UntangleTheme.typography.body2,
                color = if (isSelected) UntangleTheme.colors.label.strong else UntangleTheme.colors.label.assistive,
            )
        }
    }
}
