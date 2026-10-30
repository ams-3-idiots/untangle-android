package com.untangle.feature.notification

import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import com.google.firebase.messaging.FirebaseMessagingService as GoogleFirebaseMessagingService

@AndroidEntryPoint
internal class FirebaseMessagingService : GoogleFirebaseMessagingService() {

    @Inject
    lateinit var pushRegistration: PushRegistration

    override fun onNewToken(token: String) {
        pushRegistration.onNewToken()
    }
}
