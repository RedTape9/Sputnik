package dev.sputnik.radio

import android.content.Context
import android.graphics.drawable.AdaptiveIconDrawable
import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class AndroidNativeTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun theHomeScreenCanShapeTheIconAndTintItToTheWallpaper() {
        assertEquals(R.mipmap.ic_launcher, context.applicationInfo.icon)
        val icon = context.getDrawable(R.mipmap.ic_launcher)!!
        assertTrue(icon.toString(), icon is AdaptiveIconDrawable)
        icon as AdaptiveIconDrawable
        assertNotNull(icon.foreground)
        assertNotNull(icon.background)
        assertNotNull("themed icons need a one-colour layer", icon.monochrome)
    }

    @Test fun removingAnimationsInTheSystemSettingsStopsSputniksMotionToo() {
        var calm: Boolean? = null
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertTrue(animationsRemoved(context))
        compose.setContent { SputnikTheme(dark = true) { calm = LocalCalm.current } }
        compose.runOnIdle { assertEquals(true, calm) }
    }

    @Test fun withAnimationsOnOnlyTheAppsOwnSwitchCalmsTheMotion() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        assertFalse(animationsRemoved(context))
        var calm: Boolean? = null
        compose.setContent { SputnikTheme(dark = true) { calm = LocalCalm.current } }
        compose.runOnIdle { assertEquals(false, calm) }
    }

    @Test fun sputniksOwnColoursStayUnlessTheListenerAsksForTheWallpapers() {
        var own: Color? = null
        var borrowed: Color? = null
        compose.setContent {
            SputnikTheme(dark = true) { own = MaterialTheme.colorScheme.primary }
            SputnikTheme(dark = true, wallpaper = true) { borrowed = MaterialTheme.colorScheme.primary }
        }
        compose.runOnIdle {
            assertEquals(Color(0xFFF2F3F5), own)
            assertNotNull(borrowed)
            assertNotEquals(own, borrowed)
        }
    }
}
