package com.untangle.feature.plan

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.plan.presentation.PlanScreen
import com.untangle.feature.plan.presentation.PlanViewModel
import com.untangle.core.navigation.PlanRoute as PlanNavKey

@Composable
fun PlanRoute(
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    val activity = checkNotNull(LocalActivity.current as? ComponentActivity)
    // 탭 전환이 이 entry를 pop하므로 entry 범위 owner면 탭 왕복마다 VM이 새로 만들어진다 — Activity 범위로 둔다.
    hiltViewModel<PlanViewModel>(viewModelStoreOwner = activity)

    PlanScreen()
}

fun EntryProviderScope<NavKey>.planEntry(
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<PlanNavKey> { PlanRoute(onShowSnackbar = onShowSnackbar) }
}
