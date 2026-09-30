# Airbridge SDK ships an optional FCM push-based uninstall-tracking hook that references
# com.google.firebase.messaging.RemoteMessage. This app has no firebase-messaging dependency
# (Analytics/Crashlytics/Performance only) and doesn't use that hook, so R8 only needs to stop
# warning about the missing class, not keep it.
-dontwarn com.google.firebase.messaging.RemoteMessage
