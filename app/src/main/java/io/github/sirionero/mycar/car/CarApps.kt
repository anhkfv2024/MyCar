package io.github.sirionero.mycar.car

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.sirionero.mycar.ProjectedContent
import io.github.sirionero.mycar.R

/**
 * A screen myCar renders itself inside the projected UI.
 *
 * [id] is what appears in the launcher and in [CarScreen.App]; keeping it a plain string rather
 * than a sealed subtype means a third-party app can be described the same way later.
 */
class CarApp(
    val id: String,
    /** Its name in English, for places without a screen (the log, voice matching). */
    val label: String,
    val icon: ImageVector,
    /** Its name in myCar's language; null for a [label] that is a name. */
    @StringRes val title: Int? = null,
    val content: @Composable () -> Unit,
) {
    /** What the car's screen calls it: in myCar's language, or [label] as it is. */
    val shownLabel: String
        @Composable get() = title?.let { stringResource(it) } ?: label
}

/** Built-in apps. Third-party (Android Auto) apps are a later step and will register here too. */
object CarApps {

    val all: List<CarApp> = listOf(
        CarApp("web", "Browser", Icons.Filled.Search, R.string.car_apps_browser) {
            val requested by BrowserRequests.url.collectAsState()
            var activeStamp by remember { mutableLongStateOf(0L) }
            var activeUrl by remember { mutableStateOf<String?>(null) }
            if (requested != null && requested!!.first != activeStamp) {
                activeStamp = requested!!.first
                activeUrl = requested!!.second
            }
            LaunchedEffect(activeStamp) {
                if (activeStamp != 0L) BrowserRequests.consume(activeStamp)
            }
            key(activeStamp) {
                WebApp(content = activeUrl ?: ProjectedContent.resolve(LocalContext.current))
            }
        },
        CarApp("phone", "Screen sharing", Icons.Filled.Share, R.string.car_apps_screen_sharing) {
            PhoneAppsScreen()
        },
        CarApp("dialer", "Phone", Icons.Filled.Call, R.string.car_apps_phone) {
            PhoneDialerScreen()
        },
        CarApp("settings", "Settings", Icons.Filled.Settings, R.string.common_settings) {
            CarSettingsScreen()
        },
        CarApp("plancia", "Plancia", Icons.Filled.Home) {
            PlanciaScreen()
        },
        CarApp("cinema", "Cinema", Icons.Filled.PlayArrow) {
            CinemaScreen()
        },
        CarApp("games", "Games", Icons.Filled.Star, R.string.car_apps_games) {
            GamesScreen()
        },
        CarApp("speedometer", "Speedometer", Icons.Filled.Star, R.string.car_widget_speedometer) {
            SpeedometerScreen()
        },
    )

    fun find(id: String): CarApp? = all.firstOrNull { it.id == id }
}
