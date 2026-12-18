package dev.sputnik.radio

import android.content.ComponentName
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.ExecutionException

class MainActivity : AppCompatActivity() {
    private val model by viewModels<RadioModel> {
        viewModelFactory {
            initializer { RadioModel(RadioBrowser(), LocalFavorites(applicationContext), featuredStations) }
        }
    }
    private var playback by mutableStateOf(Playback())
    private var connection: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pending: MediaItem? = null
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            playback = player.snapshot()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RadioScreen(
                model = model,
                playback = playback,
                onPlay = { station, stream -> play(station.mediaItem(stream)) },
                onToggle = {
                    controller?.run {
                        if (playback.active) pause() else {
                            if (playbackState == Player.STATE_IDLE) prepare()
                            play()
                        }
                    }
                },
                onStop = { controller?.run { stop(); clearMediaItems() } },
                onLanguage = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it)) },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        connection = future
        future.addListener({
            if (connection !== future || future.isCancelled) return@addListener
            try {
                val player = future.get()
                controller = player
                player.addListener(listener)
                playback = player.snapshot()
                pending?.let(::play)
            } catch (_: ExecutionException) {
                playback = Playback(connected = false)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun play(item: MediaItem) {
        val player = controller
        pending = if (player == null) item else null
        if (player != null) {
            player.setMediaItem(item)
            player.prepare()
            player.play()
        }
    }

    override fun onStop() {
        controller?.removeListener(listener)
        val future = connection
        connection = null
        controller = null
        if (future != null) MediaController.releaseFuture(future)
        super.onStop()
    }
}
