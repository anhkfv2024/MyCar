package io.github.sirionero.mycar.car

import android.graphics.SurfaceTexture
import android.view.KeyEvent
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.car.design.MyCarSpace
import io.github.sirionero.mycar.car.theme.GsButton
import io.github.sirionero.mycar.car.theme.GsColors
import io.github.sirionero.mycar.car.theme.GsIconBox
import io.github.sirionero.mycar.mirror.PhoneApp
import io.github.sirionero.mycar.mirror.PhoneApps
import io.github.sirionero.mycar.mirror.PhoneMirror
import io.github.sirionero.mycar.mirror.TouchRelayService
import io.github.sirionero.mycar.shizuku.ShizukuHelper
import io.github.sirionero.mycar.shizuku.ShizukuVirtualDisplay
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Starts one or two phone apps side-by-side on the car screen.
 *
 * When Shizuku is authorized, apps render directly on privileged Shizuku `VirtualDisplay`s
 * embedded inside this screen — supporting single-app and dual-app split-screen modes without
 * any `MediaProjection` screen-sharing prompt.
 *
 * When Shizuku is not ready, falls back to [PhoneMirror] (`MediaProjection` screen mirroring).
 */
@Composable
fun PhoneAppsScreen() {
    val context = LocalContext.current
    remember {
        ShizukuHelper.loadSelected(context)
        ShizukuVirtualDisplay.loadPrefs(context)
    }
    val selected by ShizukuHelper.selectedApps.collectAsState()
    var showAll by remember { mutableStateOf(false) }

    var shizukuReady by remember(context) {
        mutableStateOf(ShizukuHelper.status(context) == ShizukuHelper.Status.READY)
    }
    LifecycleResumeEffect(context) {
        shizukuReady = ShizukuHelper.status(context) == ShizukuHelper.Status.READY
        onPauseOrDispose { }
    }

    val primaryPkg by ShizukuVirtualDisplay.primaryPackage.collectAsState()
    val secondaryPkg by ShizukuVirtualDisplay.secondaryPackage.collectAsState()
    val swapped by ShizukuVirtualDisplay.swapped.collectAsState()
    val splitRatio by ShizukuVirtualDisplay.splitRatio.collectAsState()
    val pickerTarget by ShizukuVirtualDisplay.pickerTarget.collectAsState()
    val touchDenied by ShizukuVirtualDisplay.touchDenied.collectAsState()

    val baseApps by produceState(initialValue = PhoneApps.cached() ?: emptyList(), context) {
        value = PhoneApps.cached() ?: withContext(Dispatchers.IO) {
            PhoneApps.installed(context).also { PhoneApps.warm(context) }
        }
    }
    val allApps by produceState(initialValue = baseApps, context, baseApps, selected) {
        val known = baseApps.map { it.packageName }.toSet()
        val missing = selected.filter { it !in known && it != context.packageName }
        if (missing.isEmpty()) {
            value = baseApps
            return@produceState
        }
        val extra = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            missing.mapNotNull { pkg ->
                runCatching {
                    val info = pm.getApplicationInfo(pkg, 0)
                    val label = runCatching { pm.getApplicationLabel(info).toString() }
                        .getOrNull()?.takeIf(String::isNotBlank) ?: pkg
                    val icon = runCatching {
                        pm.getApplicationIcon(info).toBitmap(width = 128, height = 128).asImageBitmap()
                    }.getOrNull()
                    PhoneApp(packageName = pkg, label = label, icon = icon)
                }.getOrNull()
            }
        }
        value = (baseApps + extra).sortedBy { it.label.lowercase() }
    }

    if (shizukuReady && primaryPkg != null && pickerTarget == null) {
        ShizukuStageScreen(
            primaryPkg = primaryPkg!!,
            secondaryPkg = secondaryPkg,
            swapped = swapped,
            splitRatio = splitRatio,
            touchDenied = touchDenied,
        )
        return
    }

    val visibleApps = remember(allApps, selected, showAll) {
        if (selected.isNotEmpty() && !showAll) {
            allApps.filter { it.packageName in selected }
        } else {
            allApps
        }
    }
    val resumeLabel = remember(allApps, primaryPkg, secondaryPkg) {
        val pLabel = primaryPkg?.let { pkg -> allApps.firstOrNull { it.packageName == pkg }?.label ?: pkg }
        val sLabel = secondaryPkg?.let { pkg -> allApps.firstOrNull { it.packageName == pkg }?.label ?: pkg }
        when {
            pLabel != null && sLabel != null -> "$pLabel | $sLabel"
            else -> pLabel
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ScreenHeader(stringResource(R.string.car_phone_apps_title))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (shizukuReady && resumeLabel != null) {
                    GsButton(onClick = { ShizukuVirtualDisplay.resumeStage() }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(resumeLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (selected.isNotEmpty()) {
                    GsButton(onClick = { showAll = !showAll }) {
                        Text(
                            stringResource(
                                if (showAll) R.string.shizuku_car_show_selected
                                else R.string.shizuku_car_show_all,
                            ),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(MyCarSpace.S))
        if (shizukuReady && pickerTarget == ShizukuVirtualDisplay.PickerTarget.SECONDARY) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(R.string.shizuku_split_pick_prompt),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    GsButton(onClick = { ShizukuVirtualDisplay.resumeStage() }) {
                        Text(stringResource(R.string.shizuku_split_single))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        } else {
            Text(
                stringResource(
                    if (shizukuReady) R.string.shizuku_stage_subtitle
                    else R.string.car_phone_apps_way_back,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
        }
        if (!shizukuReady && !TouchRelayService.enabled) {
            TouchRelayWarning()
            Spacer(Modifier.height(12.dp))
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 108.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(visibleApps) { app ->
                PhoneAppTile(app) {
                    if (shizukuReady) {
                        val targetSlot = if (pickerTarget == ShizukuVirtualDisplay.PickerTarget.SECONDARY) {
                            ShizukuVirtualDisplay.Slot.SECONDARY
                        } else {
                            ShizukuVirtualDisplay.Slot.PRIMARY
                        }
                        ShizukuVirtualDisplay.openInSlot(context, targetSlot, app.packageName) {
                            PhoneMirror.open(context, app.packageName)
                        }
                    } else {
                        PhoneMirror.open(context, app.packageName)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShizukuStageScreen(
    primaryPkg: String,
    secondaryPkg: String?,
    swapped: Boolean,
    splitRatio: Float,
    touchDenied: Boolean,
) {
    val context = LocalContext.current
    val frame by CarEnvironment.frame.collectAsState()
    val scale by CarSettings.scale.collectAsState()
    val dpi = (frame.densityDpi * scale).roundToInt().coerceAtLeast(120)
    var typingSlot by remember { mutableStateOf<ShizukuVirtualDisplay.Slot?>(null) }
    var draftText by remember { mutableStateOf("") }
    val onToggleKeyboard: (ShizukuVirtualDisplay.Slot) -> Unit = { slot ->
        typingSlot = if (typingSlot == slot) null else slot
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (secondaryPkg == null) {
            key(ShizukuVirtualDisplay.Slot.PRIMARY) {
                SlotPane(
                    slot = ShizukuVirtualDisplay.Slot.PRIMARY,
                    packageName = primaryPkg,
                    dpi = dpi,
                    showSplitButton = true,
                    onToggleKeyboard = onToggleKeyboard,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            val leftSlot = if (swapped) ShizukuVirtualDisplay.Slot.SECONDARY else ShizukuVirtualDisplay.Slot.PRIMARY
            val rightSlot = if (swapped) ShizukuVirtualDisplay.Slot.PRIMARY else ShizukuVirtualDisplay.Slot.SECONDARY
            val leftPkg = if (leftSlot == ShizukuVirtualDisplay.Slot.PRIMARY) primaryPkg else secondaryPkg
            val rightPkg = if (rightSlot == ShizukuVirtualDisplay.Slot.PRIMARY) primaryPkg else secondaryPkg

            Row(Modifier.fillMaxSize()) {
                key(leftSlot) {
                    SlotPane(
                        slot = leftSlot,
                        packageName = leftPkg,
                        dpi = dpi,
                        showSplitButton = false,
                        onToggleKeyboard = onToggleKeyboard,
                        modifier = Modifier.weight(splitRatio).fillMaxHeight(),
                    )
                }
                Box(
                    Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF323842))
                        .clickable { ShizukuVirtualDisplay.cycleSplitRatio(context) },
                )
                key(rightSlot) {
                    SlotPane(
                        slot = rightSlot,
                        packageName = rightPkg,
                        dpi = dpi,
                        showSplitButton = false,
                        onToggleKeyboard = onToggleKeyboard,
                        modifier = Modifier.weight(1f - splitRatio).fillMaxHeight(),
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.Black.copy(alpha = 0.72f),
                contentColor = Color.White,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { ShizukuVirtualDisplay.cycleSplitRatio(context) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            ShizukuVirtualDisplay.formatSplitRatio(splitRatio),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    TextButton(
                        onClick = { ShizukuVirtualDisplay.swapPanes() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            "⇄ ${stringResource(R.string.shizuku_split_swap)}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }

        if (touchDenied) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .fillMaxWidth(0.75f),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.shizuku_stage_touch_denied),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        val activeTyping = typingSlot
        if (activeTyping != null) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            draftText.ifEmpty { stringResource(R.string.shizuku_typing_placeholder) },
                            color = if (draftText.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                    GsButton(
                        onClick = { ShizukuVirtualDisplay.sendKey(activeTyping, KeyEvent.KEYCODE_DEL) },
                    ) {
                        Text("⌫")
                    }
                    GsButton(
                        onClick = {
                            if (draftText.isNotEmpty()) {
                                ShizukuVirtualDisplay.sendText(context, activeTyping, draftText, submit = false)
                                draftText = ""
                            }
                        },
                    ) {
                        Text(stringResource(R.string.shizuku_typing_insert))
                    }
                }
                CarKeyboard(
                    text = draftText,
                    onTextChange = { draftText = it },
                    onSubmit = {
                        ShizukuVirtualDisplay.sendText(context, activeTyping, draftText, submit = true)
                        draftText = ""
                        typingSlot = null
                    },
                    onDismiss = { typingSlot = null },
                    clipboard = true,
                )
            }
        }
    }
}

@Composable
private fun SlotPane(
    slot: ShizukuVirtualDisplay.Slot,
    packageName: String,
    dpi: Int,
    showSplitButton: Boolean,
    onToggleKeyboard: (ShizukuVirtualDisplay.Slot) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val loading by ShizukuVirtualDisplay.loading(slot).collectAsState()

    Box(modifier.background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            ShizukuVirtualDisplay.attachSurface(context, slot, st, w, h, dpi) {
                                PhoneMirror.open(context, packageName)
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            ShizukuVirtualDisplay.resize(slot, w, h, dpi)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            ShizukuVirtualDisplay.detachSurface(slot, st)
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                    setOnTouchListener { _, event ->
                        ShizukuVirtualDisplay.dispatchTouch(slot, event)
                        true
                    }
                }
            },
        )

        if (loading) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center).size(40.dp),
            )
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color.Black.copy(alpha = 0.68f),
            contentColor = Color.White,
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
        ) {
            Row(
                Modifier.padding(horizontal = 2.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { ShizukuVirtualDisplay.sendBack(slot) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.common_back),
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(
                    onClick = { onToggleKeyboard(slot) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Text(
                        "⌨",
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                if (showSplitButton) {
                    TextButton(
                        onClick = { ShizukuVirtualDisplay.startSplitPicker() },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            stringResource(R.string.shizuku_split_button),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                TextButton(
                    onClick = { ShizukuVirtualDisplay.openPickerFor(slot) },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        stringResource(R.string.shizuku_stage_apps),
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                IconButton(
                    onClick = { ShizukuVirtualDisplay.closeSlot(slot) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.common_close),
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Mirroring shows the phone whether or not touch works, so this warns rather than blocks -
 * the picture is still useful, it just cannot be driven from the car yet.
 */
@Composable
private fun TouchRelayWarning() {
    val context = LocalContext.current
    val frame by CarEnvironment.frame.collectAsState()
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Filled.Warning, contentDescription = null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MyCarSpace.XS)) {
                Text(stringResource(R.string.car_phone_apps_touch_off), style = MaterialTheme.typography.bodyMedium)
                // The same service turns the phone to the car's picture: on a wide one it would stand
                // small in the middle, between two bars.
                if (!PhoneMirror.uprightIn(frame.width, frame.height)) {
                    Text(stringResource(R.string.car_phone_apps_upright), style = MaterialTheme.typography.bodyMedium)
                }
            }
            GsButton(onClick = { PhoneApps.openAccessibilitySettings(context) }) { Text(stringResource(R.string.common_open)) }
        }
    }
}

@Composable
private fun PhoneAppTile(app: PhoneApp, onClick: () -> Unit) {
    GsIconBox(
        onClick = onClick,
        modifier = Modifier.height(120.dp),
        colors = GsColors(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(
            Modifier.fillMaxSize().padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            app.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(52.dp)) }
            Spacer(Modifier.height(8.dp))
            Text(
                app.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
