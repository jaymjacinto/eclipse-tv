package com.nuvio.tv.launcher

import android.content.Intent
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AppIconOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [30, 34])
class AppIconManagerTest {
    private val app = RuntimeEnvironment.getApplication()

    private fun launchers() = app.packageManager.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER).setPackage(app.packageName), 0
    ).map { it.activityInfo }

    @Test
    fun `a TV where nobody picked an icon shows graphite`() {
        assertEquals(AppIconOption.GRAPHITE, AppIconManager(app).state.value.selected)
        val shown = launchers().single()
        assertEquals("com.nuvio.tv.launcher.AppIconGraphite", shown.name)
        assertEquals(R.drawable.eclipse_icon_graphite, shown.icon)
        assertEquals(R.drawable.eclipse_banner_graphite, shown.banner)
        assertEquals(R.drawable.eclipse_icon_graphite, app.applicationInfo.icon)
    }

    @Test
    fun `a picked icon stays, and only one is shown`() {
        for (option in listOf(AppIconOption.ORIGINAL, AppIconOption.EMERALD, AppIconOption.GRAPHITE)) {
            val manager = AppIconManager(app)
            assertTrue(manager.state.value.selected == option || manager.select(option))
            assertEquals(option, AppIconManager(app).state.value.selected)
            assertEquals(1, launchers().size)
        }
    }
}
