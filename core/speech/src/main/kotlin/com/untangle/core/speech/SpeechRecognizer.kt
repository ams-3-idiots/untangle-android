package com.untangle.core.speech

/**
 * 쓰는 피처의 ViewModel 유닛 테스트가 대역으로 바꾸는 seam이다 — 구현은 플랫폼 인식기와 Context가
 * 있어야 돈다. 엔진과 인식 언어는 구현이 정하고 쓰는 쪽은 고르지 않는다. 메인 스레드에서 부른다.
 */
interface SpeechRecognizer {

    /** 인식 서비스가 없는 기기에서는 false다. */
    val isAvailable: Boolean

    /**
     * 최종 결과 하나로 끝난다(긴 받아쓰기의 조각은 이어 붙인다). 부른 코루틴을 취소하면 듣기를 취소하고 인식기를 해제한다.
     * [onLevel]은 듣는 동안 0~1의 소리 크기를 메인 스레드에서 받는다.
     * [onText]는 조각이 더해질 때마다 지금까지 이어 붙인 글을 메인 스레드에서 받는다.
     */
    suspend fun listen(onLevel: (Float) -> Unit = {}, onText: (String) -> Unit = {}): VoiceResult

    /** 듣기를 끝내고 그때까지의 최종 결과로 [listen]을 돌려준다. 듣는 중이 아니면 아무 일도 하지 않는다. */
    fun stop()
}

sealed interface VoiceResult {
    data class Text(val text: String) : VoiceResult
    data class Failed(val reason: VoiceFailure) : VoiceResult
}

enum class VoiceFailure { NoSpeech, Network, Busy, Other }
