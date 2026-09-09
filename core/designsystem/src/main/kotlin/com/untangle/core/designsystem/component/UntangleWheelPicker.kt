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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import kotlin.math.abs
import kotlinx.coroutines.launch

private val WHEEL_ITEM_HEIGHT = 36.dp
private val WHEEL_DEFAULT_HEIGHT = 220.dp

/** 여러 열을 나란히 세울 때 부모가 하이라이트 띠를 그리도록 내주는 높이. */
val UntangleWheelItemHeight: Dp get() = WHEEL_ITEM_HEIGHT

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
    itemContent: @Composable (item: T, isSelected: Boolean) -> Unit,
) {
    val colors = UntangleTheme.colors
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var selectedIndex by remember { mutableIntStateOf(items.indexOf(selected).coerceAtLeast(0)) }
    var containerCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    LaunchedEffect(Unit) {
        listState.scrollToItem(items.indexOf(selected).coerceAtLeast(0))
    }

    // 확정은 스크롤이 멎은 뒤 한 번뿐이다 — 지나가는 항목마다 통보하면 탭 한 번이 중간값으로
    // 확정되고(팝업이 그 값에서 닫힌다), 소비자는 애니메이션 프레임 수만큼 상태를 갱신한다.
    LaunchedEffect(listState) {
        var moved = false
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) {
                moved = true
            } else if (moved) {
                moved = false
                items.getOrNull(selectedIndex)?.let(onSelect)
            }
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val pickerHeight = if (constraints.maxHeight == Constraints.Infinity) {
            WHEEL_DEFAULT_HEIGHT
        } else {
            with(density) { constraints.maxHeight.toDp() }
        }
        val edgePadding = ((pickerHeight - WHEEL_ITEM_HEIGHT) / 2).coerceAtLeast(0.dp)
        // 페이드는 여백 전체가 아니라 가장자리 한 칸 반만 덮는다 — 여백만큼 덮으면 바로 옆 항목까지
        // 배경색에 묻혀 읽히지 않는다.
        val fadeHeight = edgePadding.coerceAtMost(WHEEL_ITEM_HEIGHT * 1.5f)
        val halfItemPx = with(density) { (WHEEL_ITEM_HEIGHT / 2).toPx() }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(pickerHeight)
                .onGloballyPositioned { containerCoordinates = it },
        ) {
            // 열이 여럿이면 띠가 열마다 끊겨 보인다 — 그때는 부모가 하나로 그린다.
            if (showHighlight) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .height(WHEEL_ITEM_HEIGHT)
                        .clip(UntangleTheme.shapes.sm)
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
                            .height(WHEEL_ITEM_HEIGHT)
                            .pointerInput(index) {
                                detectTapGestures(
                                    onTap = { scope.launch { listState.animateScrollToItem(index) } },
                                )
                            }
                            .onGloballyPositioned { coordinates ->
                                val container = containerCoordinates ?: return@onGloballyPositioned
                                val itemCenterY = coordinates.boundsInRoot().center.y
                                val containerCenterY = container.boundsInRoot().center.y
                                if (abs(itemCenterY - containerCenterY) <= halfItemPx) {
                                    selectedIndex = index
                                }
                            },
                    ) {
                        itemContent(item, index == selectedIndex)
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
                            colors = listOf(colors.background.basic, colors.background.basic.copy(alpha = 0f)),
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
                            colors = listOf(colors.background.basic.copy(alpha = 0f), colors.background.basic),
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
