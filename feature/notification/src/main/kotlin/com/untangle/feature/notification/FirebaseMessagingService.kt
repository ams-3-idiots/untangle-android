package com.untangle.feature.notification

import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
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

    // onMessageReceived 는 작업 스레드에서 불리고 반환 전까지 메시지가 살아 있다.
    override fun onMessageReceived(message: RemoteMessage) {
        runBlocking { pushNotifier.notify(message.data) }
    }
}
