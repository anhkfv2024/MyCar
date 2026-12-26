package io.github.sirionero.mycar.car

import io.github.sirionero.mycar.car.theme.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import io.github.sirionero.mycar.R
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Whether a [CarKeyboard] is on screen right now, so [CarUi] can give it the row of height the
 * bottom nav bar normally holds instead of squeezing it in above - a driver typing has no use
 * for Home/Apps/Settings shortcuts anyway, and the screen is small enough that the space matters.
 */
object CarKeyboardVisibility {
    val state = mutableStateOf(false)
}

/**
 * A keyboard the host draws itself.
 *
 * Text entry in a car can't use the phone's IME: the car UI lives in a Presentation on a
 * virtual display, where a system keyboard has nowhere sensible to appear, and a phone keyboard
 * is the wrong shape for a screen a driver glances at anyway. Android Auto draws its own for
 * the same reasons, so this does too - large keys, no long-press, no prediction.
 *
 * It is a pure function of [text]: every key reports the new string and holds no state beyond
 * which layer is showing. Laid out like a PC's keyboard rather than a phone's: shift and
 * backspace flank the letter block (top-right and bottom-left of it, same as a physical board),
 * not the space bar, so a fumbled reach for space never lands on delete instead. The letters are those
 * of myCar's language, or of the one chosen in "Keyboard" ([KeyboardSetting], [KeyboardLayout]): QWERTZ,
 * AZERTY, Greek, ЙЦУКЕН...; accented letters on a page of their own behind one key, beside ?123, and for
 * Greek and Russian Latin letters behind another ("abc"). With [latinFirst] (a field for a web address)
 * those open first.
 *
 * [onDismiss] is null wherever there's no keyboard-shown state independent of the screen itself
 * (a search template, sign-in) - there, the header's own back action is the only way out and no
 * dismiss button is drawn.
 *
 * With [clipboard], Paste and Copy keys share the phone's clipboard (see [CarClipboard]): Paste
 * adds its text where typing would, Copy puts [onCopy]'s choice there, or the whole [text].
 */
@Composable
fun CarKeyboard(
    text: String,
    onTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    submitIcon: Boolean = true,
    submitImage: ImageVector? = null,
    onDismiss: (() -> Unit)? = null,
    clipboard: Boolean = false,
    onCopy: (() -> Unit)? = null,
    latinFirst: Boolean = false,
) {
    var shifted by remember { mutableStateOf(false) }
    val context = LocalContext.current
    remember {
        KeyboardSetting.init(context)
        VietnameseInputSetting.init(context)
    }
    val choice by KeyboardSetting.choice.collectAsState()
    val viChoice by VietnameseInputSetting.choice.collectAsState()
    // The language changed mid-drive (Settings on the phone): the letters follow.
    val language by io.github.sirionero.mycar.AppLanguage.wantedTag.collectAsState()
    val layout = remember(choice, language) { KeyboardSetting.layout(context, choice) }
    val defaultViMode = remember(viChoice, language) {
        VietnameseInputSetting.resolve(viChoice, io.github.sirionero.mycar.AppLanguage.current(context).tag)
    }
    var viMode by remember(defaultViMode, latinFirst, layout.latin) {
        mutableStateOf(if (latinFirst || !layout.latin) ViInputMode.OFF else defaultViMode)
    }
    // Other letters: from their first page again. [base] is the letters the symbols go back to (Latin ones or not).
    val firstPage = if (latinFirst && !layout.latin) KeyPage.LATIN else KeyPage.LETTERS
    var page by remember(layout) { mutableStateOf(firstPage) }
    var base by remember(layout) { mutableStateOf(firstPage) }
    val symbols = page == KeyPage.SYMBOLS

    // A Paste read on the phone arrives a moment later: not into a field that has gone meanwhile.
    val open = remember { AtomicBoolean(true) }
    DisposableEffect(Unit) {
        CarKeyboardVisibility.state.value = true
        onDispose {
            open.set(false)
            CarKeyboardVisibility.state.value = false
        }
    }

    // The same field on the phone, for typing on its own keyboard: see [PhoneTyping].
    val latestChange by rememberUpdatedState(onTextChange)
    val latestSubmit by rememberUpdatedState(onSubmit)
    val latestDismiss by rememberUpdatedState(onDismiss)
    val latestText by rememberUpdatedState(text)
    val phoneField = remember {
        PhoneTyping.open(text, { latestChange(it) }, { latestSubmit() }, onDismiss?.let { { latestDismiss?.invoke() } })
    }
    DisposableEffect(phoneField) { onDispose { PhoneTyping.close(phoneField) } }
    LaunchedEffect(text) { PhoneTyping.carText(phoneField, text) }

    val accentsShown = page == KeyPage.ACCENTS && layout.hasAccents
    val rows = when (page) {
        KeyPage.SYMBOLS -> SYMBOL_ROWS
        KeyPage.ACCENTS -> if (accentsShown) layout.accents else layout.letters
        KeyPage.LATIN -> KeyboardLayout.QWERTY.letters
        KeyPage.LETTERS -> layout.letters
    }
    // On the accents' page the keys are as wide as the letters': its shorter rows centred, half the room either side.
    val pad = { row: Int -> if (accentsShown) layout.accentsPad(row) / 2f else 0f }
    val keyHeight = keyHeight(LocalConfiguration.current.screenHeightDp)
    // A letter typed: Shift lets go, and from the accents' page the letters come back.
    fun typed(label: String) {
        val updated = if (symbols || page == KeyPage.ACCENTS) {
            text + label
        } else {
            VietnameseIme.append(text, label, viMode)
        }
        onTextChange(updated)
        shifted = false
        if (page == KeyPage.ACCENTS) page = KeyPage.LETTERS
    }

    CompositionLocalProvider(LocalKeyHeight provides keyHeight) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (viMode == ViInputMode.VNI && page == KeyPage.LETTERS) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        "1234567890".forEach { digit ->
                            val label = digit.toString()
                            Key(label, Modifier.weight(1f), height = keyHeight * 0.8f) { typed(label) }
                        }
                    }
                }
                rows.dropLast(1).forEachIndexed { i, row ->
                    // A short page of accents: its empty rows keep their height, so the keyboard doesn't jump.
                    if (row.isEmpty()) {
                        Spacer(Modifier.height(keyHeight))
                        return@forEachIndexed
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (pad(i) > 0f) Spacer(Modifier.weight(pad(i)))
                        row.forEach { key ->
                            val label = if (shifted && !symbols) KeyboardLayout.shifted(key) else key
                            Key(label, Modifier.weight(1f)) { typed(label) }
                        }
                        if (pad(i) > 0f) Spacer(Modifier.weight(pad(i)))
                    }
                }

                // The bottom letter row: shift and backspace bookend it, exactly where a physical
                // keyboard puts them relative to the letter block, not down beside the space bar.
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (!symbols) {
                        Key(stringResource(if (shifted) R.string.car_keyboard_shift_on else R.string.car_keyboard_shift), Modifier.weight(1.6f)) { shifted = !shifted }
                    }
                    // A short last row of accents: Shift and Backspace stay at its ends, as wide as on the letters.
                    val last = rows.lastIndex
                    if (pad(last) > 0f) Spacer(Modifier.weight(pad(last)))
                    rows.last().forEach { key ->
                        val label = if (shifted && !symbols) KeyboardLayout.shifted(key) else key
                        Key(label, Modifier.weight(1f)) { typed(label) }
                    }
                    if (pad(last) > 0f) Spacer(Modifier.weight(pad(last)))
                    Key("⌫", Modifier.weight(1.6f)) {
                        if (text.isNotEmpty()) onTextChange(text.dropLast(1))
                    }
                }

                // Control row: no backspace here - it stays with the letters above, not next to the
                // key most likely to be hit right after it by mistake. Search/enter takes the
                // bottom-right corner, where a thumb expects it; dismiss (when offered) sits left of it.
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // From the symbols back to the letters they were opened from: Latin ones, on a Greek or Russian keyboard.
                    val backLabel = if (base == KeyPage.LATIN) KeyboardLayout.QWERTY.lettersLabel else layout.lettersLabel
                    Key(if (symbols) backLabel else "?123", Modifier.weight(1.4f)) {
                        if (symbols) {
                            page = base
                        } else {
                            base = if (page == KeyPage.LATIN) KeyPage.LATIN else KeyPage.LETTERS
                            page = KeyPage.SYMBOLS
                        }
                    }
                    // The accented letters' page, for the languages that have one (French, Italian...).
                    if (layout.hasAccents) {
                        Key(if (accentsShown) layout.lettersLabel else layout.accentsLabel, Modifier.weight(KeyboardLayout.PAGE_KEY_WEIGHT)) {
                            page = if (accentsShown) KeyPage.LETTERS else KeyPage.ACCENTS
                        }
                    }
                    // Vietnamese Telex / VNI / EN toggle for Latin layouts.
                    if (layout.latin) {
                        val active = viMode != ViInputMode.OFF
                        Key(
                            label = viMode.badge,
                            modifier = Modifier.weight(KeyboardLayout.PAGE_KEY_WEIGHT),
                            colors = if (active) {
                                GsColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                            } else {
                                null
                            },
                        ) {
                            val next = viMode.next()
                            viMode = next
                            if (!latinFirst) VietnameseInputSetting.set(context, next.id)
                        }
                    }
                    // Latin letters, for a keyboard whose letters aren't (Greek, Russian): addresses, e-mail, passwords.
                    // Each key says where it goes: "abc" to the Latin letters, "αβγ" back from them.
                    if (!layout.latin) {
                        val onLatin = page == KeyPage.LATIN || (symbols && base == KeyPage.LATIN)
                        Key(if (onLatin) layout.lettersLabel else KeyboardLayout.QWERTY.lettersLabel, Modifier.weight(KeyboardLayout.PAGE_KEY_WEIGHT)) {
                            page = if (onLatin) KeyPage.LETTERS else KeyPage.LATIN
                            base = page
                        }
                    }
                    if (clipboard) {
                        IconKey(painterResource(R.drawable.sym_content_paste), stringResource(R.string.car_keyboard_paste), Modifier.weight(1f)) {
                            CarClipboard.paste(context) { pasted -> if (open.get()) latestChange(latestText + pasted) }
                        }
                        IconKey(painterResource(R.drawable.sym_content_copy), stringResource(R.string.car_keyboard_copy), Modifier.weight(1f)) {
                            val copy = onCopy
                            if (copy != null) copy() else CarClipboard.copy(context, latestText)
                        }
                    }
                    // Narrower by the keys that change page, where there are some: the keys around keep their size.
                    val spaceWeight = KeyboardLayout.spaceWeight(onDismiss != null, layout.pageKeys + if (layout.latin) 1 else 0)
                    Key(stringResource(R.string.car_keyboard_space), Modifier.weight(spaceWeight)) { onTextChange("$text ") }
                    if (onDismiss != null) {
                        DismissKey(onDismiss, Modifier.weight(1.4f))
                    }
                    SubmitKey(Modifier.weight(1.6f), submitIcon, submitImage, onSubmit)
                }
            }
        }
    }
}

@Composable
private fun Key(
    label: String,
    modifier: Modifier = Modifier,
    height: Dp = LocalKeyHeight.current,
    colors: GsColors? = null,
    onClick: () -> Unit,
) {
    GsIconBox(
        onClick = onClick,
        modifier = modifier.height(height),
        colors = colors ?: GsColors(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface),
        shape = RoundedCornerShape(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DismissKey(onClick: () -> Unit, modifier: Modifier = Modifier) {
    GsIconBox(
        onClick = onClick,
        modifier = modifier.height(LocalKeyHeight.current),
        colors = GsColors(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant),
        shape = RoundedCornerShape(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.car_keyboard_hide))
        }
    }
}

/** A key drawn as an icon, for the clipboard's. */
@Composable
private fun IconKey(icon: Painter, description: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    GsIconBox(
        onClick = onClick,
        modifier = modifier.height(LocalKeyHeight.current),
        colors = GsColors(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface),
        shape = RoundedCornerShape(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = description)
        }
    }
}

@Composable
private fun SubmitKey(modifier: Modifier, search: Boolean, image: ImageVector?, onClick: () -> Unit) {
    GsIconBox(
        onClick = onClick,
        modifier = modifier.height(LocalKeyHeight.current),
        colors = GsColors(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary),
        shape = RoundedCornerShape(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                image ?: if (search) Icons.Filled.Search else Icons.Filled.ArrowBack,
                contentDescription = stringResource(R.string.car_keyboard_submit),
            )
        }
    }
}

/**
 * Big enough to hit on a bumpy road, small enough that four rows plus a field plus a few results
 * still fit. A 480-tall screen sets the floor; a taller one (LIVI's 1280x720) gets bigger keys.
 */
private fun keyHeight(screenHeightDp: Int): Dp = (screenHeightDp * 0.09f).dp.coerceIn(44.dp, 64.dp)

private val LocalKeyHeight = compositionLocalOf { 44.dp }

/**
 * Which of the keyboard's pages shows: its letters, its accented letters, Latin letters (on a Greek or
 * Russian keyboard), or numbers and symbols.
 */
private enum class KeyPage { LETTERS, ACCENTS, LATIN, SYMBOLS }

private val SYMBOL_ROWS = listOf(
    "1234567890".map { it.toString() },
    listOf("-", "/", ":", ";", "(", ")", "$", "&", "@", "\""),
    listOf(".", ",", "?", "!", "'", "#", "%", "*", "+", "="),
)
