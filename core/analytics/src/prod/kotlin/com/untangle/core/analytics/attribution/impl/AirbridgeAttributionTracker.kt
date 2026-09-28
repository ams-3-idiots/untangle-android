package com.untangle.core.analytics.attribution.impl

import android.app.Application
import co.ab180.airbridge.Airbridge
import co.ab180.airbridge.AirbridgeOptionBuilder
import co.ab180.airbridge.common.AirbridgeAttribute
import co.ab180.airbridge.common.AirbridgeCategory
import com.untangle.core.analytics.BuildConfig
import com.untangle.core.analytics.attribution.api.AttributionTracker
import javax.inject.Inject

internal class AirbridgeAttributionTracker @Inject constructor(
    private val application: Application,
) : AttributionTracker {

    override fun start() {
        val option = AirbridgeOptionBuilder(APP_NAME, BuildConfig.AIRBRIDGE_APP_TOKEN).build()
        Airbridge.initializeSDK(application, option)
    }

    override fun setUserId(id: String?) {
        if (id == null) Airbridge.clearUserID() else Airbridge.setUserID(id)
    }

    override fun trackSignUp(method: String) {
        Airbridge.trackEvent(AirbridgeCategory.SIGN_UP, mapOf(AirbridgeAttribute.ACTION to method))
    }

    override fun trackTutorialCompleted() {
        Airbridge.trackEvent(AirbridgeCategory.COMPLETE_TUTORIAL)
    }

    private companion object {
        const val APP_NAME = "untangle3"
    }
}
