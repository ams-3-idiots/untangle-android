package com.untangle.feature.notice.data.local

import com.untangle.core.cache.CacheCleaner
import javax.inject.Inject

internal class NoticeStorageCleaner @Inject constructor(
    private val noticeLocalStore: NoticeLocalStore,
) : CacheCleaner {

    override suspend fun clear() {
        noticeLocalStore.clear()
    }
}
