package dev.sputnik.radio

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class PlayerWidgetTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val stream = Stream("https://example.org/a", "MP3", 128)
    private val station = Station("1", "Radio One", "DE", "de", listOf(stream))
    private val playing = Playback(stationId = "1", title = "Radio One", station = station, stream = stream, active = true, canSkip = true)

    private fun render(view: WidgetView?): View = PlayerWidget.views(context, view).apply(context, FrameLayout(context))
    private fun View.text(id: Int) = findViewById<TextView>(id).text.toString()
    private fun View.button(id: Int) = findViewById<ImageButton>(id)

    @After fun unlink() {
        PlaybackLink.commands = null
    }

    @Test fun currentSongAndStationAreShownWithAPauseButton() {
        val widget = render(playing.copy(track = Track("Miles Davis", "So What")).toWidgetView())
        assertEquals("Miles Davis — So What", widget.text(R.id.widget_title))
        assertEquals("Radio One", widget.text(R.id.widget_subtitle))
        assertEquals("Pause", widget.button(R.id.widget_toggle).contentDescription)
        assertEquals(View.VISIBLE, widget.button(R.id.widget_next).visibility)
    }

    @Test fun withoutSongInformationTheStationAndItsStatusAreShown() {
        val widget = render(playing.copy(active = false, canSkip = false).toWidgetView())
        assertEquals("Radio One", widget.text(R.id.widget_title))
        assertEquals("Paused", widget.text(R.id.widget_subtitle))
        assertEquals("Play", widget.button(R.id.widget_toggle).contentDescription)
        assertEquals(View.GONE, widget.button(R.id.widget_next).visibility)
        assertEquals(View.GONE, widget.button(R.id.widget_previous).visibility)
    }

    @Test fun failuresAndBlocksAreNamedInsteadOfPretendingToPlay() {
        assertEquals("Waiting for Wi-Fi", render(playing.copy(blocked = Block.WIFI_ONLY).toWidgetView()).text(R.id.widget_subtitle))
        assertEquals("Reconnecting · attempt 2", render(playing.copy(failure = Failure.TIMEOUT, retry = 2).toWidgetView()).text(R.id.widget_subtitle))
    }

    @Test fun idleWidgetInvitesToOpenTheAppAndItsPlayButtonLeadsThere() {
        assertNull(Playback().toWidgetView())
        val views = PlayerWidget.views(context, null)
        val widget = views.apply(context, FrameLayout(context))
        assertEquals("Sputnik", widget.text(R.id.widget_title))
        assertEquals("Tap to continue listening", widget.text(R.id.widget_subtitle))
        assertTrue(PlayerWidget.toggleIntent(context, live = false).isActivity)
        assertTrue(PlayerWidget.toggleIntent(context, live = true).isBroadcast)
        val launch = shadowOf(PlayerWidget.toggleIntent(context, live = false)).savedIntent
        assertEquals(PLAY_STATION, launch.action)
        assertNull(launch.getStringExtra(STATION_ID))
    }

    @Test fun largeWidgetOffersTheFirstFavoritesAndStartsEachWithOneTap() {
        val favorites = (1..5).map { station.copy(id = "f$it", name = "Favorit $it") }
        LocalFavorites(context).save(favorites)
        val widget = PlayerWidget.views(context, null, large = true).apply(context, FrameLayout(context))
        assertEquals(listOf("Favorit 1", "Favorit 2", "Favorit 3", "Favorit 4"), favoriteSlots.map { widget.text(it) })
        assertTrue(favoriteSlots.all { widget.findViewById<View>(it).visibility == View.VISIBLE })
        val tap = shadowOf(PlayerWidget.playIntent(context, "f2")).savedIntent
        assertEquals(PLAY_STATION, tap.action)
        assertEquals("f2", tap.getStringExtra(STATION_ID))
    }

    @Test fun emptyFavoriteSlotsAreHiddenAndAHintExplainsTheStar() {
        LocalFavorites(context).save(listOf(station))
        val widget = PlayerWidget.views(context, null, large = true).apply(context, FrameLayout(context))
        assertEquals(listOf(View.VISIBLE, View.GONE, View.GONE, View.GONE), favoriteSlots.map { widget.findViewById<View>(it).visibility })
        LocalFavorites(context).save(emptyList())
        val empty = PlayerWidget.views(context, null, large = true).apply(context, FrameLayout(context))
        assertEquals(View.VISIBLE, empty.findViewById<View>(R.id.widget_no_favorites).visibility)
    }

    @Test fun buttonsControlTheRunningPlayer() {
        val commands = mutableListOf<Command>()
        PlaybackLink.commands = commands::add
        val receiver = WidgetCommands()
        receiver.onReceive(context, Intent(WidgetCommands.TOGGLE))
        receiver.onReceive(context, Intent(WidgetCommands.NEXT))
        receiver.onReceive(context, Intent(WidgetCommands.PREVIOUS))
        assertEquals(listOf(Command.Toggle, Command.Skip(1), Command.Skip(-1)), commands)
    }

    @Test fun tapAfterThePlayerWasClosedDoesNothingHarmful() {
        WidgetCommands().onReceive(context, Intent(WidgetCommands.TOGGLE))
        WidgetCommands().onReceive(context, Intent("something.else"))
        assertTrue(PlayerWidget.toggleIntent(context, live = false).isActivity)
    }
}
