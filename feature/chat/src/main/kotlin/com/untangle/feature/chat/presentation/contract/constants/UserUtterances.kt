package com.untangle.feature.chat.presentation.contract.constants

// 사용자 말풍선으로 남고 그대로 서버로 가는 문구 — 화면이 아니라 여기서 만든다(전송값 = 표시값).

internal fun dumpSavedText(titles: List<String>): String = "${titles.joinToString(", ")} 저장했어"

internal fun splitRequestText(title: String): String = "$title 쪼개줘"

internal fun regenerateSplitText(title: String): String = "$title 더 쪼개줘"
