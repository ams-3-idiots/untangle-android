package com.untangle.core.deeplink

import android.net.Uri

/** 출처는 링크 문자열도 탭 키도 모른다. */
interface PlanLinks {
    fun today(source: Source.Widget): Uri

    fun add(source: Source.Widget): Uri

    fun task(taskId: String, isSample: Boolean, source: Source): Uri

    fun alarmUri(taskId: String): Uri

    /** 옛 알람을 취소하는 데에만 쓴다 — 지난 빌드가 예약한 문자열과 모든 ID 에서 같아야 취소가 성립한다. */
    fun legacyAlarmUri(taskId: String): Uri

    /** 새 형식과 옛 형식의 할 일 링크에서 할 일 ID 를 꺼낸다. 다른 링크이거나 ID 가 비면 null. */
    fun taskIdOf(uri: Uri): String?
}
