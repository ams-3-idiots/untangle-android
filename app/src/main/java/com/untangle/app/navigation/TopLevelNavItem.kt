package com.untangle.app.navigation

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.key.TopLevelRoute
import com.untangle.core.navigation.key.TodoRoute
import untangle.ai.kr.R

/** 하단 바 탭 목적지의 UI 정보. */
internal data class TopLevelNavItem(
    // UntangleIcons의 getter가 @Composable(vectorResource)이라 최상위 val 초기화에서 부를 수 없어 람다로 둔다.
    val icon: @Composable () -> ImageVector,
    @param:StringRes val labelTextId: Int,
)

/** 하단 바 탭 목적지와 그 UI 정보. 순서가 바의 순서다. 채팅은 탭이 아니라 오버레이라 여기 없다. */
internal val TOP_LEVEL_NAV_ITEMS: Map<TopLevelRoute, TopLevelNavItem> = mapOf(
    TodoRoute to TopLevelNavItem(icon = { UntangleIcons.Checkboard }, labelTextId = R.string.app_bottom_bar_label_todo),
    PlanRoute() to TopLevelNavItem(icon = { UntangleIcons.Calendar }, labelTextId = R.string.app_bottom_bar_label_plan),
)
