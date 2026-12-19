package dev.sputnik.radio

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** One short line that confirms what just happened, with at most one way to take it back or follow it up. */
internal data class Notice(val text: String, val action: String? = null, val onAction: () -> Unit = {})

/** The latest confirmation. A new one replaces the last; nothing queues up behind what the listener is doing. */
internal class Notices {
    var current by mutableStateOf<Notice?>(null)
        private set

    fun show(notice: Notice) { current = notice }
    fun clear(notice: Notice? = current) { if (current === notice) current = null }
}

internal val LocalNotices = staticCompositionLocalOf { Notices() }

private const val READ_MS = 3500L
private const val DECIDE_MS = 7000L

/** Shows the current confirmation above the content and takes it away again; one with an action stays longer. */
@Composable
internal fun NoticeBar(notices: Notices, modifier: Modifier = Modifier) {
    val notice = notices.current ?: return
    LaunchedEffect(notice) {
        delay(if (notice.action == null) READ_MS else DECIDE_MS)
        notices.clear(notice)
    }
    Surface(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 6.dp).widthIn(max = 540.dp).fillMaxWidth()
            .testTag("notice").semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 6.dp,
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(notice.text, Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (notice.action != null) {
                TextButton(onClick = { notices.clear(notice); notice.onAction() }, modifier = Modifier.testTag("noticeAction")) {
                    Text(notice.action, color = MaterialTheme.colorScheme.inversePrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * One line of text that travels when it is too long for its place. Its far end then fades out, so a letter
 * is never sliced by a hard edge; a line that fits stays crisp to its last letter. With reduced motion
 * the line does not move and is cut short with an ellipsis instead.
 */
@Composable
internal fun TravellingText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
) {
    if (LocalCalm.current) {
        Text(text, modifier, style = style, color = color, fontWeight = fontWeight, textAlign = textAlign, maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }
    var room by remember { mutableStateOf(0) }
    var needed by remember(text) { mutableStateOf(0) }
    val travelling = room in 1 until needed
    Text(
        text,
        modifier.onSizeChanged { room = it.width }
            .then(if (travelling) Modifier.fadedEnds() else Modifier)
            .basicMarquee(),
        style = style, color = color, fontWeight = fontWeight, textAlign = textAlign, maxLines = 1, overflow = TextOverflow.Clip,
        onTextLayout = { needed = it.size.width },
    )
}

/**
 * Only the far end fades: that is where the line is cut while it rests, which is most of the time.
 * The near end stays sharp, so the first letter of a resting line is never dimmed.
 */
private fun Modifier.fadedEnds(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = (20.dp.toPx() / size.width).coerceAtMost(0.25f)
        val rightToLeft = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
        val stops = if (rightToLeft) arrayOf(0f to Color.Transparent, fade to Color.Black, 1f to Color.Black)
        else arrayOf(0f to Color.Black, 1f - fade to Color.Black, 1f to Color.Transparent)
        drawRect(Brush.horizontalGradient(*stops), blendMode = BlendMode.DstIn)
    }

/** An icon-only control that says what it does when it is pressed and held, the way Android's own icons do. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Hinted(label: String, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        content = content,
    )
}
