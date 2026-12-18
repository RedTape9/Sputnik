package dev.sputnik.radio

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private val model by viewModels<RadioModel> {
        viewModelFactory {
            initializer {
                val directory = CombinedDirectory(listOf(BroadcasterFeeds(), RadioBrowser()))
                RadioModel(
                    directory, LocalFavorites(applicationContext), featuredStations,
                    queries = LocalRecents(applicationContext),
                    resolve = ResolveStream(HttpStreamProbe())::resolve,
                    popular = directory,
                    cache = LocalCatalog(applicationContext),
                    country = Locale.getDefault().country,
                    appearance = LocalAppearance(applicationContext),
                )
            }
        }
    }

    private var radio by mutableStateOf<RadioPlayer?>(null)
    private var bound = false
    private var pending: ((RadioPlayer) -> Unit)? = null
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val connected = (binder as PlaybackBinder).radio
            radio = connected
            pending?.invoke(connected)
            pending = null
        }

        override fun onServiceDisconnected(name: ComponentName) {
            radio = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state = radio?.state?.collectAsStateWithLifecycle()?.value
            RadioScreen(
                model = model,
                playback = state ?: Playback(connected = false),
                onPlay = { station, stream ->
                    val queue = model.state.value.visible
                    val start: (RadioPlayer) -> Unit = { it.start(queue, station, stream) }
                    radio?.let(start) ?: run { pending = start }
                },
                onToggle = { radio?.command(Command.Toggle) },
                onStop = { radio?.command(Command.Stop) },
                onLanguage = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it)) },
                command = { radio?.command(it) },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        val intent = Intent(this, PlaybackService::class.java).setAction(LOCAL_PLAYBACK)
        bound = bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    override fun onStop() {
        if (bound) unbindService(connection)
        bound = false
        radio = null
        pending = null
        super.onStop()
    }
}
