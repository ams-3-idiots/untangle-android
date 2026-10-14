package com.untangle.feature.notice.presentation.util

import android.icu.text.BreakIterator
import com.untangle.feature.notice.domain.model.Notice
import java.util.Locale

internal fun Notice.isExpandableInList(): Boolean =
    imageUrl == null && body.userVisibleCharacterCount() <= MAX_EXPANDABLE_CHARACTER_COUNT

private fun String.userVisibleCharacterCount(): Int {
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
    iterator.setText(this)
    var count = 0
    var boundary = iterator.first()
    while (boundary != BreakIterator.DONE) {
        boundary = iterator.next()
        if (boundary != BreakIterator.DONE) count++
    }
    return count
}

private const val MAX_EXPANDABLE_CHARACTER_COUNT = 150
