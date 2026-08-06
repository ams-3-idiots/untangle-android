package com.untangle.core.network.error

interface HttpErrorType {
    /** 이 항목이 매칭할 서버 에러 키. 관례: `api.<feature>.<reason>`. */
    val type: String

    val errorMsg: String

    val isHandledOnDomain: Boolean
}
