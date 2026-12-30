package com.example.pokemonalertsv2.hunt

import com.example.pokemonalertsv2.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pokemonalertsv2.raidwatch.RaidWatchController
import com.example.pokemonalertsv2.raidwatch.RaidWatchStore
import kotlinx.coroutines.launch
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.Context
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.pokemonalertsv2.health.HealthDataReader
import com.example.pokemonalertsv2.health.WatchDataPanel
import com.example.pokemonalertsv2.health.WatchStats
import com.example.pokemonalertsv2.ui.theme.ShinyGold
import com.example.pokemonalertsv2.util.AppText
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.pokemonalertsv2.ui.components.keepScrollInSheet
import androidx.compose.foundation.layout.BoxWithConstraints

/**
 * How a hunt went: where it led and what was caught there on the map, then one sentence of
 * numbers and every catch.
 *
 * Shown by the app for as long as the summary is waiting to be seen -- straight after
 * stopping in the app, or on the next open after stopping from the floating map -- and from
 * the hunt history.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HuntSummarySheet(summary: HuntSummary, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Offered only while that raid's info is actually still up: it ends on its own when the
    // raid does, or from its own notification.
    val watchedRaid by remember(context) { RaidWatchStore(context).watched }
        .collectAsStateWithLifecycle(initialValue = null)
    val watchShown by remember(context) { HealthDataReader.showWatchStats(context) }.collectAsStateWithLifecycle(initialValue = false)
    var watch by remember(summary.startedAtMillis, summary.watch) { mutableStateOf(summary.watch) }
    val track = remember(summary.track) { summary.trackPoints }
    val hasMap = track.size >= 2 || summary.catches.any { it.point != null }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null,
        modifier = Modifier.testTag("hunt_summary")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .keepScrollInSheet()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Box {
                if (hasMap) {
                    HuntPathMap(track, summary.catches, Modifier.fillMaxWidth().height(340.dp).testTag("hunt_summary_map"))
                }
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    MapButton(Icons.Filled.Close, stringResource(R.string.catchroutes_close), onDismiss)
                    MapButton(Icons.Filled.Share, stringResource(R.string.hunt_share)) { shareHunt(context, summary) }
                }
            }
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = summary.name + ", " + huntDayAndTime(summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = if (hasMap) 16.dp else 4.dp)
                )
                Text(
                    text = huntResult(context, summary),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = huntNumbers(context, summary, watch.takeIf { watchShown }),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 16.dp)
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                summary.catches.forEach { catch ->
                    CatchRow(catch)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                WatchDataPanel(
                    startMillis = summary.startedAtMillis,
                    endMillis = summary.endedAtMillis,
                    stored = summary.watch,
                    onRead = {
                        watch = it
                        HuntRepository.getInstance(context).updateWatchStats(summary.startedAtMillis, it)
                    },
                    folded = true,
                    modifier = Modifier.padding(top = 4.dp)
                )

                val raid = summary.raidWatchStillShowing
                if (raid != null && watchedRaid != null) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                RaidWatchController.stop(context)
                                HuntRepository.getInstance(context).forgetSummaryRaid()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                    ) {
                        Text(stringResource(R.string.hunt_dismiss_x_raid_info, raid))
                    }
                }
            }
        }
    }
}

@Composable
private fun MapButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp, modifier = Modifier.size(48.dp)) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp)) }
    }
}

/** "3 caught in 45 min". */
private fun huntResult(context: Context, summary: HuntSummary): String {
    val duration = formatHuntDuration(summary.activeMillis)
    val count = summary.catches.size
    return if (count == 0) context.getString(R.string.hunt_nothing_caught_in, duration)
    else context.resources.getQuantityString(R.plurals.hunt_x_caught_in, count, count, duration)
}

/** "825 m walked at 1.1 km/h, 2,200 steps, heart rate 105 on average." */
private fun huntNumbers(context: Context, summary: HuntSummary, watch: WatchStats?): String {
    val distance = formatHuntDistance(summary.distanceMeters)
    val pace = formatHuntPace(summary)
    return listOfNotNull(
        if (pace == null) context.getString(R.string.hunt_x_walked, distance) else context.getString(R.string.hunt_x_walked_at, distance, pace),
        watch?.steps?.takeIf { it > 0 }?.let {
            context.resources.getQuantityString(R.plurals.hunt_x_steps, it.toInt(), String.format(Locale.getDefault(), "%,d", it))
        },
        watch?.averageHeartRate?.let { context.getString(R.string.hunt_heart_rate_x, it) }
    ).joinToString(", ", postfix = ".")
}

/** "Shiny, 87% IV, CP 512", or null when the alert said nothing about it. */
private fun catchDetail(context: Context, catch: HuntCatch): String? = listOfNotNull(
    if (catch.shiny) context.getString(R.string.alerts_shiny_2) else null,
    catch.iv?.let { context.getString(R.string.hunt_iv_percent, it) },
    catch.cp?.let { context.getString(R.string.alerts_cp_x, it.toString()) }
).joinToString(", ").takeIf { it.isNotEmpty() }

private fun shareHunt(context: Context, summary: HuntSummary) {
    val text = buildList {
        add(summary.name + ", " + huntDayAndTime(summary))
        add(huntResult(context, summary) + ". " + huntNumbers(context, summary, watch = null))
        summary.catches.forEach { catch -> add(listOfNotNull(catch.name, catchDetail(context, catch)).joinToString(": ")) }
    }.joinToString("\n")
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, context.getString(R.string.hunt_share)))
}

@Composable
private fun CatchRow(catch: HuntCatch) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CatchAvatar(catch, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = catch.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            catchDetail(LocalContext.current, catch)?.let { detail ->
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (catch.shiny || catch.isHundo) specialCatchColor() else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            text = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(catch.atMillis)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** [ShinyGold], darkened on a light surface until it reads as text. */
@Composable
private fun specialCatchColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) ShinyGold else Color(0xFF8A5A00)

/** "Tue 29 Dec, 22:20 to 23:05". */
private fun huntDayAndTime(summary: HuntSummary): String {
    val day = SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMM"), Locale.getDefault())
    val time = DateFormat.getTimeInstance(DateFormat.SHORT)
    return day.format(Date(summary.startedAtMillis)) + ", " +
        AppText.get(R.string.hunt_time_from_to, time.format(Date(summary.startedAtMillis)), time.format(Date(summary.endedAtMillis)))
}

@Composable
internal fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        // A tile shares its row with up to two others, so on a narrow phone a value such as
        // "1 h 05 min" drops a type size rather than being cut off.
        BoxWithConstraints {
        val narrow = maxWidth < 96.dp
        Column(
            modifier = Modifier.padding(horizontal = if (narrow) 8.dp else 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = if (narrow) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        }
    }
}

/** "14:05 – 15:20" on the hunt's day. */
internal fun huntTimeRange(summary: HuntSummary): String {
    val time = DateFormat.getTimeInstance(DateFormat.SHORT)
    return "${time.format(Date(summary.startedAtMillis))} – ${time.format(Date(summary.endedAtMillis))}"
}
