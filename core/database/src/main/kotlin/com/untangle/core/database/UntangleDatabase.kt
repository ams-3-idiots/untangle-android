package com.untangle.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity

/**
 * The single Room database for the app. Each ticket adds its table(s) to
 * [entities] and a matching DAO accessor here — the rest of the rails (Hilt
 * provisioning, repository wiring) stay the same.
 *
 * `internal`: only [com.untangle.core.database.di.DatabaseModule] constructs it.
 * Everything else depends on the DAO(s), never the database directly.
 *
 * Schema history:
 *  - v1: notes
 *  - v2: + todos (TEA-246). Dev stage → destructive fallback (see DatabaseModule),
 *        so no hand-written Migration; KSP regenerates the exported schema.
 *  - v3: todos reshaped (TEA-295) — priority(P1..P4)→importance(HIGH/MEDIUM/LOW),
 *        done(Boolean)→status(ACTIVE/DONE/ARCHIVED), + estimatedMinutes/raw/parentId/memo
 *        (+ index on parentId).
 *  - v4: todos → **tasks** (issue #95) — the mobile-wide (Android·iOS) agreed DDL:
 *        UUID TEXT PK, soft delete (`deleted_at`, hard DELETE forbidden), sibling
 *        `sort_order` gap ordering, due/reminder columns (`due_date`/`due_time`/
 *        `reminder_minutes_before`), lifecycle timestamps (`created_at`/`updated_at`/
 *        `edited_at`), `source_excerpt`(구 raw)·`source_session_id`, lowercase status
 *        + integer importance, FK `parent_id`→`id` + indices (parent_id, status).
 *        Still demo stage → destructive fallback wipes and recreates.
 *  - v5: notes 레일 제거 (#108)
 *  - v6: + `planned_for` 축 신설 (#141) — 할 일이 배정된 논리적 날짜(04:00 경계) 컬럼 +
 *        인덱스. 홈은 "오늘 배정분"만 읽고, 지난 날짜는 Revisit이 되짚는다. 데모 지위라
 *        여전히 destructive fallback(손 마이그레이션 없음).
 */
@Database(
    entities = [
        TaskEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
internal abstract class UntangleDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
}
