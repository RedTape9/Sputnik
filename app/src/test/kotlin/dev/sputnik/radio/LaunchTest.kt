package dev.sputnik.radio

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import org.junit.rules.ExternalResource
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de-rDE")
class LaunchTest {
    init {
        // A first launch without any directory: nothing here may depend on the network.
        stationSources = {
            object : StationDirectory {
                override fun search(query: String): List<Station> = throw java.io.IOException("offline")
                override fun popular(country: String?): List<Station> = throw java.io.IOException("offline")
            }
        }
        stationLookup = { StationLookup { null } }
    }

    // Robolectric does not bind declared services automatically. Supply the actual local binder.
    @get:Rule(order = 0)
    val binding: ExternalResource = object : ExternalResource() {
        private lateinit var service: ServiceController<PlaybackService>

        override fun before() {
            val app = ApplicationProvider.getApplicationContext<Application>()
            service = Robolectric.buildService(PlaybackService::class.java).create()
            val name = ComponentName(app, PlaybackService::class.java)
            val binder = service.get().onBind(Intent(LOCAL_PLAYBACK).setComponent(name))
            shadowOf(app).setComponentNameAndServiceForBindService(name, binder)
        }

        override fun after() {
            service.destroy()
        }
    }

    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @Test fun firstLaunchOffersLocalSearchAndSavingWithoutWaitingForDirectory() {
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("query").performTextInput("paradise")
        compose.onNodeWithText("Radio Paradise").assertIsDisplayed()
        compose.onNodeWithContentDescription("Radio Paradise speichern").performClick()
        compose.onNodeWithTag("placeLibrary").performClick()
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Radio Paradise"))
        compose.onNodeWithText("Radio Paradise").assertIsDisplayed()
        compose.onNodeWithContentDescription("Optionen für Radio Paradise").performClick()
        compose.onNodeWithTag("removeFavorite").performClick()
        compose.onNodeWithText("Radio Paradise").assertDoesNotExist()
    }
}
