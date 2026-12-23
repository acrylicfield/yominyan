package io.github.kraxen72.yominyan

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import io.github.kraxen72.yominyan.lookup.LookupActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Checks the merged manifest, which libraries also add to. */
@RunWith(RobolectricTestRunner::class)
class ManifestTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `requests neither network access nor drawing over other apps`() {
        val requested = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()

        assertFalse(Manifest.permission.INTERNET in requested)
        assertFalse(Manifest.permission.SYSTEM_ALERT_WINDOW in requested)
    }

    @Test
    fun `offers the popup for selected and shared text, and the app for shared dictionaries`() {
        fun handler(action: String, type: String) = context.packageManager
            .queryIntentActivities(Intent(action).setType(type).setPackage(context.packageName), PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.name }

        assertEquals(listOf(LookupActivity::class.java.name), handler(Intent.ACTION_PROCESS_TEXT, "text/plain"))
        assertEquals(listOf(LookupActivity::class.java.name), handler(Intent.ACTION_SEND, "text/plain"))
        assertEquals(listOf(MainActivity::class.java.name), handler(Intent.ACTION_SEND, "application/zip"))
        assertEquals(listOf(MainActivity::class.java.name), handler(Intent.ACTION_SEND_MULTIPLE, "application/zip"))
    }
}
