package com.untangle.feature.chat.domain.model

import com.untangle.core.common.model.Importance

/**
 * One AI-proposed task, the domain-level result of an AI co-planning call [#120]. This is the ACL
 * output the `data/remote/` layer produces from the server's `TaskDraft` DTO — the raw DTO (all
 * fields nullable, `@Serializable`) never crosses into `domain/`/`presentation/`.
 *
 * A deliberately narrow value: only the fields the chat flows actually use are lifted from the
 * server's fuller `TaskDraft` (which also carries date/time/reminder/sourceExcerpt) — those are not
 * surfaced in the UI yet (issue #95 kept the columns but deferred the UI). [importance] is the shared
 * core:common [Importance]; the DTO's integer code `1|2|3` maps `1→HIGH, 2→MEDIUM, 3→LOW`, and a
 * missing/`null` code falls back to [Importance.LOW] (the AI-default, #108). Feature-local, `internal`.
 */
internal data class Task(
    val title: String,
    val memo: String?,
    val importance: Importance,
    val estimatedMinutes: Int?,
)
