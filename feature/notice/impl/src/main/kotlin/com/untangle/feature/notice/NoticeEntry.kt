package com.untangle.feature.notice

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.feature.notice.api.NoticeRoute as NoticeNavKey

fun EntryProviderScope<NavKey>.noticeEntry(navigator: Navigator) {
    entry<NoticeNavKey> {
        NoticeRoute(onBack = navigator::goBack)
    }
}
