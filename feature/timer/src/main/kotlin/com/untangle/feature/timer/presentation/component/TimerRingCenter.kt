package com.untangle.feature.timer.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

private val ENDS_AT_HEIGHT = 20.dp
private val ENDS_AT_ICON_SIZE = 16.dp

/** 48sp Medium에 맞는 타이포 슬롯이 없어 display1에서 파생한다 — 패밀리·자간은 물려받는다. */
private val remainingTimeStyle: TextStyle
    @Composable get() = UntangleTheme.typography.display1.copy(
        fontWeight = FontWeight.Medium,
        fontSize = 48.sp,
        lineHeight = 58.sp,
    )

@Composable
internal fun TimerRingCenter(
    remainingText: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    endsAtLabel: String? = null,
    pausedLabel: String? = null,
) {
    Layout(
        modifier = modifier,
        content = {
            Text(
                text = remainingText,
                style = remainingTimeStyle,
                color = UntangleTheme.colors.label.strong,
                modifier = if (onClick == null) {
                    Modifier
                } else {
                    Modifier.pressScaleClickable(onClick = onClick)
                },
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (endsAtLabel != null) {
                    Spacer(Modifier.height(UntangleTheme.dimens.space2))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
                        modifier = Modifier.height(ENDS_AT_HEIGHT),
                    ) {
                        Icon(
                            imageVector = UntangleIcons.Alarm,
                            contentDescription = null,
                            tint = UntangleTheme.colors.label.secondary,
                            modifier = Modifier.size(ENDS_AT_ICON_SIZE),
                        )
                        Text(
                            text = endsAtLabel,
                            style = UntangleTheme.typography.label1,
                            color = UntangleTheme.colors.label.secondary,
                        )
                    }
                }
                if (pausedLabel != null) {
                    Spacer(Modifier.height(UntangleTheme.dimens.space1))
                    Text(
                        text = pausedLabel,
                        style = UntangleTheme.typography.caption1,
                        color = UntangleTheme.colors.label.secondary,
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val time = measurables[0].measure(childConstraints)
        val labels = measurables[1].measure(childConstraints)
        val width = maxOf(time.width, labels.width).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = (time.height + labels.height * 2).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            val timeTop = (height - time.height) / 2
            time.placeRelative((width - time.width) / 2, timeTop)
            labels.placeRelative((width - labels.width) / 2, timeTop + time.height)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerRingCenterPreview() {
    UntangleTheme {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space4),
            modifier = Modifier
                .background(UntangleTheme.colors.background.gray)
                .padding(UntangleTheme.dimens.space4),
        ) {
            // 숫자 아래 줄이 링 안에 들어가는지는 링과 함께 봐야 보인다.
            TimerRing(progress = 0.4f, color = UntangleTheme.colors.primary.strong) {
                TimerRingCenter(
                    remainingText = "18:42",
                    modifier = Modifier.align(Alignment.Center),
                    endsAtLabel = "오후 3:20",
                )
            }
            TimerRingCenter(remainingText = "18:42", pausedLabel = "일시 정지됨")
        }
    }
}
