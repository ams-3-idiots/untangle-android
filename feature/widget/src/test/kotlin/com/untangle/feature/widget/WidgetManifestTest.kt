package com.untangle.feature.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
}
