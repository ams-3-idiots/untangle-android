package com.untangle.feature.todo.data.di

import com.untangle.core.network.mock.MockFixture
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/**
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정.
 *
 * Debug-source-set-only mock fixtures for this feature's sync endpoints: with the real
 * baseUrl still a placeholder, these let the whole TEA-250 pipeline (service
 * `Response<Dto>` → `checkResponse` → `runCatching` translation → Room merge) run for
 * real on a debug build. Release builds never compile this file, so no fixture data
 * ships. When the real backend lands, delete this module — service/DTO/Repository stay
 * untouched.
 *
 * Matching: method (case-insensitive) + encoded path (leading `/`, query excluded);
 * one fixture per (method, path). Unmatched requests proceed to the real (placeholder)
 * server and fail. Watch logcat `UntangleMock` (HIT/MISS) + `UntangleSync` (translation
 * branches) + okhttp BODY logs.
 *
 * ### 에러 리허설 (fixture만 바꿔 §7 번역 분기를 관찰)
 *  - `statusCode = 500` 으로 바꾸면 → `HttpResponseException(5xx)` → `SyncError.SERVER` 분기
 *  - `statusCode = 401` 이면 → `SyncError.UNAUTHORIZED` 분기
 *  - `statusCode = 422`, `bodyJson = "api.todo.unknown"` 이면 → `matchErrorTypeOrNull`이
 *    `TodoErrorType.UNKNOWN`을 매칭하는 피처 에러 키 분기
 *  - 이 `@Provides`를 주석 처리하면 → 미매칭 MISS → placeholder 실서버 시도 실패 →
 *    `IOException`(OFFLINE) 또는 기타(UNKNOWN) 분기 관찰
 */
@Module
@InstallIn(SingletonComponent::class)
internal object TodoMockFixtureModule {

    /**
     * Success fixture for `GET /todos`: three realistic server todos. Ids use the
     * `"server-"` prefix so the mapper merges them into a reserved Room id range (no
     * collision with seeded rows); `importance` uses real 3-step names (`HIGH`/`MEDIUM`/`LOW`)
     * and `estimated_minutes` exercises the new column; the extra `created_at` key is
     * deliberately *not* modeled on `TodoDto` — the shared `Json { ignoreUnknownKeys = true }`
     * drops it, proving unknown-key tolerance. 800ms delay simulates network latency (OkHttp
     * runs interceptors off-main).
     */
    @Provides
    @IntoSet
    fun providesGetTodosSuccessFixture(): MockFixture = MockFixture(
        method = "GET",
        path = "/todos",
        statusCode = 200,
        bodyJson = """
            {
              "todos": [
                {"id": "server-1", "title": "서버에서 온 예시 할일", "importance": "HIGH", "estimated_minutes": 25, "created_at": "2026-07-02T09:00:00Z"},
                {"id": "server-2", "title": "서버 mock: 회의록 3줄 요약 보내기", "importance": "MEDIUM", "estimated_minutes": 15, "created_at": "2026-07-02T09:05:00Z"},
                {"id": "server-3", "title": "서버 mock: 책상 위 서류 한 칸만 정리", "importance": "LOW", "created_at": "2026-07-02T09:10:00Z"}
              ]
            }
        """.trimIndent(),
        delayMillis = 800,
    )
}
