package com.untangle.core.designsystem.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

@Immutable
data class UntangleShapes(
    val xxs: CornerBasedShape = RoundedCornerShape(4.dp),
    val xs: CornerBasedShape = RoundedCornerShape(5.dp),
    val sm: CornerBasedShape = RoundedCornerShape(10.dp),
    val md: CornerBasedShape = RoundedCornerShape(12.dp),
    val lg: CornerBasedShape = RoundedCornerShape(15.dp),
    val card: CornerBasedShape = RoundedCornerShape(20.dp),
    val sheet: CornerBasedShape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    val pill: CornerBasedShape = RoundedCornerShape(percent = 50),
)

val LocalUntangleShapes = staticCompositionLocalOf { UntangleShapes() }
