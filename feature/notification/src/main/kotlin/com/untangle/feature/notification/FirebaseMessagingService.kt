package com.untangle.feature.notification

import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import com.google.firebase.messaging.FirebaseMessagingService as GoogleFirebaseMessagingService

@AndroidEntryPoint
internal class FirebaseMessagingService : GoogleFirebaseMessagingService() {

    @Inject
    lateinit var firebaseTokenRegistrar: FirebaseTokenRegistrar

    override fun onNewToken(token: String) {
        firebaseTokenRegistrar.onNewToken()
    }
}
