package com.untangle.feature.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.untangle.feature.widget.presentation.calendarday.CalendarDayRefreshReceiver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetManifestTest {

    @Suppress("DEPRECATION")
    @Test
    fun appWidgetProviderClass_canBeLoaded() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val receivers = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_RECEIVERS or PackageManager.GET_META_DATA)
            .receivers
            .orEmpty()
            .filter { receiver ->
                receiver.metaData?.containsKey(AppWidgetManager.META_DATA_APPWIDGET_PROVIDER) == true
            }

        assertThat(receivers).isNotEmpty()
        receivers.forEach { receiver ->
            assertThat(runCatching { Class.forName(receiver.name) }.isSuccess).isTrue()
        }
    }

    @Test
    fun calendarDayRefreshReceiver_receivesTimeZoneAndExactAlarmPermissionChanges() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        listOf(
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        ).forEach { action ->
            val receivers = context.packageManager
                .queryBroadcastReceivers(Intent(action).setPackage(context.packageName), 0)
                .map { it.activityInfo.name }

            assertThat(receivers).contains(CalendarDayRefreshReceiver::class.java.name)
        }
    }
}
