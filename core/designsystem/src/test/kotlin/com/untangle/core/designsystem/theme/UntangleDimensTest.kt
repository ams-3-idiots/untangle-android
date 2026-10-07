package com.untangle.core.designsystem.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UntangleDimensTest {
    @Test
    fun `dimension scale keeps its raw dp values`() {
        val dimens = UntangleDimens()

        assertThat(dimens.space1.value).isEqualTo(4f)
        assertThat(dimens.space2.value).isEqualTo(8f)
        assertThat(dimens.space3.value).isEqualTo(12f)
        assertThat(dimens.space4.value).isEqualTo(16f)
        assertThat(dimens.space5.value).isEqualTo(20f)
        assertThat(dimens.space6.value).isEqualTo(24f)
        assertThat(dimens.space7.value).isEqualTo(28f)
        assertThat(dimens.space8.value).isEqualTo(32f)
        assertThat(dimens.space9.value).isEqualTo(36f)
        assertThat(dimens.space10.value).isEqualTo(40f)
        assertThat(dimens.space12.value).isEqualTo(48f)
        assertThat(dimens.space13.value).isEqualTo(52f)
        assertThat(dimens.space14.value).isEqualTo(56f)
        assertThat(dimens.space16.value).isEqualTo(64f)
    }
}
