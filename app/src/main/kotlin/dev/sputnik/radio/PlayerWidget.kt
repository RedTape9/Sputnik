package dev.sputnik.radio

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

/** What the home screen widget shows. The song leads when the broadcaster names one, else the station. */
data class WidgetView(
    val title: String,
    val station: String?,
    val status: Status,
    val playing: Boolean,
    val canSkip: Boolean,
)

fun Playback.toWidgetView(): WidgetView? {
    val current = station ?: return null
    val song = track?.label
    val calm = song != null && !failed && active && !buffering
    return WidgetView(
        title = song ?: current.name,
        station = current.name.takeIf { calm },
        status = status,
        playing = active && !failed,
        canSkip = canSkip,
    )
}

/** Connects widget taps to the player while the playback service lives in this process. */
internal object PlaybackLink {
    @Volatile var commands: ((Command) -> Unit)? = null
}

class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, views(context, shown))
    }

    companion object {
        @Volatile private var shown: WidgetView? = null
        @Volatile private var drawn = false

        /** Redraws every placed widget when what it shows has changed, and once after each start of the app. */
        fun show(context: Context, view: WidgetView?) {
            if (drawn && view == shown) return
            shown = view
            drawn = true
            val widgets = ComponentName(context, PlayerWidget::class.java)
            AppWidgetManager.getInstance(context).updateAppWidget(widgets, views(context, view))
        }

        fun views(context: Context, view: WidgetView?): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_player).apply {
                val live = view != null
                setTextViewText(R.id.widget_title, view?.title ?: context.getString(R.string.app_name))
                setTextViewText(
                    R.id.widget_subtitle,
                    when {
                        view == null -> context.getString(R.string.widget_idle)
                        else -> view.station ?: view.status.text(context)
                    },
                )
                val playing = view?.playing == true
                setImageViewResource(R.id.widget_toggle, if (playing) R.drawable.pause else R.drawable.play)
                setContentDescription(R.id.widget_toggle, context.getString(if (playing) R.string.pause else R.string.play))
                val skip = if (view?.canSkip == true) View.VISIBLE else View.GONE
                setViewVisibility(R.id.widget_next, skip)
                setViewVisibility(R.id.widget_previous, skip)
                setOnClickPendingIntent(R.id.widget_body, open(context))
                setOnClickPendingIntent(R.id.widget_toggle, toggleIntent(context, live))
                setOnClickPendingIntent(R.id.widget_next, command(context, WidgetCommands.NEXT))
                setOnClickPendingIntent(R.id.widget_previous, command(context, WidgetCommands.PREVIOUS))
            }

        /** Without a running player there is nothing to resume, so the button opens the app instead. */
        fun toggleIntent(context: Context, live: Boolean): PendingIntent =
            if (live) command(context, WidgetCommands.TOGGLE) else open(context)

        private fun open(context: Context): PendingIntent =
            PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), FLAGS)

        private fun command(context: Context, action: String): PendingIntent {
            val intent = Intent(context, WidgetCommands::class.java).setAction(action)
            return PendingIntent.getBroadcast(context, 0, intent, FLAGS)
        }

        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}

/** Private receiver for the widget buttons; other apps cannot send to it. */
class WidgetCommands : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val command = when (intent.action) {
            TOGGLE -> Command.Toggle
            NEXT -> Command.Skip(1)
            PREVIOUS -> Command.Skip(-1)
            else -> return
        }
        // The player may have been closed since the widget was drawn; then the widget returns to its idle look.
        PlaybackLink.commands?.invoke(command) ?: PlayerWidget.show(context, null)
    }

    companion object {
        const val TOGGLE = "dev.sputnik.radio.widget.TOGGLE"
        const val NEXT = "dev.sputnik.radio.widget.NEXT"
        const val PREVIOUS = "dev.sputnik.radio.widget.PREVIOUS"
    }
}
