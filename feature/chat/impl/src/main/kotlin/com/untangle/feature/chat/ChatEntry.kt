package com.untangle.feature.chat

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.chat.api.ChatNavKey

fun EntryProviderScope<NavKey>.chatEntry(onShowSnackbar: suspend (String, String?) -> Boolean) {
    entry<ChatNavKey>(clazzContentKey = { ChatNavKey::class.java.name }) { key ->
        ChatRoute(
            request = key.request,
            onShowSnackbar = onShowSnackbar,
        )
    }
}
