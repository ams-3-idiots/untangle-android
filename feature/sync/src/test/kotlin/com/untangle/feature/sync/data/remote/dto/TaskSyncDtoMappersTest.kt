package com.untangle.feature.sync.data.remote.dto

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.model.TaskEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Test

class TaskSyncDtoMappersTest {

    @Test
    fun toEntityOrNull_normalizesOffsetTimestampsToTheRoomUtcMillisFormat() {
        val entity = dto(
            createdAt = "2026-09-22T10:00:00+09:00",
            updatedAt = "2026-09-22T10:30:00+09:00",
            completedAt = "2026-09-22T10:30:00+09:00",
        ).toEntityOrNull(existing = null)!!

        // 사전순 = 시간순이 정렬의 전제라 포맷이 갈리면 홈과 보관함의 순서가 조용히 틀어진다.
        assertThat(entity.createdAt).isEqualTo("2026-09-22T01:00:00.000Z")
        assertThat(entity.updatedAt).isEqualTo("2026-09-22T01:30:00.000Z")
        assertThat(entity.completedAt).isEqualTo("2026-09-22T01:30:00.000Z")
    }

    @Test
    fun toEntityOrNull_keepsLocalColumnsTheServerDoesNotKnowAbout() {
        val existing = entity().copy(
            dueDate = "2026-09-30",
            dueTime = "18:00",
            reminderMinutesBefore = 30,
            sourceExcerpt = "원문 일부",
            editedAt = "2026-09-21T00:00:00.000Z",
        )

        val applied = dto().toEntityOrNull(existing)!!

        // 이번 계약의 범위 밖이라 서버가 값을 모른다 — 응답을 반영하면서 null 로 덮으면 기기에만
        // 있던 값이 사라진다.
        assertThat(applied.dueDate).isEqualTo("2026-09-30")
        assertThat(applied.dueTime).isEqualTo("18:00")
        assertThat(applied.reminderMinutesBefore).isEqualTo(30)
        assertThat(applied.sourceExcerpt).isEqualTo("원문 일부")
        assertThat(applied.editedAt).isEqualTo("2026-09-21T00:00:00.000Z")
    }

    @Test
    fun toEntityOrNull_takesPlannedTimeFromTheServerAndNeverFromTheExistingRow() {
        val existing = entity().copy(plannedFor = "2026-09-22", plannedTime = "09:30")

        assertThat(dto(plannedFor = "2026-09-23", plannedTime = "14:30").toEntityOrNull(existing)!!.plannedTime)
            .isEqualTo("14:30")
        assertThat(dto(plannedFor = "2026-09-23", plannedTime = null).toEntityOrNull(existing)!!.plannedTime)
            .isNull()
        assertThat(dto(plannedFor = "2026-09-23", plannedTime = "14:30").toEntityOrNull(existing = null)!!.plannedTime)
            .isEqualTo("14:30")
    }

    @Test
    fun toEntityOrNull_usesLocalDefaultsWhenTheRowIsNewToThisDevice() {
        val applied = dto().toEntityOrNull(existing = null)!!

        assertThat(applied.dueDate).isNull()
        assertThat(applied.sourceExcerpt).isNull()
        assertThat(applied.editedAt).isNull()
    }

    @Test
    fun toEntityOrNull_holdsTheRowWhenFocusedSecondsWouldNotFitRoomsIntColumn() {
        val tooLarge = Int.MAX_VALUE.toLong() + 1

        // 잘라서 저장하면 누적 집중 시간이 조용히 틀어진다 — 적용하지 않는 쪽을 고른다.
        assertThat(dto(focusedSeconds = tooLarge).toEntityOrNull(existing = null)).isNull()
        assertThat(dto(focusedSeconds = Int.MAX_VALUE.toLong()).toEntityOrNull(existing = null))
            .isNotNull()
    }

    @Test
    fun toEntityOrNull_holdsTheRowWhenARequiredFieldOrTimestampCannotBeRead() {
        assertThat(dto(id = null).toEntityOrNull(existing = null)).isNull()
        assertThat(dto(title = null).toEntityOrNull(existing = null)).isNull()
        assertThat(dto(status = null).toEntityOrNull(existing = null)).isNull()
        assertThat(dto(sortOrder = null).toEntityOrNull(existing = null)).isNull()
        assertThat(dto(createdAt = "어제").toEntityOrNull(existing = null)).isNull()
        // 읽지 못한 삭제 시각을 null 로 접으면 지워진 행이 살아 있는 행으로 돌아온다.
        assertThat(dto(deletedAt = "어제").toEntityOrNull(existing = null)).isNull()
    }

    @Test
    fun toPatchRequest_carriesEveryMutableFieldAndLeavesTheImmutableOnesOut() {
        val request = entity()
            .copy(status = "done", completedAt = ROOM_AT, plannedFor = "2026-09-22", plannedTime = "14:30")
            .toPatchRequest()

        // 서버 revision 이 우리가 아는 값과 같다는 전제 위에서 전부 싣는다 — 바뀐 필드를 추릴
        // 입력이 애초에 없다.
        assertThat(request.status).isEqualTo("done")
        assertThat(request.completedAt).isEqualTo(ROOM_AT)
        assertThat(request.focusedSeconds).isEqualTo(540L)
        assertThat(request.updatedAt).isEqualTo(ROOM_AT)
        assertThat(request.plannedTime).isEqualTo("14:30")
    }

    @Test
    fun toUpsertRequest_sendsTheStoredTimestampsUnchanged() {
        val request = entity().copy(plannedFor = "2026-09-22", plannedTime = "14:30")
            .toUpsertRequest(measurementStatus = "INSUFFICIENT_DATA")

        // 보내는 시점의 현재 시각으로 바꾸면 재시도마다 본문이 달라져 서버가 같은 요청으로
        // 알아보지 못한다.
        assertThat(request.createdAt).isEqualTo(ROOM_AT)
        assertThat(request.updatedAt).isEqualTo(ROOM_AT)
        assertThat(request.measurementStatus).isEqualTo("INSUFFICIENT_DATA")
        assertThat(request.plannedTime).isEqualTo("14:30")
    }

    @Test
    fun toPatchBody_dropsOnlyThePlannedTimeKeyWhenHeld() {
        val row = entity().copy(plannedFor = "2026-09-22", plannedTime = "14:30")

        val full = row.toPatchBody(json, withPlannedTime = true)
        val held = row.toPatchBody(json, withPlannedTime = false)

        assertThat(full["plannedFor"]).isEqualTo(JsonPrimitive("2026-09-22"))
        assertThat(full["plannedTime"]).isEqualTo(JsonPrimitive("14:30"))
        assertThat(held.containsKey("plannedTime")).isFalse()
        assertThat(held["memo"]).isEqualTo(JsonNull)
        assertThat(held["plannedFor"]).isEqualTo(JsonPrimitive("2026-09-22"))
        assertThat(held.keys).containsExactlyElementsIn(full.keys - "plannedTime")
    }

    @Test
    fun toPatchBody_sendsAnExplicitNullTimeWhenNotHeld() {
        val body = entity().copy(plannedFor = "2026-09-22", plannedTime = null)
            .toPatchBody(json, withPlannedTime = true)

        assertThat(body["plannedTime"]).isEqualTo(JsonNull)
    }

    private fun dto(
        id: String? = ID,
        title: String? = "발표 자료 초안 만들기",
        status: String? = "active",
        sortOrder: Long? = 1024,
        createdAt: String? = ROOM_AT,
        updatedAt: String? = ROOM_AT,
        deletedAt: String? = null,
        completedAt: String? = null,
        focusedSeconds: Long? = 540,
        plannedFor: String? = null,
        plannedTime: String? = null,
    ) = TaskDto(
        id = id,
        title = title,
        plannedFor = plannedFor,
        plannedTime = plannedTime,
        status = status,
        sortOrder = sortOrder,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        completedAt = completedAt,
        focusedSeconds = focusedSeconds,
        revision = 1,
    )

    private fun entity() = TaskEntity(
        id = ID,
        title = "발표 자료 초안 만들기",
        sortOrder = 1024,
        createdAt = ROOM_AT,
        updatedAt = ROOM_AT,
        focusedSeconds = 540,
    )

    private val json = Json { ignoreUnknownKeys = true }

    private companion object {
        const val ID = "f1506d62-f730-4c5c-8c11-e12ce895e471"
        const val ROOM_AT = "2026-09-22T01:00:00.000Z"
    }
}
