package com.untangle.feature.notice.data.local

import android.util.Log
import com.untangle.core.cache.CacheCleaner
import javax.inject.Inject

internal class NoticeStorageCleaner @Inject constructor(
    private val noticeLocalStore: NoticeLocalStore,
) : CacheCleaner {

    override suspend fun clear() {
        runCatching { noticeLocalStore.clear() }
            .onFailure { Log.w(TAG, "notice storage wipe failed", it) }
    }

    private companion object {
        const val TAG = "UntangleNotice"
    }
}
