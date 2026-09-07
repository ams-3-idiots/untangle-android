package com.untangle.feature.chat.presentation

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ChatSheetHeightTest {

    @Test
    fun `without a keyboard the measured height is the base height`() {
        assertThat(resolveSheetBaseHeight(measured = 800.dp, imeBottom = 0.dp)).isEqualTo(800.dp)
    }

    @Test
    fun `a visible keyboard is added back to the measured height`() {
        // 키보드가 뜬 채 열리면 시트 콘텐츠 인셋이 IME만큼 먹은 480이 들어오지만, 얼릴 값은 800이다.
        assertThat(resolveSheetBaseHeight(measured = 480.dp, imeBottom = 320.dp)).isEqualTo(800.dp)
    }

    @Test
    fun `a bigger previous value is kept - the base height never shrinks`() {
        // IME 애니메이션 중간 프레임은 측정과 인셋이 같은 순간을 가리키지 않아 되더해도 과소평가된다.
        assertThat(resolveSheetBaseHeight(measured = 600.dp, imeBottom = 100.dp, previous = 800.dp))
            .isEqualTo(800.dp)
    }

    @Test
    fun `a frame that resolves higher than the previous value raises it`() {
        assertThat(resolveSheetBaseHeight(measured = 480.dp, imeBottom = 320.dp, previous = 700.dp))
            .isEqualTo(800.dp)
    }
}
