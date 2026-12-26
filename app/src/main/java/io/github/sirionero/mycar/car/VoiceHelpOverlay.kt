package io.github.sirionero.mycar.car

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.car.theme.GsIconButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the assistant understands, shown on the car screen when the driver says "help". */
object VoiceHelp {
    private val _shown = MutableStateFlow(false)
    val shown: StateFlow<Boolean> = _shown.asStateFlow()

    fun show() { _shown.value = true }
    fun hide() { _shown.value = false }

    /** Say this, and this happens. Kept in step with [AssistantCommands]. */
    val COMMANDS = listOf(
        "Navigate to…" to "Directions there. Add \"with Organic Maps\" to pick the app",
        "Play…" to "A song, artist, or album in the open music app",
        "Pause · Resume · Next · Previous" to "Control the music",
        "What's playing" to "The song and artist",
        "Call…" to "A contact by name",
        "Call back · Redial" to "The last call that came in, or the last one made",
        "Read my messages · Reply to…" to "New messages read aloud, or an answer to someone who wrote",
        "Stop navigation" to "End the route",
        "When do I arrive?" to "The arrival time and the time left on the route",
        "Open…" to "Any app, like Browser, Phone, or Screen sharing",
        "Exit" to "Back to the car's own screen",
        "Go home · Open apps · Settings" to "Move around myCar",
        "What time is it · Weather" to "The time, or the forecast",
        "Help" to "This list",
    )
}

private val ASK_HOME_ASSISTANT = "Anything else" to "Home Assistant answers it: your home, and any question its voice assistant knows."

/** The command list over the car screen: read it at a glance, tap the cross or wait to dismiss. */
@Composable
fun VoiceHelpOverlay(modifier: Modifier = Modifier) {
    val shown by VoiceHelp.shown.collectAsState()
    if (!shown) return
    // A list left up would cover the map for the rest of the drive.
    LaunchedEffect(Unit) {
        delay(30_000)
        VoiceHelp.hide()
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.extraLarge,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = modifier.padding(16.dp).widthIn(max = 640.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(
                    AssistantLanguage.label("You can say"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(top = 6.dp),
                )
                GsIconButton(Icons.Filled.Close, stringResource(R.string.common_close), VoiceHelp::hide)
            }
            // Full width, so a drag anywhere on the card scrolls, not just one on the words.
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // What isn't on the list goes to Home Assistant, when it's there to ask (AssistantBrain).
                val (asked, answered) = ASK_HOME_ASSISTANT
                val rest = if ((GeminiBrain.ready || AssistantBrain.ready)) listOf(AssistantLanguage.label(asked) to AssistantLanguage.label(answered)) else emptyList()
                ((AssistantLanguage.help() ?: VoiceHelp.COMMANDS) + rest).forEach { (say, does) ->
                    Column(Modifier.fillMaxWidth()) {
                        Text(say, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(does, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
