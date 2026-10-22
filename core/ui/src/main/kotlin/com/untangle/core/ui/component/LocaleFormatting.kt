package com.untangle.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import com.untangle.core.common.time.formatDate
import com.untangle.core.common.time.formatDuration
import com.untangle.core.common.time.supportedAppLocale
import java.time.LocalDate
import java.util.Locale

@Composable
fun appLocale(): Locale = LocalConfiguration.current.locales.let { locales ->
    supportedAppLocale(List(locales.size()) { locales[it] })
}

@Composable
fun dateLabel(date: LocalDate, skeleton: String = "MMMd"): String = formatDate(date, skeleton, appLocale())

@Composable
fun durationLabel(minutes: Int): String = formatDuration(minutes, appLocale())
