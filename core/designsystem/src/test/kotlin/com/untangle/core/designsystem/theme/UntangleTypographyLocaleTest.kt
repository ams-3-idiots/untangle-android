package com.untangle.core.designsystem.theme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UntangleTypographyLocaleTest {
    @Test
    fun `switching to Japanese bypasses previously cached typefaces and switching back restores them`() {
        val context: Context = RuntimeEnvironment.getApplication()
        val resolver = createFontFamilyResolver(context)
        withThemeComposition { composition ->
            val english = render(composition, context, Locale.US)
            val cached = resolver.resolve(requireNotNull(english.body1.fontFamily), FontWeight.Medium, FontStyle.Normal, FontSynthesis.All).value
            val japanese = render(composition, context, Locale.JAPAN)
            val switched = resolver.resolve(requireNotNull(japanese.body1.fontFamily), FontWeight.Medium, FontStyle.Normal, FontSynthesis.All).value

            assertThat(switched).isNotSameInstanceAs(cached)
            assertThat(japanese.body1.fontFamily).isNotEqualTo(english.body1.fontFamily)
            val korean = render(composition, context, Locale.KOREA)
            assertThat(korean.body1.fontFamily).isEqualTo(english.body1.fontFamily)
            assertThat(resolver.resolve(requireNotNull(korean.body1.fontFamily), FontWeight.Medium, FontStyle.Normal, FontSynthesis.All).value)
                .isSameInstanceAs(cached)
        }
    }

    @Test
    fun `all supported languages keep typography metrics when selecting their font family`() {
        val context: Context = RuntimeEnvironment.getApplication()
        withThemeComposition { composition ->
            for (tag in listOf("en-US", "ko-KR", "ja-JP", "de-DE", "es-MX", "fr-FR")) {
                val typography = render(composition, context, Locale.forLanguageTag(tag))
                for ((actual, original) in typography.styles().zip(UntangleDefaultTypography.styles())) {
                    assertThat(actual.copy(fontFamily = original.fontFamily)).isEqualTo(original)
                }
                if (!tag.startsWith("ja")) assertThat(typography.body1.fontFamily).isEqualTo(Pretendard)
            }
        }
    }

    private fun render(composition: Composition, context: Context, locale: Locale): UntangleTypography {
        val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
        var result: UntangleTypography? = null
        composition.setContent {
            CompositionLocalProvider(
                LocalConfiguration provides configuration,
                LocalContext provides context,
                LocalDensity provides Density(1f),
                LocalLayoutDirection provides LayoutDirection.Ltr,
            ) {
                UntangleTheme { result = UntangleTheme.typography }
            }
        }
        return requireNotNull(result)
    }

    private fun withThemeComposition(block: (Composition) -> Unit) {
        val recomposer = Recomposer(Dispatchers.Unconfined)
        val composition = Composition(object : AbstractApplier<Unit>(Unit) {
            override fun insertTopDown(index: Int, instance: Unit) = Unit
            override fun insertBottomUp(index: Int, instance: Unit) = Unit
            override fun remove(index: Int, count: Int) = Unit
            override fun move(from: Int, to: Int, count: Int) = Unit
            override fun onClear() = Unit
        }, recomposer)
        try {
            block(composition)
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
    }
}

private fun UntangleTypography.styles() = listOf(
    display1, title1, title2, title3, subtitle1, subtitle2, body1, body2,
    body3, body4, button1, button2, label1, label2, caption1, caption2,
)
