package com.untangle.feature.notification

import com.google.firebase.messaging.FirebaseMessagingService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
internal class UntangleFirebaseMessagingService : FirebaseMessagingService() {

    @Inject
    lateinit var firebaseTokenRegistrar: FirebaseTokenRegistrar

    override fun onNewToken(token: String) {
        firebaseTokenRegistrar.onNewToken()
    }
}
