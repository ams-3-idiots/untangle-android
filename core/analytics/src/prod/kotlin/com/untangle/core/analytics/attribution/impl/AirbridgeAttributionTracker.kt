package com.untangle.core.analytics.attribution.impl

import android.app.Application
import co.ab180.airbridge.Airbridge
import co.ab180.airbridge.AirbridgeOptionBuilder
import co.ab180.airbridge.common.AirbridgeAttribute
import co.ab180.airbridge.common.AirbridgeCategory
import com.google.firebase.analytics.FirebaseAnalytics
import com.untangle.core.analytics.BuildConfig
import com.untangle.core.analytics.attribution.api.AttributionTracker
import javax.inject.Inject

internal class AirbridgeAttributionTracker @Inject constructor(
    private val application: Application,
    private val firebaseAnalytics: FirebaseAnalytics,
) : AttributionTracker {

    override fun start() {
        val option = AirbridgeOptionBuilder(APP_NAME, BuildConfig.AIRBRIDGE_APP_TOKEN)
            .setAutoStartTrackingEnabled(false)
            .build()
        Airbridge.initializeSDK(application, option)
        // GA4 연동은 설치 이벤트보다 alias가 먼저 붙어야 성립한다. id를 못 얻어도 설치 귀속은 잃지 않게 트래킹은 늘 시작한다.
        firebaseAnalytics.appInstanceId.addOnCompleteListener { task ->
            if (task.isSuccessful) task.result?.let { Airbridge.setDeviceAlias(GA4_ALIAS_KEY, it) }
            Airbridge.startTracking()
        }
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
        const val GA4_ALIAS_KEY = "ga4_app_instance_id"
    }
}
