# Navigation 3 restores saved keys by their class name before Navigator removes the legacy entry.
-keep,allowoptimization class com.untangle.core.navigation.key.NoticeDetailRoute {
    public static com.untangle.core.navigation.key.NoticeDetailRoute$Companion Companion;
}
-keep,allowoptimization class com.untangle.core.navigation.key.NoticeDetailRoute$Companion {
    public kotlinx.serialization.KSerializer serializer(...);
}
