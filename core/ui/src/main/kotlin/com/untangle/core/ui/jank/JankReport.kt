package com.untangle.core.ui.jank

/** 구현 바인딩은 build type 별 `@Binds` 소스셋 모듈(src/debug · src/release)에 있다. */
interface JankReport {

    /** JankStats 프레임 스레드에서 호출되므로 값싸야 한다. */
    fun report(snapshot: JankSnapshot)
}
