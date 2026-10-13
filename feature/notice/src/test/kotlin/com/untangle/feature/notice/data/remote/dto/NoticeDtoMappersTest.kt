package com.untangle.feature.notice.data.remote.dto

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.notice.domain.model.Notice
import com.untangle.feature.notice.domain.model.NoticeFetchFailureReason
import com.untangle.feature.notice.domain.model.NoticeFetchResult
import java.time.Instant
import kotlinx.serialization.json.Json
import org.junit.Test

class NoticeDtoMappersTest {

    @Test
    fun `null notices is an invalid response`() {
        assertThat(NoticeResponseDto(notices = null).toFetchResult()).isEqualTo(invalidResponse())
    }

    @Test
    fun `empty notices succeeds with an empty list`() {
        assertThat(NoticeResponseDto(notices = emptyList()).toFetchResult())
            .isEqualTo(NoticeFetchResult.Success(emptyList()))
    }

    @Test
    fun `nonempty notices with no valid item is an invalid response`() {
        val result = NoticeResponseDto(
            notices = listOf(NoticeDto(), validDto().copy(id = "bad"), validDto().copy(createdAt = "bad")),
        ).toFetchResult()

        assertThat(result).isEqualTo(invalidResponse())
    }

    @Test
    fun `partial response keeps valid items in their original order`() {
        val result = NoticeResponseDto(
            notices = listOf(
                validDto().copy(id = "bad"),
                validDto().copy(id = SECOND_ID, title = "second"),
                validDto().copy(createdAt = "bad"),
                validDto().copy(title = "first"),
                NoticeDto(),
            ),
        ).toFetchResult()

        assertThat(success(result).notices.map { it.id }).containsExactly(SECOND_ID, ID).inOrder()
        assertThat(success(result).notices.map { it.title }).containsExactly("second", "first").inOrder()
    }

    @Test
    fun `all valid items preserve every field and order`() {
        val result = NoticeResponseDto(
            notices = listOf(
                validDto().copy(title = " title ", body = "body\ntext", imageUrl = "https://example.com/a.png", personal = true),
                validDto().copy(id = SECOND_ID, title = "second", body = "second body", personal = false),
            ),
        ).toFetchResult()

        assertThat(success(result).notices).containsExactly(
            Notice(ID, " title ", "body\ntext", "https://example.com/a.png", Instant.parse(CREATED_AT), true),
            Notice(SECOND_ID, "second", "second body", null, Instant.parse(CREATED_AT), false),
        ).inOrder()
    }

    @Test
    fun `null optional fields map to domain defaults`() {
        assertThat(mapped(validDto())).isEqualTo(
            Notice(ID, "", "", null, Instant.parse(CREATED_AT), false),
        )
    }

    @Test
    fun `response and item DTO fields default to null`() {
        val dto = NoticeDto()

        assertThat(NoticeResponseDto().notices).isNull()
        assertThat(dto.id).isNull()
        assertThat(dto.title).isNull()
        assertThat(dto.body).isNull()
        assertThat(dto.imageUrl).isNull()
        assertThat(dto.createdAt).isNull()
        assertThat(dto.personal).isNull()
    }

    @Test
    fun `missing and explicit null wrapper keys decode to an invalid response`() {
        listOf("{}", """{"notices":null}""").forEach { json ->
            assertThat(Json.decodeFromString<NoticeResponseDto>(json).toFetchResult()).isEqualTo(invalidResponse())
        }
    }

    @Test
    fun `missing and explicit null item keys decode to nullable defaults`() {
        listOf(
            """{"notices":[{}]}""",
            """{"notices":[{"id":null,"title":null,"body":null,"imageUrl":null,"createdAt":null,"personal":null}]}""",
        ).forEach { json ->
            val response = Json.decodeFromString<NoticeResponseDto>(json)

            assertThat(response.notices).containsExactly(NoticeDto())
            assertThat(response.toFetchResult()).isEqualTo(invalidResponse())
        }
    }

    @Test
    fun `camelCase wire keys decode to domain fields`() {
        val response = Json.decodeFromString<NoticeResponseDto>(
            """{"notices":[{"id":"$ID","title":"title","body":"body","imageUrl":"image","createdAt":"$CREATED_AT","personal":true}]}""",
        )

        assertThat(success(response.toFetchResult()).notices).containsExactly(
            Notice(ID, "title", "body", "image", Instant.parse(CREATED_AT), true),
        )
    }

    @Test
    fun `null image URL stays null`() {
        assertThat(mapped(validDto().copy(imageUrl = null)).imageUrl).isNull()
    }

    @Test
    fun `blank image URL becomes null`() {
        listOf("", " ", "\t\n").forEach { imageUrl ->
            assertThat(mapped(validDto().copy(imageUrl = imageUrl)).imageUrl).isNull()
        }
    }

    @Test
    fun `nonblank image URL is preserved without trimming`() {
        val imageUrl = " https://example.com/image.png "

        assertThat(mapped(validDto().copy(imageUrl = imageUrl)).imageUrl).isEqualTo(imageUrl)
    }

    @Test
    fun `personal true maps to true`() {
        assertThat(mapped(validDto().copy(personal = true)).isPersonal).isTrue()
    }

    @Test
    fun `personal false maps to false`() {
        assertThat(mapped(validDto().copy(personal = false)).isPersonal).isFalse()
    }

    @Test
    fun `personal null maps to false`() {
        assertThat(mapped(validDto().copy(personal = null)).isPersonal).isFalse()
    }

    @Test
    fun `null UUID excludes the item`() {
        assertThat(NoticeResponseDto(listOf(validDto().copy(id = null))).toFetchResult()).isEqualTo(invalidResponse())
    }

    @Test
    fun `malformed UUID excludes the item`() {
        listOf("", " ", "not-a-uuid", "550e8400-e29b-41d4-a716-44665544000g").forEach { id ->
            assertThat(NoticeResponseDto(listOf(validDto().copy(id = id))).toFetchResult()).isEqualTo(invalidResponse())
        }
    }

    @Test
    fun `canonical UUID is preserved`() {
        assertThat(mapped(validDto()).id).isEqualTo(ID)
    }

    @Test
    fun `shortened UUID is excluded rather than expanded to a valid ID`() {
        val result = NoticeResponseDto(listOf(validDto().copy(id = "1-1-1-1-1"))).toFetchResult()

        assertThat(result).isEqualTo(invalidResponse())
    }

    @Test
    fun `shortened UUID in a partial response leaves only canonical IDs`() {
        val canonicalId = "00000001-0001-0001-0001-000000000001"
        val result = NoticeResponseDto(
            listOf(validDto().copy(id = "1-1-1-1-1"), validDto().copy(id = canonicalId)),
        ).toFetchResult()

        assertThat(success(result).notices.map { it.id }).containsExactly(canonicalId)
    }

    @Test
    fun `uppercase UUID is normalized to canonical lowercase`() {
        assertThat(mapped(validDto().copy(id = ID.uppercase())).id).isEqualTo(ID)
    }

    @Test
    fun `null creation time excludes the item`() {
        assertThat(NoticeResponseDto(listOf(validDto().copy(createdAt = null))).toFetchResult()).isEqualTo(invalidResponse())
    }

    @Test
    fun `malformed creation time excludes the item`() {
        listOf("", " ", "not-a-date").forEach { createdAt ->
            assertThat(NoticeResponseDto(listOf(validDto().copy(createdAt = createdAt))).toFetchResult())
                .isEqualTo(invalidResponse())
        }
    }

    @Test
    fun `creation time without offset excludes the item`() {
        val result = NoticeResponseDto(listOf(validDto().copy(createdAt = "2026-10-13T00:00:00"))).toFetchResult()

        assertThat(result).isEqualTo(invalidResponse())
    }

    @Test
    fun `invalid calendar date excludes the item`() {
        val result = NoticeResponseDto(listOf(validDto().copy(createdAt = "2026-02-30T00:00:00Z"))).toFetchResult()

        assertThat(result).isEqualTo(invalidResponse())
    }

    @Test
    fun `Z and plus nine offsets representing the same time map to the same Instant`() {
        val utc = mapped(validDto().copy(createdAt = "2026-10-13T00:00:00Z"))
        val seoul = mapped(validDto().copy(createdAt = "2026-10-13T09:00:00+09:00"))

        assertThat(utc.createdAt).isEqualTo(Instant.parse("2026-10-13T00:00:00Z"))
        assertThat(seoul.createdAt).isEqualTo(utc.createdAt)
    }

    private fun validDto(): NoticeDto = NoticeDto(id = ID, createdAt = CREATED_AT)

    private fun mapped(dto: NoticeDto): Notice = success(NoticeResponseDto(listOf(dto)).toFetchResult()).notices.single()

    private fun success(result: NoticeFetchResult): NoticeFetchResult.Success {
        assertThat(result).isInstanceOf(NoticeFetchResult.Success::class.java)
        return result as NoticeFetchResult.Success
    }

    private fun invalidResponse(): NoticeFetchResult.Failure =
        NoticeFetchResult.Failure(NoticeFetchFailureReason.INVALID_RESPONSE)

    private companion object {
        const val ID = "550e8400-e29b-41d4-a716-446655440000"
        const val SECOND_ID = "550e8400-e29b-41d4-a716-446655440001"
        const val CREATED_AT = "2026-10-13T00:00:00Z"
    }
}
