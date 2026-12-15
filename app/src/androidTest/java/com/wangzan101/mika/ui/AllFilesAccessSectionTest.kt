package com.wangzan101.mika.ui

import android.os.Build
import android.os.Environment
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Enable special access in system settings before running this device test. */
class AllFilesAccessSectionTest {
    @Test
    fun installedPermissionAllowsSharedStorageAccess() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        @Suppress("DEPRECATION")
        val permissions = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty()
        assertTrue("The installed APK must declare special access", "android.permission.MANAGE_EXTERNAL_STORAGE" in permissions)
        assertTrue("Enable all files access before running this test", Environment.isExternalStorageManager())
        @Suppress("DEPRECATION")
        val probe = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "lxgameqa-permission-test-${System.nanoTime()}.txt")
        try {
            probe.writeText("shared storage access verified")
            assertEquals("shared storage access verified", probe.readText())
        } finally {
            if (probe.exists()) assertTrue("Remove the temporary permission probe", probe.delete())
        }
    }
}