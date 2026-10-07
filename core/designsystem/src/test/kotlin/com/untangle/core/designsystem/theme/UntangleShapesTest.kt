package com.untangle.core.designsystem.theme

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UntangleShapesTest {

    @Test
    fun xxs_hasFourDpCornerRadius() {
        val outline = UntangleShapes().xxs.createOutline(
            size = Size(width = 100f, height = 100f),
            layoutDirection = LayoutDirection.Ltr,
            density = Density(density = 1f),
        )

        assertThat(outline).isInstanceOf(Outline.Rounded::class.java)
        val roundRect = (outline as Outline.Rounded).roundRect
        val expected = CornerRadius(x = 4f, y = 4f)
        assertThat(roundRect.topLeftCornerRadius).isEqualTo(expected)
        assertThat(roundRect.topRightCornerRadius).isEqualTo(expected)
        assertThat(roundRect.bottomRightCornerRadius).isEqualTo(expected)
        assertThat(roundRect.bottomLeftCornerRadius).isEqualTo(expected)
    }
}
