package com.untangle.core.common.coroutines

import javax.inject.Qualifier

/** 프로세스 수명 `CoroutineScope`. 바인딩은 `:app`이 소유한다. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
