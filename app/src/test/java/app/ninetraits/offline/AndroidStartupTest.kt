package app.ninetraits.offline

import android.Manifest
import android.content.pm.PackageManager
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], qualifiers = "en-rUS")
class AndroidStartupTest {
    @Test
    fun offlineStartupLoadsCatalogAndCalculates() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val model = ViewModelProvider(activity)[PlannerViewModel::class.java]
            assertEquals(PackageManager.PERMISSION_DENIED, activity.checkSelfPermission(Manifest.permission.INTERNET))
            await { model.session.value != null }
            assertEquals(19, model.catalog.season)
            assertEquals(
                model.catalog.heroes.map { "${it.id}.webp" }.toSet(),
                activity.assets.list("portraits")?.toSet(),
            )
            model.skipCollaboration()
            await { (model.computation.value?.result as? Result.Templates)?.lineups?.isNotEmpty() == true }
            val result = model.computation.value?.result as Result.Templates
            assertFalse(result.timedOut)
            assertTrue(result.lineups.first().evaluation.score >= TARGET)
            controller.recreate()
            val recreated = ViewModelProvider(controller.get())[PlannerViewModel::class.java]
            assertTrue(recreated.session.value?.skipCollaboration == true)
        }
    }

    private fun await(ready: () -> Boolean) {
        val main = shadowOf(Looper.getMainLooper())
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (!ready() && System.nanoTime() < deadline) {
            main.idle()
            Thread.sleep(15)
        }
        assertTrue("Expected UI state was never reached", ready())
    }
}
