package com.untangle.feature.settings.domain.model

/** 연동을 끌 때 지울 일정 사본. [FROM_NOW]는 지금 시각부터 시작하는 것만 지우고 이미 시작한 것을 남긴다. */
internal enum class UnlinkScope { FROM_NOW, ALL }
