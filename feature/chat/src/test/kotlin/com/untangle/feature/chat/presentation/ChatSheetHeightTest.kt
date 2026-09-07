package com.untangle.feature.chat.presentation

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ChatSheetHeightTest {

    @Test
    fun `with no bottom insets at all the measured height is the base height`() {
        assertThat(resolveSheetBaseHeight(measured = 800.dp, imeBottom = 0.dp, nonImeBottom = 0.dp))
            .isEqualTo(800.dp)
    }

    @Test
    fun `only the part of the keyboard that overruns the other bottom insets is added back`() {
        // 키보드가 뜨면 하단 인셋은 48+320이 아니라 max(48, 320)=320이다 — 되돌릴 양은 272뿐이다.
        assertThat(resolveSheetBaseHeight(measured = 480.dp, imeBottom = 320.dp, nonImeBottom = 48.dp))
            .isEqualTo(752.dp)
    }

    @Test
    fun `bottom insets without a keyboard are never added back`() {
        // 내비게이션 바는 키보드가 뺏은 것이 아니다 — 음수 초과분은 0으로 눌린다.
        assertThat(resolveSheetBaseHeight(measured = 752.dp, imeBottom = 0.dp, nonImeBottom = 48.dp))
            .isEqualTo(752.dp)
    }

    @Test
    fun `one device resolves to one base height whether the keyboard is up or down`() {
        // 같은 기기의 두 상태. 시트가 받는 measured는 창 높이에서 safeDrawing 하단(=union의 maxOf)을
        // 뺀 값이라, 키보드가 올라가면 내비게이션 바 자리를 IME가 대체한다.
        val window = 800.dp
        val navBar = 48.dp
        val ime = 320.dp

        val keyboardDown = resolveSheetBaseHeight(
            measured = window - navBar,
            imeBottom = 0.dp,
            nonImeBottom = navBar,
        )
        val keyboardUp = resolveSheetBaseHeight(
            measured = window - maxOf(navBar, ime),
            imeBottom = ime,
            nonImeBottom = navBar,
        )

        assertThat(keyboardUp).isEqualTo(keyboardDown)
        assertThat(keyboardUp).isEqualTo(752.dp)
    }

    @Test
    fun `a bigger previous value is kept - the base height never shrinks`() {
        // IME 애니메이션 중간 프레임은 측정과 인셋이 같은 순간을 가리키지 않아 초과분이 과소평가된다.
        assertThat(
            resolveSheetBaseHeight(
                measured = 600.dp,
                imeBottom = 100.dp,
                nonImeBottom = 48.dp,
                previous = 752.dp,
            ),
        ).isEqualTo(752.dp)
    }

    @Test
    fun `a frame that resolves higher than the previous value raises it`() {
        assertThat(
            resolveSheetBaseHeight(
                measured = 480.dp,
                imeBottom = 320.dp,
                nonImeBottom = 48.dp,
                previous = 700.dp,
            ),
        ).isEqualTo(752.dp)
    }
}
