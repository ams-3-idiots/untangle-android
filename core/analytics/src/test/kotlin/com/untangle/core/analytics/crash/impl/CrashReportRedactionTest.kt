package com.untangle.core.analytics.crash.impl

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CrashReportRedactionTest {

    @Test
    fun `메시지는 cause 체인까지 전부 사라진다`() {
        val root = IllegalStateException("""root: {"title":"병원 예약"}""")
        val wrapper = RuntimeException("wrapper: user@example.com", root)

        val text = wrapper.redactedForReport().allText()

        assertThat(text).doesNotContain("병원 예약")
        assertThat(text).doesNotContain("user@example.com")
        assertThat(text).doesNotContain("root")
        assertThat(text).doesNotContain("wrapper")
    }

    @Test
    fun `역직렬화 예외의 JSON 조각은 전송본에 없다`() {
        val fragment = """{"assistantText":"내일 아침 병원 예약 확인","tasks":[{"title":"약 챙기기"}]}"""
        val decoding = JsonDecodingException(
            "Unexpected JSON token at offset 42: Expected quotation mark '\"' " +
                "at path: \$.tasks[0]\nJSON input: $fragment",
        )

        val text = RuntimeException("AI 응답 파싱 실패", decoding).redactedForReport().allText()

        assertThat(text).doesNotContain(fragment)
        assertThat(text).doesNotContain("병원 예약")
        assertThat(text).doesNotContain("Unexpected JSON token")
        assertThat(text).contains(JsonDecodingException::class.java.name)
    }

    @Test
    fun `suppressed 예외는 옮기지 않는다`() {
        val original = RuntimeException("top").apply {
            addSuppressed(IllegalStateException("suppressed: 010-0000-0000"))
        }

        val redacted = original.redactedForReport()

        assertThat(redacted.suppressed).isEmpty()
        assertThat(redacted.allText()).doesNotContain("010-0000-0000")
    }

    @Test
    fun `타입 이름은 FQCN 으로 남는다`() {
        val redacted = IllegalStateException("secret").redactedForReport()

        assertThat(redacted.message).isEqualTo("java.lang.IllegalStateException")
    }

    @Test
    fun `스택 트레이스는 그대로 보존된다`() {
        val frames = arrayOf(
            StackTraceElement(
                "com.untangle.feature.chat.data.repository.ChatRepositoryImpl",
                "callAi",
                "ChatRepositoryImpl.kt",
                201,
            ),
            StackTraceElement(
                "kotlinx.serialization.json.internal.StreamingJsonDecoder",
                "decodeSerializableValue",
                "StreamingJsonDecoder.kt",
                96,
            ),
        )
        val original = IllegalStateException("secret").apply { stackTrace = frames }

        val redacted = original.redactedForReport()

        assertThat(redacted.stackTrace.toList()).containsExactlyElementsIn(frames).inOrder()
    }

    @Test
    fun `cause 체인은 재귀 레닥션되고 타입만 남는다`() {
        val root = NumberFormatException("""For input string: "봉투"""")
        val top = RuntimeException("top", IllegalArgumentException("mid", root))

        val messages = top.redactedForReport().chain().map { it.message }

        assertThat(messages).containsExactly(
            "java.lang.RuntimeException",
            "java.lang.IllegalArgumentException",
            "java.lang.NumberFormatException",
        ).inOrder()
    }

    @Test
    fun `자기 자신을 cause 로 가리켜도 끝난다`() {
        val redacted = SelfCaused().redactedForReport()

        assertThat(redacted.cause).isNull()
        assertThat(redacted.allText()).doesNotContain("self secret")
    }

    @Test
    fun `A 에서 B 로 다시 A 로 도는 체인에서도 끝난다`() {
        val a = Linked("a secret")
        val b = Linked("b secret")
        a.link = b
        b.link = a

        val chain = a.redactedForReport().chain()

        assertThat(chain).hasSize(2)
        assertThat(chain.last().cause).isNull()
        assertThat(chain.map { it.message }).containsExactly(LINKED_NAME, LINKED_NAME)
    }

    /** 상한 8 — 최상위 1 + cause 8 = 9. */
    @Test
    fun `cause 체인은 상한 깊이에서 잘린다`() {
        var deepest: Throwable = IllegalStateException("leaf")
        repeat(20) { level -> deepest = RuntimeException("level $level", deepest) }

        val chain = deepest.redactedForReport().chain()

        assertThat(chain).hasSize(9)
        assertThat(chain.last().cause).isNull()
    }

    private fun Throwable.chain(): List<Throwable> = generateSequence(this) { it.cause }.toList()

    private fun Throwable.allText(): String = chain().joinToString("\n") { link ->
        "${link.message}|$link|${link.localizedMessage}|${link.suppressed.joinToString()}"
    }

    /** `kotlinx.serialization`은 이 모듈의 의존이 아니라 디코딩 예외의 형상만 흉내낸다. */
    private class JsonDecodingException(message: String) : Throwable(message)

    private class SelfCaused : Throwable("self secret") {
        override val cause: Throwable get() = this
    }

    private class Linked(message: String) : Throwable(message) {
        var link: Throwable? = null
        override val cause: Throwable? get() = link
    }

    private companion object {
        val LINKED_NAME: String = Linked::class.java.name
    }
}
