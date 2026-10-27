package com.untangle.app.navigation

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.navigation3.runtime.NavKey
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.todo.api.TodoNavKey
import untangle.ai.kr.R

/** 하단 바 탭 목적지의 UI 정보. */
internal data class TopLevelNavItem(
    // UntangleIcons의 getter가 @Composable(vectorResource)이라 최상위 val 초기화에서 부를 수 없어 람다로 둔다.
    val icon: @Composable () -> ImageVector,
    @param:StringRes val labelTextId: Int,
    val keepIconColors: Boolean = false,
)

internal val TOP_LEVEL_NAV_ITEMS: Map<NavKey, TopLevelNavItem> = mapOf(
    TodoNavKey() to TopLevelNavItem(icon = { ImageVector.vectorResource(R.drawable.ic_tab_todo) }, labelTextId = R.string.app_bottom_bar_label_todo),
    PlanNavKey() to TopLevelNavItem(icon = { UntangleIcons.Calendar }, labelTextId = R.string.app_bottom_bar_label_plan),
    ChatNavKey() to TopLevelNavItem(
        icon = { UntangleIcons.TangleFace },
        labelTextId = R.string.app_bottom_bar_label_chat,
        keepIconColors = true,
    ),
)
