@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.pokemonalertsv2.ui.alerts

import com.example.pokemonalertsv2.ui.theme.Dimens
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.AffectedAlert
import com.example.pokemonalertsv2.data.AlertPreferences
import com.example.pokemonalertsv2.data.PokemonAlert
import com.example.pokemonalertsv2.ui.counters.RaidCountersActions
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.pokemonalertsv2.ui.motion.appSharedAxisX
import com.example.pokemonalertsv2.ui.counters.RaidCountersScreen
import com.example.pokemonalertsv2.ui.counters.RaidCountersUiState
import com.example.pokemonalertsv2.data.alertPreferencesDataStore
import com.example.pokemonalertsv2.tracking.isEligibleArrivalDestination
import com.example.pokemonalertsv2.tracking.rememberArrivalTrackingUiController
import com.example.pokemonalertsv2.util.TimeUtils
import com.example.pokemonalertsv2.util.validAlertCoordinates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("ContextCastToActivity")
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlertDetailScreen(
    alert: PokemonAlert,
    onBack: (() -> Unit)? = null,
    isInPictureInPicture: Boolean = false,
    onEnterPictureInPicture: (() -> Unit)? = null,
    // Defaulted so existing call sites and previews keep compiling untouched.
    raidCountersState: RaidCountersUiState = RaidCountersUiState(),
    raidCountersActions: RaidCountersActions = RaidCountersActions.Noop,
    /** Land straight on counters, e.g. from the boss picker or the raid watch notification's Counters action. */
    startOnCounters: Boolean = false,
    /** The Pokémon of the list row this page was opened from, still on its way to the map. */
    pictureTravel: AlertPictureTravel? = null
) {
    if (isInPictureInPicture) {
        AlertPictureInPictureContent(alert = alert)
        return
    }

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val arrivalTracking = rememberArrivalTrackingUiController(
        onMessage = { text -> scope.launch { snackbarHostState.showSnackbar(text) } }
    )
    val isGoing = arrivalTracking.isTracking(alert)
    val goDexStatus = rememberGoDexStatus(alert)
    val actionBarClearance = 84.dp +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val picture = rememberHeroPicture(alert, pictureTravel)
    var showSnoozeDialog by remember { mutableStateOf(false) }
    var showExpandedImage by remember(alert.uniqueId) { mutableStateOf(false) }
    var defaultSnoozeMinutes by remember { mutableStateOf(10) }
    LaunchedEffect(context) {
        defaultSnoozeMinutes = withContext(Dispatchers.IO) {
            AlertPreferences(context.alertPreferencesDataStore).snoozeDuration.first()
        }
    }
    // The counters are a screen, not a card. Mirrors the SettingsScreen destination
    // pattern -- this project has no Compose Navigation, and a separate Activity would mean
    // duplicating AlertDetailActivity's 45-extra alert flattening and losing PiP.
    // Keyed on the alert so onNewIntent replacing it drops back to the detail view.
    var countersOpen by rememberSaveable(alert.uniqueId) { mutableStateOf(startOnCounters) }
    LaunchedEffect(startOnCounters) {
        if (startOnCounters) countersOpen = true
    }
    val openCounters = { countersOpen = true }
    // A raid picked by hand has no place, so there is no detail view worth uncovering: Back leaves the page.
    val countersOnly = startOnCounters && alert.latitude == null && alert.longitude == null
    BackHandler(enabled = countersOpen && !countersOnly) { countersOpen = false }

    AnimatedContent(
        targetState = countersOpen,
        transitionSpec = { appSharedAxisX(forward = targetState) },
        label = "alert_detail_destination"
    ) { showCounters ->
    if (showCounters) {
        RaidCountersScreen(
            state = raidCountersState,
            actions = raidCountersActions,
            onBack = { if (countersOnly && onBack != null) onBack() else countersOpen = false }
        )
    } else {
        val panel: @Composable (Modifier) -> Unit = { panelModifier ->
            AlertDetailPanel(
                alert = alert,
                goDexStatus = goDexStatus,
                isGoing = isGoing,
                raidCountersState = raidCountersState,
                raidCountersActions = raidCountersActions,
                onOpenCounters = openCounters,
                modifier = panelModifier
            )
        }
        val actionBar: @Composable () -> Unit = {
            AlertDetailActionBar(
                isGoing = isGoing,
                goingEnabled = alert.isEligibleArrivalDestination(),
                navigateEnabled = alert.googleMapsUri != null,
                onGoingClick = { arrivalTracking.onToggle(alert) },
                onNavigateClick = { openMapForAlert(context, alert) }
            )
        }
        val hero: @Composable (Modifier) -> Unit = { heroModifier ->
            AlertDetailHero(alert = alert, picture = picture, onExpand = { showExpandedImage = true }, modifier = heroModifier)
        }
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(Modifier.fillMaxSize()) {
                AlertDetailTopBar(
                    alert = alert,
                    onBack = onBack,
                    onEnterPictureInPicture = onEnterPictureInPicture,
                    onSnooze = { showSnoozeDialog = true },
                    onShare = { scope.launch { AlertShareCard.share(context, alert) } }
                )
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                    // On a wide screen the map takes the left and the panel stands on the right.
                    val splitPane = detailSplitPaneWidth(maxWidth)
                    // The panel is as tall as its content, but always leaves the map a third.
                    val panelMaxHeight = maxHeight * 0.66f
                    // A raid started by hand has no place, so its picture stays small.
                    val hasPlace = validAlertCoordinates(alert) != null
                    if (splitPane != null) {
                        Row(Modifier.fillMaxSize()) {
                            hero(Modifier.weight(1f).fillMaxHeight())
                            Column(Modifier.width(splitPane).fillMaxHeight()) {
                                panel(Modifier.weight(1f))
                                actionBar()
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            hero((if (hasPlace) Modifier.weight(1f) else Modifier.height(200.dp)).fillMaxWidth())
                            // Drawn over the map's lower edge, so the rounded corners sit on the map.
                            Surface(
                                shape = RoundedCornerShape(topStart = PANEL_CORNER, topEnd = PANEL_CORNER),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.overlapAbove(PANEL_CORNER)
                                    .then(if (hasPlace) Modifier.heightIn(max = panelMaxHeight) else Modifier.weight(1f))
                            ) {
                                panel(Modifier)
                            }
                            actionBar()
                        }
                    }
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(if (splitPane != null) Alignment.BottomEnd else Alignment.BottomCenter)
                            .then(if (splitPane != null) Modifier.width(splitPane) else Modifier)
                            .padding(start = 16.dp, end = 16.dp, bottom = actionBarClearance)
                    )
                }
            }
            TravellingSprite(picture)
        }

        if (showSnoozeDialog) {
            SnoozeDurationDialog(
                defaultMinutes = defaultSnoozeMinutes,
                onDismiss = { showSnoozeDialog = false },
                onConfirm = { minutes ->
                    showSnoozeDialog = false
                    scope.launch {
                        val scheduled = snoozeAlertFromUi(context, alert, minutes)
                        snackbarHostState.showSnackbar(
                            if (scheduled) {
                                "Snoozed for ${formatSnoozeDurationLabel(minutes)}"
                            } else {
                                "Alert ends before that snooze time"
                            }
                        )
                    }
                }
            )
        }

        if (showExpandedImage) {
            ExpandedAlertImageViewer(
                alert = alert,
                onDismiss = { showExpandedImage = false }
            )
        }
    }
    }
}

@Composable
internal fun InvalidationBanner(alert: PokemonAlert) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Warning, contentDescription = null)
                Text(
                    text = stringResource(R.string.alerts_invalidated_by_weather),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            alert.invalidatedAt?.takeIf { it.isNotBlank() }?.let { raw ->
                DetailValueRow(
                    label = stringResource(R.string.alerts_removed),
                    value = TimeUtils.formatTimestamp(raw) ?: raw
                )
            }
            alert.invalidationReason?.takeIf { it.isNotBlank() }?.let { reason ->
                DetailValueRow(label = stringResource(R.string.alerts_reason), value = reason)
            }
            alert.invalidatedByAlertId?.let { alertId ->
                DetailValueRow(label = stringResource(R.string.alerts_weather_alert), value = "#$alertId")
            }
        }
    }
}

@Composable
internal fun WeatherTransitionCard(alert: PokemonAlert) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.alerts_weather_change),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            weatherTransitionLabel(alert)?.let { transition ->
                Text(
                    text = transition,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (alert.affectedAlerts.isNotEmpty()) {
                val suffix = if (alert.affectedAlerts.size == 1) {
                    "active Pokémon alert was replaced"
                } else {
                    "active Pokémon alerts were replaced"
                }
                Text(
                    text = "${alert.affectedAlerts.size} $suffix",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun AffectedAlertDetailCard(alert: AffectedAlert) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = alert.name?.takeIf { it.isNotBlank() } ?: affectedAlertSummary(alert),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            alert.id?.let { DetailValueRow(stringResource(R.string.alerts_alert_id), "#$it") }
            alert.pokemon?.takeIf { it.isNotBlank() }?.let {
                DetailValueRow(stringResource(R.string.alerts_pok_mon), it)
            }
            alert.pokemonForm?.takeIf { it.isNotBlank() }?.let {
                DetailValueRow(stringResource(R.string.alerts_form), it)
            }
            alert.cp?.let { DetailValueRow(stringResource(R.string.alerts_cp), it.toString()) }
            alert.type
                .orEmpty()
                .mapNotNull { it.takeIf(String::isNotBlank) }
                .takeIf { it.isNotEmpty() }
                ?.let { DetailValueRow(stringResource(R.string.alerts_types), it.joinToString(", ")) }
            alert.area?.takeIf { it.isNotBlank() }?.let {
                DetailValueRow(stringResource(R.string.hunt_area), it)
            }
            alert.endTime?.takeIf { it.isNotBlank() }?.let { raw ->
                DetailValueRow(stringResource(R.string.alerts_original_end_time), TimeUtils.formatTimestamp(raw) ?: raw)
            }
        }
    }
}

@Composable
internal fun DetailValueRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            modifier = Modifier.width(116.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun ExpandedAlertImageViewer(
    alert: PokemonAlert,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                ContainedAlertImage(
                    alert = alert,
                    modifier = Modifier.fillMaxSize()
                )

                FilledIconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.62f),
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(id = R.string.close)
                    )
                }
            }
        }
    }
}

/** The details pane's width beside the hero, or null when the screen is too narrow to split. */
internal fun detailSplitPaneWidth(availableWidth: Dp): Dp? =
    if (availableWidth >= Dimens.TwoColumnBreakpoint) minOf(560.dp, availableWidth * 0.45f) else null

/** I'm going and Navigate, always in the same place and colour whatever the alert is. */
@Composable
internal fun AlertDetailActionBar(
    modifier: Modifier = Modifier,
    isGoing: Boolean,
    goingEnabled: Boolean,
    navigateEnabled: Boolean = true,
    onGoingClick: () -> Unit,
    onNavigateClick: () -> Unit
) {
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AlertPrimaryButtons(
                isGoing = isGoing,
                goingEnabled = goingEnabled,
                onGoing = onGoingClick,
                onNavigate = onNavigateClick,
                minHeight = 52.dp,
                shape = MaterialTheme.shapes.medium,
                navigateWeight = 1.35f,
                navigateEnabled = navigateEnabled,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
internal fun AlertPictureInPictureContent(alert: PokemonAlert) {
    val endMillis = remember(alert.endTime) { TimeUtils.parseEndTimeToMillis(alert.endTime) }
    // The shared clock, so PiP ticks on the same boundaries as every other countdown and
    // stops ticking while the window is not visible.
    val now by rememberCountdownClock()

    val remainingMs = endMillis?.minus(now)
    val isExpired = remainingMs != null && remainingMs <= 0
    val pipTimerText = when {
        endMillis == null -> null
        isExpired -> stringResource(id = R.string.alert_expired)
        else -> TimeUtils.formatDurationShort(remainingMs ?: 0L)
    }
    val pipCpText = remember(alert) { buildPipCpText(alert) }

    // Zoom & pan state
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val isZoomed = scale > 1.05f

    val transformableState = rememberTransformableState { zoomChange, panChange, _ ->
        val newScale = (scale * zoomChange).coerceIn(1f, 5f)
        // Clamp translation so the image can't be panned off-screen
        val maxX = (newScale - 1f) * 500f / 2f
        val maxY = (newScale - 1f) * 300f / 2f
        val newOffset = Offset(
            x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
            y = (offset.y + panChange.y).coerceIn(-maxY, maxY)
        )
        scale = newScale
        offset = newOffset
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.scrim
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .transformable(state = transformableState)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            ) {
                AlertImage(
                    alert = alert,
                    rounded = false,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // Gradient scrim (not affected by zoom)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                                MaterialTheme.colorScheme.scrim.copy(alpha = if (isZoomed) 0.3f else 0.7f)
                            )
                        )
                    )
            )
            // Info overlay (hidden when zoomed for cleaner view)
            AnimatedVisibility(
                visible = !isZoomed,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomStart)
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = formatAlertTitle(alert),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (pipCpText != null) {
                        Text(
                            text = pipCpText,
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (pipTimerText != null) {
                        Text(
                            text = pipTimerText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (isExpired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            // Zoom level indicator (shown only when zoomed)
            AnimatedVisibility(
                visible = isZoomed,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    Text(
                        text = "%.1f×".format(scale),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
