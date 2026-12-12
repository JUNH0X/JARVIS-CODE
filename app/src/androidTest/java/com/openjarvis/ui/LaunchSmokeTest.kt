package com.openjarvis.ui

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchSmokeTest {

    @Test
    fun mainActivityStaysResumedAfterLaunch() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Thread.sleep(6_000)
            assertTrue(
                "MainActivity must still be RESUMED 6s after launch",
                scenario.state.isAtLeast(Lifecycle.State.RESUMED),
            )
        }
    }
}
