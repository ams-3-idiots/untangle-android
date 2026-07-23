package com.untangle.feature.todo.presentation

import javax.inject.Inject
import javax.inject.Singleton

/**
 * "오늘 할 일이 0개면 챗을 자동으로 띄운다"의 **프로세스당 1회** 가드.
 *
 * ViewModel 로컬 플래그로는 부족하다 — [TodoViewModel]은 Nav3 엔트리에 묶여 보관함·설정에 다녀오는
 * 것만으로 폐기될 수 있고, 그러면 플래그가 초기화돼 방금 닫은 챗이 되돌아온다. 앱 프로세스와 수명을
 * 같이하는 `@Singleton`이라 다음 콜드 스타트엔 초기화된다(하루가 바뀌면 다시 띄워야 하므로 영구
 * 저장하지 않는다). 접근은 인텐트 처리(메인 스레드) 한 곳뿐이라 동기화하지 않는다.
 */
@Singleton
internal class ChatAutoOpenGate @Inject constructor() {

    private var consumed = false

    /**
     * 호출 자체가 소비다 — **다른 조건을 모두 통과한 마지막에** 부른다. 미리 소비하면 정작 띄워야 할
     * 순간에 못 띄운다.
     */
    fun tryConsume(): Boolean = if (consumed) {
        false
    } else {
        consumed = true
        true
    }
}
