package com.untangle.core.ui.jank

import androidx.compose.runtime.staticCompositionLocalOf

val LocalJankReporter = staticCompositionLocalOf<JankReporter> {
    JankReporter(ReleaseJankReport())
}
