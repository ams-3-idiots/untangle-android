package com.untangle.core.cache

import java.io.IOException

class StoreResetException(cause: IOException) :
    IOException("Store reset is pending until next process", cause)
