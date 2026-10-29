package com.untangle.feature.notification

import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import com.google.firebase.messaging.FirebaseMessagingService as GoogleFirebaseMessagingService

@AndroidEntryPoint
internal class FirebaseMessagingService : GoogleFirebaseMessagingService() {

    @Inject
    lateinit var firebaseTokenRegistrar: FirebaseTokenRegistrar

    @Inject
    lateinit var pushNotifier: PushNotifier

    override fun onNewToken(token: String) {
        firebaseTokenRegistrar.onNewToken()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        pushNotifier.notify(message.data)
    }
}
