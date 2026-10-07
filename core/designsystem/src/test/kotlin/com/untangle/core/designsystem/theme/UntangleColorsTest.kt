package com.untangle.core.designsystem.theme

import androidx.compose.ui.graphics.toArgb
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UntangleColorsTest {
    @Test
    fun `Figma calendar colors keep their exact values through semantic slots`() {
        val colors = UntangleLightColors

        assertThat(colors.line.grid.toArgb()).isEqualTo(0xFFECECF1.toInt())
        assertThat(colors.label.time.toArgb()).isEqualTo(0xFFA3A3B5.toInt())
        assertThat(colors.label.secondary.toArgb()).isEqualTo(0xFF8C8CA0.toInt())
        assertThat(colors.redVivid.toArgb()).isEqualTo(0xFFF0506E.toInt())
    }

    @Test
    fun `Common Black and static black remain distinct`() {
        assertThat(UntangleLightColors.commonBlack.toArgb()).isEqualTo(0xFF000000.toInt())
        assertThat(UntangleLightColors.staticBlack.toArgb()).isEqualTo(0xFF121212.toInt())
    }

    @Test
    fun `secondary text does not change neutral reminder text or other existing slots`() {
        val colors = UntangleLightColors

        assertThat(colors.label.neutral.toArgb()).isEqualTo(0xFF6A6A7D.toInt())
        assertThat(colors.line.normal.toArgb()).isEqualTo(0xFFE4E4E9.toInt())
        assertThat(colors.background.basic.toArgb()).isEqualTo(0xFFFFFFFF.toInt())
        assertThat(colors.background.darkgray.toArgb()).isEqualTo(0xFFF1F1F5.toInt())
        assertThat(colors.background.lightViolet.toArgb()).isEqualTo(0xFFF4F2FF.toInt())
        assertThat(colors.primary.strong.toArgb()).isEqualTo(0xFF7C5CFC.toInt())
    }
}
