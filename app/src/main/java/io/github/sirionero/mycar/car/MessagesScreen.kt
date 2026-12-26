package io.github.sirionero.mycar.car

import io.github.sirionero.mycar.car.theme.*
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.notify.CarNotification
import io.github.sirionero.mycar.notify.CarNotifications
import io.github.sirionero.mycar.notify.ChatLine
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Lines a collapsed conversation shows; tapping it shows the rest the app sent. */
private const val COLLAPSED_LINES = 2

/**
 * A messaging app's recent conversations, the way Android Auto shows them: the app has no car
 * screen of its own, so each thread comes from the notification it has on the phone, newest
 * first, with reply and mark-as-read when the app offers them.
 */
@Composable
fun MessagesScreen(packageName: String) {
    val history by CarNotifications.history.collectAsState()
    val listening by CarNotifications.listening.collectAsState()
    val navigator = LocalCarNavigator.current
    val context = LocalContext.current.applicationContext
    val entry = remember(packageName) { findEntry(MESSAGING_PREFIX + packageName) }
    val label = entry?.label ?: history.firstOrNull { it.packageName == packageName }?.appLabel ?: stringResource(R.string.message_screen_title)
    val threads = history.filter { it.packageName == packageName }

    LaunchedEffect(history) {
        CarNotifications.dismissPopupFrom(packageName)
        CarNotifications.seenFrom(packageName)
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GsIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back), navigator::back)
            entry?.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))) }
            Text(label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }

        if (!listening) {
            AccessBanner { io.github.sirionero.mycar.notify.NotificationAccess.open(context) }
        }

        if (threads.isEmpty()) {
            Text(
                stringResource(R.string.message_empty, label),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(threads, key = { it.key }) { n ->
                    ConversationCard(
                        n,
                        onRead = { VoiceReply.read(n) },
                        onReply = { VoiceReply.reply(n) },
                        onMarkRead = { CarNotifications.markThreadRead(context, n) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationCard(n: CarNotification, onRead: () -> Unit, onReply: () -> Unit, onMarkRead: () -> Unit) {
    var expanded by rememberSaveable(n.key) { mutableStateOf(false) }
    // An app that posts plain notifications instead of a conversation still gets one line.
    val lines = n.lines.ifEmpty { listOf(ChatLine(n.title.ifBlank { n.appLabel }, n.text.ifBlank { n.title }, n.postedAt)) }
    val shown = if (expanded) lines else lines.takeLast(COLLAPSED_LINES)
    val dim = n.read || n.replied
    var quick by rememberSaveable(n.key) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable(enabled = lines.size > COLLAPSED_LINES) { expanded = !expanded },
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            NotificationIcon(n, size = 52.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        n.title.ifBlank { n.appLabel },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = if (dim) FontWeight.Medium else FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        "  ·  ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(n.postedAt))}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (!expanded && lines.size > COLLAPSED_LINES) {
                    Text(
                        (lines.size - COLLAPSED_LINES).let { pluralStringResource(R.plurals.message_earlier, it, it) },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                shown.forEach { MessageLine(it, showSender = n.isGroup) }
                if (quick) QuickReplies(n, Modifier.padding(top = 6.dp))
            }
            val loc = n.location
            val context = LocalContext.current
            val navigator = LocalCarNavigator.current
            val scope = rememberCoroutineScope()
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (n.replied) {
                    Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.message_replied), tint = MaterialTheme.colorScheme.primary)
                }
                if (loc != null) {
                    GsButton(
                        onClick = {
                            scope.launch {
                                LocationNavigator.navigateToLocation(context, navigator, CarEnvironment.frame.value, loc)
                            }
                        },
                    ) {
                        Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.message_navigate_short), Modifier.padding(start = 8.dp))
                    }
                }
                GsButton(onClick = onRead, tone = GsTone.Neutral) {
                    ReadGlyph(Modifier.size(20.dp))
                    Text(stringResource(R.string.message_read), Modifier.padding(start = 8.dp))
                }
                if (n.reply != null) {
                    GsButton(onClick = onReply, tone = GsTone.Tonal) {
                        ReplyGlyph(Modifier.size(20.dp))
                        Text(stringResource(R.string.message_reply), Modifier.padding(start = 8.dp))
                    }
                }
                if (n.reply != null) {
                    GsButton(onClick = { quick = !quick }, tone = GsTone.Neutral) {
                        Text(stringResource(if (quick) R.string.message_quick_replies_hide else R.string.message_quick_reply))
                    }
                }
                if (n.markRead != null) {
                    GsButton(onClick = onMarkRead, tone = GsTone.Neutral) { Text(stringResource(R.string.message_mark_read)) }
                }
            }
        }
    }
}

@Composable
private fun MessageLine(line: ChatLine, showSender: Boolean) {
    val sender = line.sender
    val text = when {
        sender == null -> stringResource(R.string.message_line_you, line.text)
        showSender -> stringResource(R.string.message_line_from, sender, line.text)
        else -> line.text
    }
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = if (line.sender == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}
