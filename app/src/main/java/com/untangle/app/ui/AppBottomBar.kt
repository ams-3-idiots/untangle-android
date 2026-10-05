package com.untangle.app.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation3.runtime.NavKey
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.navigation.ChatRoute
import com.untangle.core.navigation.PlanRoute
import com.untangle.core.navigation.TodoRoute
import untangle.ai.kr.R

@Composable
internal fun AppBottomBar(
    topKey: NavKey?,
    onNavigate: (NavKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val lineColor = colors.line.normal
    NavigationBar(
        modifier = modifier.drawWithContent {
            drawContent()
            drawRect(lineColor, size = Size(size.width, dimens.hairline.toPx()))
        },
        containerColor = colors.background.basic,
    ) {
        // Checkboard 드로어블은 20dp 뷰포트라 Figma의 24 프레임에 맞춰 키운다.
        BarItem(
            selected = topKey == TodoRoute,
            onClick = { onNavigate(TodoRoute) },
            label = stringResource(R.string.app_bottom_bar_label_todo),
            icon = {
                Icon(UntangleIcons.Checkboard, contentDescription = null, modifier = Modifier.size(dimens.space6))
            },
        )
        BarItem(
            selected = topKey == PlanRoute,
            onClick = { onNavigate(PlanRoute) },
            label = stringResource(R.string.app_bottom_bar_label_plan),
            icon = { Icon(UntangleIcons.Calendar, contentDescription = null) },
        )
        val chatLabel = stringResource(R.string.app_bottom_bar_label_chat)
        val openChat = { onNavigate(ChatRoute(source = "fab")) }
        BarItem(
            // 오버레이를 여는 버튼이라 선택되지 않는다.
            selected = false,
            onClick = openChat,
            label = chatLabel,
            // M3는 아이콘 높이로 표시기 높이를 잡아 라벨을 내리므로, 레이아웃은 다른 아이콘과 같은 24로 두고 32로 넘쳐 그린다.
            icon = {
                TangleFace(
                    eyesUp = true,
                    modifier = Modifier
                        .size(dimens.space6)
                        .wrapContentSize(unbounded = true)
                        .clip(CircleShape),
                    size = dimens.space8,
                )
            },
            // NavigationBarItem이 붙이는 Tab 역할과 "선택되지 않음" 낭독을 지운다. testTag가 지워지지 않게 바깥에 둔다.
            modifier = Modifier
                .testTag(CHAT_FAB_TEST_TAG)
                .clearAndSetSemantics {
                    role = Role.Button
                    contentDescription = chatLabel
                    onClick { openChat(); true }
                },
        )
    }
}

@Composable
private fun RowScope.BarItem(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = icon,
        modifier = modifier,
        label = { Text(label, style = UntangleTheme.typography.caption1) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = colors.label.strong,
            selectedTextColor = colors.label.strong,
            unselectedIconColor = colors.label.strong,
            unselectedTextColor = colors.label.strong,
            indicatorColor = colors.line.normal,
        ),
    )
}

/** `BaselineProfileGenerator.kt`가 이 문자열을 하드코딩으로 복제한다 — 리네임 시 동반 수정. */
private const val CHAT_FAB_TEST_TAG = "chat_fab"

@Preview(showBackground = true)
@Composable
private fun AppBottomBarPreview() {
    UntangleTheme {
        AppBottomBar(topKey = TodoRoute, onNavigate = {})
    }
}
