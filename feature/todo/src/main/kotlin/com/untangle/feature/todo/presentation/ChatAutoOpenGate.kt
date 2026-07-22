package com.untangle.feature.todo.presentation

import javax.inject.Inject
import javax.inject.Singleton

/**
 * "오늘 할 일이 0개면 챗을 자동으로 띄운다"(#148)의 **프로세스당 1회** 가드.
 *
 * ViewModel 로컬 플래그로는 부족하다 — 홈 엔트리가 폐기되면([TodoViewModel]은 Nav3 엔트리에
 * 묶여 있어 보관함·설정에 다녀오는 것만으로도 사라질 수 있다) 플래그가 함께 초기화되고, 그러면
 * 사용자가 방금 닫은 챗이 되돌아온다. 그래서 앱 프로세스와 수명을 같이하는 `@Singleton` 홀더에
 * 둔다: 사용자가 시트를 닫으면 **그 실행 동안은** 다시 뜨지 않고, 다음 콜드 스타트에 초기화된다
 * (하루가 바뀌면 다시 띄워야 하므로 영구 저장은 하지 않는다).
 *
 * 읽고 쓰는 곳은 컴포지션에서 올라온 인텐트 처리(메인 스레드) 한 곳뿐이라 동기화하지 않는다.
 */
@Singleton
internal class ChatAutoOpenGate @Inject constructor() {

    private var consumed = false

    /**
     * 아직 자동 오픈을 하지 않았으면 소비 표시를 남기고 `true`, 이미 했으면 `false`.
     *
     * 호출 자체가 소비다 — 그러니 **다른 조건을 모두 통과한 마지막에** 부른다. 로딩 중이거나
     * 허용되지 않은 상황에서 미리 소비해 버리면 정작 띄워야 할 순간에 못 띄운다.
     */
    fun tryConsume(): Boolean = if (consumed) {
        false
    } else {
        consumed = true
        true
    }
}
