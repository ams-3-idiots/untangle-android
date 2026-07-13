package com.untangle.feature.chat.domain.model

/**
 * The reason a user reports an AI response [#91], re-aligned to the real server contract [#120].
 *
 * The server's `POST report` accepts exactly four `reportType` values
 * (`INACCURATE | INCOMPLETE_RESPONSE | CONTENT_REPORT | OTHER`); the old 5-way taxonomy
 * (`HARMFUL_CONTENT`/`UI_BUG`/…) is retired. The presentation report modal
 * ([com.untangle.core.ui.component.UntangleReportSheet]) offers Korean labels index-aligned with this
 * **declaration order** (see `REPORT_TYPE_OPTIONS` in `ChatScreen.kt`), so the picked `typeIndex`
 * maps back through `ReportType.entries[typeIndex]`.
 *
 * The wire string sent to the server is the `data/repository/` ACL's explicit `when` mapping
 * (`toWire()` in [com.untangle.feature.chat.data.repository.ReportRepositoryImpl]) — never `.name`.
 * Feature-local, `internal`.
 */
internal enum class ReportType { INACCURATE, INCOMPLETE_RESPONSE, CONTENT_REPORT, OTHER }
