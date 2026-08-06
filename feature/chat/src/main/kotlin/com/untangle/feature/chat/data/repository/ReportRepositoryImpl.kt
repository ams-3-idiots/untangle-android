package com.untangle.feature.chat.data.repository

import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.feature.chat.data.remote.datasource.ReportRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.ReportRequest
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.repository.ReportRepository
import javax.inject.Inject

/**
 * Remote-only [ReportRepository] — fire-and-forget POST, no local cache. 도메인→DTO 매핑·단일 예외
 * 번역이 여기서 끝난다(behaviour pinned by ReportRepositoryImplTest).
 */
internal class ReportRepositoryImpl @Inject constructor(
    private val remote: ReportRemoteDataSource,
) : ReportRepository {

    override suspend fun submit(
        sessionId: String?,
        sessionText: String?,
        reportType: ReportType,
        content: String,
    ): Boolean {
        val request = ReportRequest(
            sessionId = sessionId,
            sessionText = sessionText?.take(20000),
            reportType = reportType.toWire(),
            // 서버는 빈 content를 거절한다 — 세부 입력이 없으면 유형 코드로 채운다(사람이 읽는
            // 라벨이 아니라 wire 코드다: 기기 언어가 신고 몸통을 바꾸면 안 된다).
            content = content.ifBlank { reportType.toWire() }.take(2000),
        )
        // 취소는 잡지 않는다([runCatchingCancellable]) — 화면을 떠난 것을 "전송 실패"로 접으면 이미
        // 죽은 스코프에 실패 스낵바가 예약된다. 나머지 세 계열(서버 거절·오프라인·역직렬화 등)은
        // 하나의 실패 신호로 수렴한다: UI가 스낵바 하나뿐이라(재시도 큐 없음) 구분할 소비자가 없다.
        return runCatchingCancellable { remote.submitReport(request) }
            .fold(onSuccess = { true }, onFailure = { false })
    }
}

/** Domain→wire: the stable API string for the report reason (explicit `when`, never `.name`). */
private fun ReportType.toWire(): String = when (this) {
    ReportType.INACCURATE -> "INACCURATE"
    ReportType.INCOMPLETE_RESPONSE -> "INCOMPLETE_RESPONSE"
    ReportType.CONTENT_REPORT -> "CONTENT_REPORT"
    ReportType.OTHER -> "OTHER"
}
