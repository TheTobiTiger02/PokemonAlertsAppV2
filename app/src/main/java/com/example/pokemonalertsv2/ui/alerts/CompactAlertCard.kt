package com.example.pokemonalertsv2.ui.alerts

import com.example.pokemonalertsv2.util.AppText
import androidx.compose.ui.res.stringResource
import com.example.pokemonalertsv2.ui.theme.OnBrightAccent
import androidx.compose.runtime.derivedStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pokemonalertsv2.data.alertPreferencesDataStore
import com.example.pokemonalertsv2.data.AlertPreferences
import com.example.pokemonalertsv2.data.AlertCardStyle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star as OutlinedStar
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.PokemonAlert
import com.example.pokemonalertsv2.data.godex.GoDexMatchResult
import com.example.pokemonalertsv2.util.TimeUtils
import com.example.pokemonalertsv2.util.TravelTime

/**
 * One alert as a dense row: sprite, title, category and place, one line of numbers, and the
 * countdown. Six or seven fit on a phone where the map-preview card fitted one and a bit.
 *
 * Tap opens the detail page, the map button navigates, and a long press (or the countdown
 * column) offers everything else the large card had as buttons.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CompactAlertCard(
    alert: PokemonAlert,
    distanceInfo: AlertDistanceInfo,
    goDexStatus: GoDexMatchResult = NoGoDexMatch,
    onOpenMaps: () -> Unit,
    onShowDetails: () -> Unit,
    onSecondaryAction: (AlertSecondaryAction) -> Unit,
    cardContext: AlertCardContext = AlertCardContext.LIVE,
    snoozeEnabled: Boolean = cardContext == AlertCardContext.LIVE,
    isGoing: Boolean = false,
    huntTarget: Boolean = false,
    onGoingClick: (() -> Unit)? = null,
    countdownClock: State<Long> = rememberCountdownClock(),
    isDismissed: Boolean = false,
    modifier: Modifier = Modifier
) {
    val visualStyle = remember(alert) { resolveAlertVisualStyle(alert) }
    val title = remember(alert, goDexStatus.status) { formatAlertTitle(alert, goDexStatus.status) }
    val subtitle = remember(alert) { formatAlertSubtitle(alert) }
    val endMillis = remember(alert.endTime) { TimeUtils.parseEndTimeToMillis(alert.endTime) }
    val accent = Color(visualStyle.category.accentArgb)
    val onAccent = if (accent.luminance() > 0.55f) OnBrightAccent else Color.White
    // Derived: the card recomposes when these flip, not on every countdown tick.
    val isExpired by remember(endMillis, countdownClock) {
        derivedStateOf { endMillis?.let { it <= countdownClock.value } ?: false }
    }
    val policy = alertActionPolicy(
        context = cardContext,
        isExpired = isExpired,
        snoozeEnabled = snoozeEnabled,
        hasGoingAction = onGoingClick != null,
        isDismissed = isDismissed,
        isFavorite = LocalFavoriteAlerts.current?.ids?.contains(alert.uniqueId)
    )
    val lateWarning by remember(endMillis, distanceInfo.walkingDurationSeconds, countdownClock) {
        derivedStateOf {
            TravelTime.expiresBeforeArrival(
                walkingDurationSeconds = distanceInfo.walkingDurationSeconds,
                remainingMillis = endMillis?.minus(countdownClock.value)
            )
        }
    }
    val details = remember(alert, distanceInfo) { compactDetailLine(alert, distanceInfo) }
    val questTask = remember(alert) { questAlertPresentation(alert)?.task }
    var menuOpen by remember { mutableStateOf(false) }
    val picture = remember { RowPicture() }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        // The long-press menu opens wherever it fits, often over the neighbouring cards, so
        // the card it belongs to is outlined while it is open.
        border = BorderStroke(
            width = if (huntTarget || isGoing || menuOpen) 2.dp else 1.dp,
            color = if (huntTarget || isGoing || menuOpen) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 84.dp)
                    .combinedClickable(
                        onClick = {
                            AlertPictureTravel.leave(alert, picture)
                            onShowDetails()
                        },
                        onLongClick = { menuOpen = true },
                        onLongClickLabel = stringResource(R.string.alerts_more_actions)
                    )
                    .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CompactAlertSprite(alert = alert, accent = accent, picture = picture)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (LocalFavoriteAlerts.current?.ids?.contains(alert.uniqueId) == true) {
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = stringResource(R.string.alerts_favourite),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp).padding(end = 2.dp)
                            )
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val statusPrefix = when {
                        isGoing -> stringResource(R.string.alerts_going)
                        huntTarget -> stringResource(R.string.alerts_hunt_target)
                        distanceInfo.isInRange -> stringResource(R.string.alerts_in_range)
                        lateWarning -> stringResource(R.string.alerts_ends_before_you_arrive)
                        else -> null
                    }
                    val line = listOfNotNull(statusPrefix, details.takeIf { it.isNotEmpty() })
                        .joinToString(" · ")
                    if (line.isNotEmpty()) {
                        Text(
                            text = line,
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                lateWarning && statusPrefix == "Ends before you arrive" -> MaterialTheme.colorScheme.error
                                statusPrefix != null -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    questTask?.let { task ->
                        Text(
                            text = task,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    checklistBadgeLine(rememberChecklistBadges(alert))?.let { badgeLine ->
                        Text(
                            text = badgeLine,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(modifier = Modifier.padding(end = 8.dp)) {
                        // In history every row has ended; a red EXPIRED on each one is noise.
                        if (isExpired && cardContext == AlertCardContext.HISTORY) {
                            Text(
                                text = endMillis?.let { "Ended " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(it)) } ?: "Ended",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            AlertCountdownBadge(
                                endTime = alert.endTime,
                                categoryAccent = accent,
                                categoryOnAccent = onAccent,
                                countdownClock = countdownClock
                            )
                        }
                    }
                    if (policy.showNavigate) {
                        IconButton(
                            onClick = onOpenMaps,
                            colors = IconButtonDefaults.iconButtonColors(
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_map),
                                contentDescription = stringResource(R.string.alerts_navigate_to_x, alert.cleanPokemonName)
                            )
                        }
                    }
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (policy.showGoing && onGoingClick != null) {
                    DropdownMenuItem(
                        text = { Text(if (isGoing) stringResource(R.string.alerts_stop_going) else stringResource(R.string.alerts_i_m_going)) },
                        leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onGoingClick()
                        }
                    )
                    HorizontalDivider()
                }
                policy.overflowActions.forEach { action ->
                    DropdownMenuItem(
                        text = { Text(action.menuLabel) },
                        leadingIcon = { AlertSecondaryActionIcon(action) },
                        onClick = {
                            menuOpen = false
                            onSecondaryAction(action)
                        }
                    )
                }
            }
        }
    }
}

internal val AlertSecondaryAction.menuLabel: String
    get() = when (this) {
        AlertSecondaryAction.SNOOZE -> AppText.get(R.string.alerts_snooze)
        AlertSecondaryAction.PICTURE_IN_PICTURE -> AppText.get(R.string.alerts_open_in_picture_in_picture)
        AlertSecondaryAction.SHARE -> AppText.get(R.string.alerts_share)
        AlertSecondaryAction.DISMISS -> AppText.get(R.string.alerts_dismiss)
        AlertSecondaryAction.RESTORE -> AppText.get(R.string.alerts_restore)
        AlertSecondaryAction.FAVORITE -> AppText.get(R.string.alerts_add_to_favourites)
        AlertSecondaryAction.UNFAVORITE -> AppText.get(R.string.alerts_remove_from_favourites)
    }

/** The leading icon both alert menus use, so every entry carries one. */
@Composable
internal fun AlertSecondaryActionIcon(action: AlertSecondaryAction) {
    when (action) {
        AlertSecondaryAction.SNOOZE -> Icon(Icons.Filled.Notifications, contentDescription = null)
        AlertSecondaryAction.PICTURE_IN_PICTURE -> Icon(painterResource(R.drawable.ic_pip), contentDescription = null)
        AlertSecondaryAction.SHARE -> Icon(Icons.Filled.Share, contentDescription = null)
        AlertSecondaryAction.DISMISS -> Icon(Icons.Filled.Close, contentDescription = null)
        AlertSecondaryAction.RESTORE -> Icon(Icons.Filled.Refresh, contentDescription = null)
        AlertSecondaryAction.FAVORITE -> Icon(Icons.Outlined.OutlinedStar, contentDescription = null)
        AlertSecondaryAction.UNFAVORITE -> Icon(Icons.Filled.Star, contentDescription = null)
    }
}

/**
 * The numbers worth reading at a glance: how far away it is, then IV and CP. Distance leads
 * because a status prefix ("Ends before you arrive") used to push it off the end of the line
 * exactly when it mattered most. Anything missing drops out. A quest's task gets its own
 * line, and weather stays on the detail page.
 */
internal fun compactDetailLine(alert: PokemonAlert, distanceInfo: AlertDistanceInfo): String = buildList {
    distanceInfo.distanceText?.takeIf { it.isNotBlank() }?.let(::add)
    distanceInfo.walkingText?.takeIf { it.isNotBlank() }?.let(::add)
    val iv = if (alert.isWeatherChange && alert.newIv != null) alert.newIv else alert.formattedIv
    iv?.let { add("IV $it") }
    alert.displayCp?.let { add("CP $it") }
}.joinToString(" · ")

@Composable
private fun CompactAlertSprite(alert: PokemonAlert, accent: Color, picture: RowPicture) {
    val context = LocalContext.current
    val url = alert.thumbnailUrl?.takeIf { it.isNotBlank() }
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.size(52.dp),
            shape = CircleShape,
            color = accent.copy(alpha = 0.14f)
        ) {}
        if (url != null) {
            AsyncImage(
                model = remember(url) {
                    ImageRequest.Builder(context).data(url).crossfade(false).build()
                },
                contentDescription = null,
                onSuccess = { picture.drawable = it.result.drawable },
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(42.dp).onPlaced { picture.place = it },
                placeholder = painterResource(R.drawable.ic_placeholder),
                error = painterResource(R.drawable.ic_placeholder)
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_placeholder),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(36.dp)
            )
        }
    }
}

/** The row style the user picked in Appearance; compact until the preference loads. */
@Composable
internal fun rememberAlertCardStyle(): AlertCardStyle {
    val context = LocalContext.current
    val style by remember(context) {
        AlertPreferences(context.alertPreferencesDataStore).cardStyle
    }.collectAsStateWithLifecycle(initialValue = AlertCardStyle.COMPACT)
    return style
}

/** A feed or history row in the chosen [style]. Parameters mirror [AlertCard]. */
@Composable
internal fun AlertListItem(
    style: AlertCardStyle,
    alert: PokemonAlert,
    distanceInfo: AlertDistanceInfo,
    goDexStatus: GoDexMatchResult = NoGoDexMatch,
    onOpenMaps: () -> Unit,
    onShowDetails: () -> Unit,
    onSecondaryAction: (AlertSecondaryAction) -> Unit,
    cardContext: AlertCardContext = AlertCardContext.LIVE,
    isGoing: Boolean = false,
    huntTarget: Boolean = false,
    onGoingClick: (() -> Unit)? = null,
    countdownClock: State<Long> = rememberCountdownClock(),
    isDismissed: Boolean = false,
    modifier: Modifier = Modifier
) {
    when (style) {
        AlertCardStyle.COMPACT -> CompactAlertCard(
            alert = alert, distanceInfo = distanceInfo, goDexStatus = goDexStatus,
            onOpenMaps = onOpenMaps, onShowDetails = onShowDetails, onSecondaryAction = onSecondaryAction,
            cardContext = cardContext, isGoing = isGoing, huntTarget = huntTarget,
            onGoingClick = onGoingClick, countdownClock = countdownClock, isDismissed = isDismissed,
            modifier = modifier
        )
        AlertCardStyle.LARGE -> AlertCard(
            alert = alert, distanceInfo = distanceInfo, goDexStatus = goDexStatus,
            onOpenMaps = onOpenMaps, onShowDetails = onShowDetails, onSecondaryAction = onSecondaryAction,
            cardContext = cardContext, isGoing = isGoing, huntTarget = huntTarget,
            onGoingClick = onGoingClick, countdownClock = countdownClock, isDismissed = isDismissed,
            modifier = modifier
        )
    }
}
