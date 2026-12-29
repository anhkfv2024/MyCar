package io.github.sirionero.mycar.ui

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.ParkedCar
import io.github.sirionero.mycar.R

@Composable
internal fun ParkedCarCard() {
    val context = LocalContext.current
    LaunchedEffect(context) { ParkedCar.load(context) }
    val spot by ParkedCar.spot.collectAsState()
    val current = spot

    Spacer(Modifier.height(16.dp))
    SettingsCard {
        if (current == null) {
            SettingsRow(
                title = stringResource(R.string.parked_car_title),
                subtitle = stringResource(R.string.parked_car_empty_detail),
                icon = Icons.Filled.LocationOn,
                trailing = {
                    OutlinedButton(
                        onClick = {
                            val before = ParkedCar.spot.value?.savedAtMs
                            ParkedCar.saveLastKnown(context)
                            val saved = ParkedCar.spot.value?.savedAtMs != before
                            if (!saved) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.parked_car_no_gps),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    ) {
                        Text(stringResource(R.string.parked_car_save_button))
                    }
                },
            )
        } else {
            val relativeTime = DateUtils.getRelativeTimeSpanString(
                current.savedAtMs,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
            ).toString()
            val subtitle = buildString {
                if (current.carName.isNotBlank()) append(current.carName).append(" · ")
                append(relativeTime)
                append("\n")
                append(current.coordsLabel())
            }
            SettingsRow(
                title = stringResource(R.string.parked_car_title),
                subtitle = subtitle,
                icon = Icons.Filled.LocationOn,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 14.dp),
            ) {
                Button(
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(current.walkMapsUri()))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(intent) }
                    },
                ) {
                    Text(stringResource(R.string.parked_car_directions))
                }
                OutlinedButton(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, current.shareText())
                        }
                        runCatching {
                            context.startActivity(
                                Intent.createChooser(send, context.getString(R.string.parked_car_share))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                ) {
                    Text(stringResource(R.string.parked_car_share))
                }
                TextButton(onClick = { ParkedCar.clear(context) }) {
                    Text(stringResource(R.string.parked_car_clear))
                }
            }
        }
    }
}
