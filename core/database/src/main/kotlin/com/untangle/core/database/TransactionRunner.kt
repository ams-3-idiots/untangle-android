package com.untangle.core.database

/**
 * 여러 DAO 쓰기를 한 트랜잭션으로 묶는 seam. `UntangleDatabase` 가 `internal` 이라 소비자 피처는
 * 트랜잭션을 직접 열 수 없다.
 */
interface TransactionRunner {
    suspend fun <T> run(block: suspend () -> T): T
}
