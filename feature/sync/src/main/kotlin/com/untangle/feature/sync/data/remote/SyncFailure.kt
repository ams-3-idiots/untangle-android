package com.untangle.feature.sync.data.remote

import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.sync.data.remote.dto.SyncErrorResponse
import kotlinx.serialization.json.Json
import java.io.IOException

/**
 * 한 행의 요청이 실패한 이유. 상태 코드 하나가 두 가지 이상을 뜻하는 것은 409뿐이라 본문을 여는
 * 자리도 거기 하나다 — 401 은 서버 계약이 "본문 형식에 의존하지 않음"으로 못박았다.
 */
internal enum class SyncFailure {
    /** 401. 토큰 갱신은 `core:network` 의 Authenticator 가 이미 시도한 뒤다. 실행 전체를 멈춘다. */
    Unauthorized,

    /** 404. 로컬을 지우지 않고 서버 미저장으로 되돌려 다음 실행에서 생성 경로로 보낸다. */
    NotFound,

    /** 409 `TASK_ALREADY_EXISTS`. 새 UUID 로 다시 만들지 않고 상세를 읽어 수정 경로로 넘긴다. */
    AlreadyExists,

    /** 409 `PARENT_DELETED`·`TASK_DELETED`. 기기에도 삭제를 반영하고 다시 올리지 않는다. */
    RemotelyDeleted,

    /** 409 인데 본문에서 코드를 읽지 못했다. 어느 갈래인지 모르는 채 지우거나 다시 만들지 않는다. */
    UnclassifiedConflict,

    /** 409 `RECORD_CONTENT_CONFLICT`. 같은 id 에 다른 내용이다. 새 id 로 우회하지 않는다. */
    RecordContentConflict,

    /** 412. 기기 값을 그대로 두고 보류한다. 회수는 revision 재조회 뒤 다음 실행이 한다. */
    RevisionConflict,

    /** 422. 같은 요청을 다시 보내지 않는다. 값을 임의로 잘라 재전송하지 않는다. */
    Unprocessable,

    /** 428. 저장된 revision 을 다시 확인해 `If-Match` 를 붙인다. 없으면 생성 경로다. */
    RevisionRequired,

    /** 5xx·전송 실패. 같은 id 와 같은 값으로 다음 실행에서 다시 보낸다. */
    Transient,

    /** 위 어디에도 들지 않는 실패. 그 행만 보류한다. */
    Unexpected,
    ;

    internal companion object {
        const val CODE_ALREADY_EXISTS = "TASK_ALREADY_EXISTS"
        const val CODE_PARENT_DELETED = "PARENT_DELETED"
        const val CODE_TASK_DELETED = "TASK_DELETED"
        const val CODE_RECORD_CONTENT_CONFLICT = "RECORD_CONTENT_CONFLICT"
    }
}

/**
 * 실패 번역의 **단일 지점**. `checkResponse` 가 던진 것과 전송 실패를 여기서만 갈라, 다른 자리에서
 * 에러를 삼키거나 번역하지 않는다.
 */
internal fun Throwable.toSyncFailure(json: Json): SyncFailure = when (this) {
    is IOException -> SyncFailure.Transient
    is HttpResponseException -> when {
        rawCode == 401 -> SyncFailure.Unauthorized
        rawCode == 404 -> SyncFailure.NotFound
        rawCode == 409 -> conflictFailure(json)
        rawCode == 412 -> SyncFailure.RevisionConflict
        rawCode == 422 -> SyncFailure.Unprocessable
        rawCode == 428 -> SyncFailure.RevisionRequired
        rawCode >= 500 -> SyncFailure.Transient
        else -> SyncFailure.Unexpected
    }
    else -> SyncFailure.Unexpected
}

/** 원본 에러 본문은 `core:network` 가 `cause?.message` 로 가공 없이 운반한다. */
private fun HttpResponseException.conflictFailure(json: Json): SyncFailure {
    val body = cause?.message ?: return SyncFailure.UnclassifiedConflict
    val code = runCatching { json.decodeFromString<SyncErrorResponse>(body).code }.getOrNull()
    return when (code) {
        SyncFailure.CODE_ALREADY_EXISTS -> SyncFailure.AlreadyExists
        SyncFailure.CODE_PARENT_DELETED, SyncFailure.CODE_TASK_DELETED -> SyncFailure.RemotelyDeleted
        SyncFailure.CODE_RECORD_CONTENT_CONFLICT -> SyncFailure.RecordContentConflict
        else -> SyncFailure.UnclassifiedConflict
    }
}
