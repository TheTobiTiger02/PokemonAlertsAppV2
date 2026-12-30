@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.pokemonalertsv2.ui.alerts

import com.example.pokemonalertsv2.ui.theme.Dimens
import com.example.pokemonalertsv2.catchroutes.CatchPoint
import com.example.pokemonalertsv2.catchroutes.SpawnpointSelection
import com.example.pokemonalertsv2.catchroutes.SpawnpointDetailSheet
import com.example.pokemonalertsv2.catchroutes.SpawnAvailabilityRepository
import com.example.pokemonalertsv2.data.PokemonAlertsApi
import com.example.pokemonalertsv2.util.haversineMeters
import com.example.pokemonalertsv2.util.rememberOffMain
import com.example.pokemonalertsv2.util.PerfTrace
import android.os.Build
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.ui.alerts.mapchrome.MapChrome
import com.example.pokemonalertsv2.ui.alerts.mappanel.MapFiltersSheet
import com.example.pokemonalertsv2.ui.alerts.mappanel.MapLayersSheet
import com.example.pokemonalertsv2.ui.alerts.mappanel.MapPanelScope
import com.example.pokemonalertsv2.ui.alerts.mapchrome.MapChromeActions
import com.example.pokemonalertsv2.ui.alerts.mapchrome.MapChromeHunt
import com.example.pokemonalertsv2.ui.alerts.mapchrome.MapChromeState
import com.example.pokemonalertsv2.ui.alerts.mapchrome.MapLocateState
import com.example.pokemonalertsv2.ui.alerts.mapchrome.MapChromeBottomInset
import com.example.pokemonalertsv2.ui.alerts.mapchrome.MapChromeTopInset
import com.example.pokemonalertsv2.data.MapStylePreference
import com.example.pokemonalertsv2.data.PokemonAlert
import com.example.pokemonalertsv2.data.AlertPreferences
import com.example.pokemonalertsv2.data.alertPreferencesDataStore
import com.example.pokemonalertsv2.hunt.HuntMapFocus
import com.example.pokemonalertsv2.hunt.recordHuntCatch
import com.example.pokemonalertsv2.hunt.HuntTargetSheet
import com.example.pokemonalertsv2.hunt.startHunt
import com.example.pokemonalertsv2.hunt.updateHunt
import com.example.pokemonalertsv2.hunt.huntRouteFocusCoordinates
import com.example.pokemonalertsv2.hunt.HuntRepository
import com.example.pokemonalertsv2.hunt.HuntPlan
import com.example.pokemonalertsv2.hunt.HuntPath
import com.example.pokemonalertsv2.hunt.HuntPathCache
import com.example.pokemonalertsv2.hunt.HuntRoutePoint
import com.example.pokemonalertsv2.hunt.huntLegNode
import com.example.pokemonalertsv2.hunt.huntTargets
import com.example.pokemonalertsv2.hunt.huntTargetTitle
import com.example.pokemonalertsv2.tracking.ArrivalTrackingRepository
import com.example.pokemonalertsv2.tracking.JourneyOverlay
import com.example.pokemonalertsv2.tracking.resolveJourneyReadoutSurface
import com.example.pokemonalertsv2.tracking.shouldLabelJourneyOnMap
import com.example.pokemonalertsv2.tracking.journeyDetailText
import com.example.pokemonalertsv2.data.FilterCatalog
import com.example.pokemonalertsv2.data.FilterDefinition
import com.example.pokemonalertsv2.tracking.MapPipArrivalTracker
import com.example.pokemonalertsv2.tracking.rememberMapPipArrivalTracker
import com.example.pokemonalertsv2.tracking.rememberArrivalTrackingUiController
import com.example.pokemonalertsv2.util.CachedLocationProvider
import com.example.pokemonalertsv2.util.WalkingRouteInfo
import com.example.pokemonalertsv2.util.WalkingRouteRepository
import com.example.pokemonalertsv2.util.WalkingRouteUtils
import com.example.pokemonalertsv2.data.database.GoDexEntryEntity
import com.example.pokemonalertsv2.data.godex.GoDexConfig
import com.example.pokemonalertsv2.data.godex.GoDexRepository
import com.example.pokemonalertsv2.data.godex.GoDexMatchStatus
import com.example.pokemonalertsv2.data.godex.GoDexMatchResult
import androidx.compose.foundation.border
import com.example.pokemonalertsv2.ui.components.AnimatedEmptyState
import com.example.pokemonalertsv2.ui.theme.LocalAppDarkTheme
import com.example.pokemonalertsv2.ui.theme.Spacing
import com.example.pokemonalertsv2.ui.motion.appCollapseOut
import com.example.pokemonalertsv2.ui.motion.appExpandIn
import com.example.pokemonalertsv2.ui.motion.appFadeIn
import com.example.pokemonalertsv2.ui.motion.appFadeOut
import com.example.pokemonalertsv2.ui.motion.appFadeThrough
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Polygon
import com.google.maps.android.compose.Polyline
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.RoundCap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

// The pose tracker fires up to 2 Hz; the route repository would answer unchanged for
// movement under 75 m anyway, so re-ranking every alert per fix is pure waste.
private const val MAP_ROUTE_REFRESH_METERS = 50f

/** How long a mirrored hunt's first framing waits for the map's own camera restore. */
private const val MIRROR_FRAME_DELAY_MILLIS = 1_500L

@Composable
fun AlertsMapRoute(
    viewModel: PokemonAlertsViewModel,
    openMapToolsRequested: Boolean = false,
    onMapToolsRequestConsumed: () -> Unit = {},
    openHuntSetupRequested: Boolean = false,
    onHuntSetupRequestConsumed: () -> Unit = {},
    onHuntSetupClosed: (started: Boolean) -> Unit = {},
    onOpenSettings: (() -> Unit)? = null,
    onBack: () -> Unit,
    showBackButton: Boolean = true,
    onOpenFilterStudio: () -> Unit = {},
    presentationMode: MapPresentationMode = MapPresentationMode.FULL,
    initialZoom: Double? = null,
    onEnterPictureInPicture: (() -> Unit)? = null,
    pipCommands: Flow<MapPipCommand>? = null,
    onPipStateChanged: ((MapPipUiState) -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedMapCategories by viewModel.selectedMapCategories.collectAsStateWithLifecycle()
    val mapFilterDefinition by viewModel.mapFilterDefinition.collectAsStateWithLifecycle()
    val mapShowDismissed by viewModel.mapShowDismissed.collectAsStateWithLifecycle()
    val categoryCounts by viewModel.categoryCounts.collectAsStateWithLifecycle()
    val filterCatalog by viewModel.filterCatalog.collectAsStateWithLifecycle()
    val filterArtwork by viewModel.filterArtwork.collectAsStateWithLifecycle()
    val questRewardThumbnails by viewModel.questRewardThumbnails.collectAsStateWithLifecycle()
    val savedMapStyle by viewModel.mapStylePreference.collectAsStateWithLifecycle()
    val showMapCountdowns by viewModel.showMapCountdowns.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Refresh while the map is visible without duplicating the main feed cadence.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.refreshAlertsInBackground()
                kotlinx.coroutines.delay(30_000)
            }
        }
    }

    val context = LocalContext.current
    val goDexRepository = remember(context) { GoDexRepository.getInstance(context) }
    val goDexEntries by goDexRepository.entries.collectAsStateWithLifecycle()
    val goDexConfig by goDexRepository.config.collectAsStateWithLifecycle()

    val autoEnterMapPip by viewModel.autoEnterMapPip.collectAsStateWithLifecycle()
    val showSpawnRadius by viewModel.showSpawnRadius.collectAsStateWithLifecycle()
    val showSpawnpoints by viewModel.showSpawnpoints.collectAsStateWithLifecycle()
    val spacialRendEnabled by viewModel.spacialRendEnabled.collectAsStateWithLifecycle()
    val showWeatherCells by viewModel.showWeatherCells.collectAsStateWithLifecycle()
    val showHuntPath by viewModel.showHuntPath.collectAsStateWithLifecycle()
    val dismissedAlertIds by viewModel.dismissedAlertIds.collectAsStateWithLifecycle()

    AlertsMapScreen(
        openMapToolsRequested = openMapToolsRequested,
        onMapToolsRequestConsumed = onMapToolsRequestConsumed,
        openHuntSetupRequested = openHuntSetupRequested,
        onHuntSetupRequestConsumed = onHuntSetupRequestConsumed,
        onHuntSetupClosed = onHuntSetupClosed,
        onOpenSettings = onOpenSettings,
        alerts = uiState.alerts,
        onBack = onBack,
        onRefresh = viewModel::refreshAlerts,
        syncStatus = uiState.toSyncStatus(),
        // The floating map honours the same category mutes and filter rules as the full map;
        // mapAlertsForPresentation puts the tracked alert back if a filter would have hidden it.
        selectedCategories = selectedMapCategories,
        filterDefinition = mapFilterDefinition,
        filterCatalog = filterCatalog,
        filterArtwork = filterArtwork,
        questRewardThumbnails = questRewardThumbnails,
        onFilterDefinitionChange = if (presentationMode == MapPresentationMode.FULL) {
            viewModel::updateMapFilterDefinition
        } else {
            {}
        },
        onOpenFilterStudio = onOpenFilterStudio,
        onSelectedCategoriesChange = if (presentationMode == MapPresentationMode.FULL) {
            viewModel::updateSelectedMapCategories
        } else {
            {}
        },
        mapShowDismissed = mapShowDismissed,
        onMapShowDismissedChange = if (presentationMode == MapPresentationMode.FULL) {
            viewModel::updateMapShowDismissed
        } else {
            {}
        },
        categoryCounts = categoryCounts,
        initialMapStyle = savedMapStyle,
        onMapStyleChanged = viewModel::updateMapStylePreference,
        showTimeLabels = showMapCountdowns,
        onShowTimeLabelsChanged = viewModel::updateShowMapCountdowns,
        showBackButton = showBackButton,
        goDexEntries = goDexEntries,
        goDexConfig = goDexConfig,
        showSpawnRadius = showSpawnRadius,
        spacialRendEnabled = spacialRendEnabled,
        onToggleSpawnRadius = { viewModel.updateShowSpawnRadius(!showSpawnRadius) },
        onToggleSpacialRend = { viewModel.updateSpacialRendEnabled(!spacialRendEnabled) },
        showSpawnpoints = showSpawnpoints,
        onToggleSpawnpoints = { viewModel.updateShowSpawnpoints(!showSpawnpoints) },
        showWeatherCells = showWeatherCells,
        onToggleWeatherCells = { viewModel.updateShowWeatherCells(!showWeatherCells) },
        showHuntPath = showHuntPath,
        onToggleHuntPath = { viewModel.updateShowHuntPath(!showHuntPath) },
        dismissedAlertIds = dismissedAlertIds,
        onDismissAlert = viewModel::dismissAlert,
        onRestoreAlert = viewModel::undoDismissAlert,
        presentationMode = presentationMode,
        initialZoom = initialZoom,
        onEnterPictureInPicture = onEnterPictureInPicture,
        autoEnterPictureInPicture = autoEnterMapPip,
        onToggleAutoEnterPictureInPicture = {
            viewModel.updateAutoEnterMapPip(!autoEnterMapPip)
        },
        pipCommands = pipCommands,
        onPipStateChanged = onPipStateChanged
    )
}

@Composable
fun AlertsMapScreen(
    alerts: List<PokemonAlert>,
    openMapToolsRequested: Boolean = false,
    onMapToolsRequestConsumed: () -> Unit = {},
    openHuntSetupRequested: Boolean = false,
    onHuntSetupRequestConsumed: () -> Unit = {},
    onHuntSetupClosed: (started: Boolean) -> Unit = {},
    onOpenSettings: (() -> Unit)? = null,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    syncStatus: SyncStatus = SyncStatus.Live(null),
    selectedCategories: Set<AlertCategory> = emptySet(),
    filterDefinition: FilterDefinition = FilterDefinition(),
    filterCatalog: FilterCatalog = FilterCatalog(),
    filterArtwork: Map<String, String> = emptyMap(),
    questRewardThumbnails: Map<String, String> = emptyMap(),
    onFilterDefinitionChange: (FilterDefinition) -> Unit = {},
    onOpenFilterStudio: () -> Unit = {},
    onSelectedCategoriesChange: (Set<AlertCategory>) -> Unit = {},
    mapShowDismissed: Boolean = false,
    onMapShowDismissedChange: (Boolean) -> Unit = {},
    categoryCounts: Map<AlertCategory, Int> = emptyMap(),
    initialMapStyle: MapStylePreference = MapStylePreference.GOOGLE_STANDARD,
    onMapStyleChanged: (MapStylePreference) -> Unit = {},
    showTimeLabels: Boolean = false,
    onShowTimeLabelsChanged: (Boolean) -> Unit = {},
    showBackButton: Boolean = true,
    goDexEntries: List<GoDexEntryEntity> = emptyList(),
    goDexConfig: GoDexConfig = GoDexConfig(),
    showSpawnRadius: Boolean = false,
    spacialRendEnabled: Boolean = false,
    onToggleSpawnRadius: () -> Unit = {},
    onToggleSpacialRend: () -> Unit = {},
    showSpawnpoints: Boolean = false,
    onToggleSpawnpoints: () -> Unit = {},
    showWeatherCells: Boolean = true,
    onToggleWeatherCells: () -> Unit = {},
    showHuntPath: Boolean = true,
    onToggleHuntPath: () -> Unit = {},
    dismissedAlertIds: Set<String> = emptySet(),
    onDismissAlert: (String) -> Unit = {},
    onRestoreAlert: (String) -> Unit = {},
    presentationMode: MapPresentationMode = MapPresentationMode.FULL,
    initialZoom: Double? = null,
    onEnterPictureInPicture: (() -> Unit)? = null,
    autoEnterPictureInPicture: Boolean = false,
    onToggleAutoEnterPictureInPicture: () -> Unit = {},
    pipCommands: Flow<MapPipCommand>? = null,
    onPipStateChanged: ((MapPipUiState) -> Unit)? = null
) {
    AlertsMapScreenContent(
        openMapToolsRequested = openMapToolsRequested,
        onMapToolsRequestConsumed = onMapToolsRequestConsumed,
        openHuntSetupRequested = openHuntSetupRequested,
        onHuntSetupRequestConsumed = onHuntSetupRequestConsumed,
        onHuntSetupClosed = onHuntSetupClosed,
        onOpenSettings = onOpenSettings,
        alerts = alerts,
        onBack = onBack,
        onRefresh = onRefresh,
        syncStatus = syncStatus,
        selectedCategories = selectedCategories,
        filterDefinition = filterDefinition,
        filterCatalog = filterCatalog,
        filterArtwork = filterArtwork,
        questRewardThumbnails = questRewardThumbnails,
        onFilterDefinitionChange = onFilterDefinitionChange,
        onOpenFilterStudio = onOpenFilterStudio,
        onSelectedCategoriesChange = onSelectedCategoriesChange,
        mapShowDismissed = mapShowDismissed,
        onMapShowDismissedChange = onMapShowDismissedChange,
        categoryCounts = categoryCounts,
        initialMapStyle = initialMapStyle,
        onMapStyleChanged = onMapStyleChanged,
        showTimeLabels = showTimeLabels,
        onShowTimeLabelsChanged = onShowTimeLabelsChanged,
        showBackButton = showBackButton,
        goDexEntries = goDexEntries,
        goDexConfig = goDexConfig,
        showSpawnRadius = showSpawnRadius,
        spacialRendEnabled = spacialRendEnabled,
        onToggleSpawnRadius = onToggleSpawnRadius,
        onToggleSpacialRend = onToggleSpacialRend,
        showSpawnpoints = showSpawnpoints,
        onToggleSpawnpoints = onToggleSpawnpoints,
        showWeatherCells = showWeatherCells,
        onToggleWeatherCells = onToggleWeatherCells,
        showHuntPath = showHuntPath,
        onToggleHuntPath = onToggleHuntPath,
        dismissedAlertIds = dismissedAlertIds,
        onDismissAlert = onDismissAlert,
        onRestoreAlert = onRestoreAlert,
        presentationMode = presentationMode,
        initialZoom = initialZoom,
        onEnterPictureInPicture = onEnterPictureInPicture,
        autoEnterPictureInPicture = autoEnterPictureInPicture,
        onToggleAutoEnterPictureInPicture = onToggleAutoEnterPictureInPicture,
        pipCommands = pipCommands,
        onPipStateChanged = onPipStateChanged,
        locationTrackerFactory = DefaultMapPoseTrackerFactory
    )
}

@Composable
internal fun AlertsMapScreenContent(
    alerts: List<PokemonAlert>,
    openMapToolsRequested: Boolean = false,
    onMapToolsRequestConsumed: () -> Unit = {},
    openHuntSetupRequested: Boolean = false,
    onHuntSetupRequestConsumed: () -> Unit = {},
    onHuntSetupClosed: (started: Boolean) -> Unit = {},
    onOpenSettings: (() -> Unit)? = null,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    syncStatus: SyncStatus = SyncStatus.Live(null),
    selectedCategories: Set<AlertCategory> = emptySet(),
    filterDefinition: FilterDefinition = FilterDefinition(),
    filterCatalog: FilterCatalog = FilterCatalog(),
    filterArtwork: Map<String, String> = emptyMap(),
    questRewardThumbnails: Map<String, String> = emptyMap(),
    onFilterDefinitionChange: (FilterDefinition) -> Unit = {},
    onOpenFilterStudio: () -> Unit = {},
    onSelectedCategoriesChange: (Set<AlertCategory>) -> Unit = {},
    mapShowDismissed: Boolean = false,
    onMapShowDismissedChange: (Boolean) -> Unit = {},
    categoryCounts: Map<AlertCategory, Int> = emptyMap(),
    initialMapStyle: MapStylePreference = MapStylePreference.GOOGLE_STANDARD,
    onMapStyleChanged: (MapStylePreference) -> Unit = {},
    showTimeLabels: Boolean = false,
    onShowTimeLabelsChanged: (Boolean) -> Unit = {},
    showBackButton: Boolean = true,
    goDexEntries: List<GoDexEntryEntity> = emptyList(),
    goDexConfig: GoDexConfig = GoDexConfig(),
    showSpawnRadius: Boolean = false,
    spacialRendEnabled: Boolean = false,
    onToggleSpawnRadius: () -> Unit = {},
    onToggleSpacialRend: () -> Unit = {},
    showSpawnpoints: Boolean = false,
    onToggleSpawnpoints: () -> Unit = {},
    showWeatherCells: Boolean = true,
    onToggleWeatherCells: () -> Unit = {},
    showHuntPath: Boolean = true,
    onToggleHuntPath: () -> Unit = {},
    dismissedAlertIds: Set<String> = emptySet(),
    onDismissAlert: (String) -> Unit = {},
    onRestoreAlert: (String) -> Unit = {},
    presentationMode: MapPresentationMode = MapPresentationMode.FULL,
    initialZoom: Double? = null,
    onEnterPictureInPicture: (() -> Unit)? = null,
    autoEnterPictureInPicture: Boolean = false,
    onToggleAutoEnterPictureInPicture: () -> Unit = {},
    pipCommands: Flow<MapPipCommand>? = null,
    onPipStateChanged: ((MapPipUiState) -> Unit)? = null,
    locationTrackerFactory: MapPoseTrackerFactory = DefaultMapPoseTrackerFactory,
    clusteringConfigOverride: com.example.pokemonalertsv2.data.MapClusteringConfig? = null,
    pipArrivalTracker: MapPipArrivalTracker? = null
) {
    val context = LocalContext.current
    val arrivalTracking = rememberArrivalTrackingUiController()
    val huntRepository = remember(context) { HuntRepository.getInstance(context) }
    val arrivalTrackingRepository = remember(context) {
        ArrivalTrackingRepository.getInstance(context)
    }
    val alertPreferences = remember(context) {
        AlertPreferences(context.alertPreferencesDataStore)
    }
    val defaultPipArrivalTracker = rememberMapPipArrivalTracker()
    val browseArrivalTracker = pipArrivalTracker ?: defaultPipArrivalTracker
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val darkTheme = LocalAppDarkTheme.current

    val compactPictureInPicture = presentationMode != MapPresentationMode.FULL
    val huntPictureInPicture =
        presentationMode == MapPresentationMode.COMPACT_HUNT_PICTURE_IN_PICTURE
    val startingZoom = remember(initialZoom) { normalizeMapPictureInPictureZoom(initialZoom) }
    val defaultLatLng = remember { LatLng(ALSBACH_LATITUDE, ALSBACH_LONGITUDE) }
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(defaultLatLng, startingZoom.toFloat())
    }
    var googleMapLoaded by remember { mutableStateOf(false) }
    var openStreetMapLoaded by remember { mutableStateOf(false) }
    var mapLoadFailed by remember { mutableStateOf(false) }
    var mapLoadAttempt by rememberSaveable { mutableIntStateOf(0) }
    var selectedAlertId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedClusterAlerts by remember { mutableStateOf<List<PokemonAlert>>(emptyList()) }
    val selectedAlert = remember(alerts, selectedAlertId, arrivalTracking.activeDestination) {
        alerts.firstOrNull { it.uniqueId == selectedAlertId }
            ?: arrivalTracking.activeDestination?.alert
                ?.takeIf { it.uniqueId == selectedAlertId }
    }
    var mapStyle by rememberSaveable(initialMapStyle) { mutableStateOf(initialMapStyle) }
    val mapSource = if (mapStyle == MapStylePreference.OPENSTREETMAP) {
        MapDisplaySource.OPENSTREETMAP
    } else {
        MapDisplaySource.GOOGLE
    }
    val mapType = if (mapStyle == MapStylePreference.GOOGLE_SATELLITE) {
        MapType.HYBRID
    } else {
        MapType.NORMAL
    }
    // Which panel is up, if any: Classic opens the combined one, the other layouts open
    // filters and layers separately.
    var openPanel by rememberSaveable { mutableStateOf<MapPanelScope?>(null) }
    var showMegaBoost by rememberSaveable { mutableStateOf(false) }
    var showMapTools by rememberSaveable { mutableStateOf(false) }
    // The Tools tab opens the map straight onto its tools sheet (hunt, routes, Mega boost...).
    LaunchedEffect(openMapToolsRequested) {
        if (openMapToolsRequested) {
            showMapTools = true
            onMapToolsRequestConsumed()
        }
    }
    // The hunt's target picker, to start a hunt or change the running one. Hosted here so
    // the tools sheet, the Tools tab and the floating map's "Edit targets" share one sheet.
    var showHuntSetup by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openHuntSetupRequested) {
        if (openHuntSetupRequested) {
            showMapTools = false
            showHuntSetup = true
            onHuntSetupRequestConsumed()
        }
    }
    var selectedWeatherArea by rememberSaveable { mutableStateOf<String?>(null) }

    // Spawnpoint layer (OpenStreetMap only): the catalogue for what is on screen, loaded when
    // the camera settles at street zoom.
    var selectedSpawnpointId by rememberSaveable { mutableStateOf<String?>(null) }
    var spawnpointViewport by remember { mutableStateOf<Pair<SpawnpointViewport, Double>?>(null) }
    var mapSpawnpoints by remember { mutableStateOf<List<MapSpawnpoint>>(emptyList()) }
    val spawnpointSource = remember { MapSpawnpointSource(PokemonAlertsApi.catchRoutesService) }
    val spawnpointDetails = remember { SpawnAvailabilityRepository(PokemonAlertsApi.catchRoutesService) }
    val spawnpointsWanted = showSpawnpoints && mapSource == MapDisplaySource.OPENSTREETMAP && !compactPictureInPicture
    LaunchedEffect(spawnpointsWanted, spawnpointViewport) {
        val (viewport, zoom) = spawnpointViewport ?: (null to 0.0)
        if (!spawnpointsWanted || viewport == null || zoom < SPAWNPOINT_MIN_ZOOM) {
            mapSpawnpoints = emptyList()
            return@LaunchedEffect
        }
        // A fling settles several times; only the last position is worth a request.
        delay(SPAWNPOINT_LOAD_DEBOUNCE_MILLIS)
        runCatching { withContext(Dispatchers.IO) { spawnpointSource.load(viewport) } }
            .onSuccess { mapSpawnpoints = it }
            .onFailure { if (it is CancellationException) throw it }
    }
    var initialCameraPositioned by rememberSaveable { mutableStateOf(false) }
    var retainedLatitude by rememberSaveable { mutableStateOf(ALSBACH_LATITUDE) }
    var retainedLongitude by rememberSaveable { mutableStateOf(ALSBACH_LONGITUDE) }
    // Not keyed on the presentation mode: the camera has to survive the picture-in-picture
    // window being expanded back to full screen, which changes that mode.
    var retainedZoom by rememberSaveable { mutableStateOf(startingZoom) }
    var pipZoom by rememberSaveable { mutableStateOf(startingZoom) }
    var pipMode by rememberSaveable { mutableStateOf(MapPipMode.FOLLOW) }
    val openStreetMapController = remember { OpenStreetMapController() }

    /**
     * The Google camera as of the last time it stopped moving. Clustering, culling and the
     * adaptive countdown all key off this instead of the live camera position: the live value
     * changes on every gesture frame, which used to rerun the cluster merge thousands of
     * times during a single pinch. The OpenStreetMap layer only reports camera idle anyway.
     */
    val googleCameraAnchor by produceState(
        initialValue = MapCameraSnapshot(defaultLatLng.latitude, defaultLatLng.longitude, startingZoom),
        cameraPositionState
    ) {
        snapshotFlow { cameraPositionState.isMoving }
            .collectLatest { moving ->
                if (!moving) {
                    val position = cameraPositionState.position
                    position.target?.let { target ->
                        value = MapCameraSnapshot(
                            latitude = target.latitude,
                            longitude = target.longitude,
                            zoom = position.zoom.toDouble()
                        )
                    }
                }
            }
    }

    fun retainedCamera() = MapCameraSnapshot(retainedLatitude, retainedLongitude, retainedZoom)

    fun updateRetainedCamera(snapshot: MapCameraSnapshot) {
        retainedLatitude = snapshot.latitude
        retainedLongitude = snapshot.longitude
        retainedZoom = snapshot.zoom
    }

    fun hasLocationPermissionNow(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    var hasLocationPermission by remember { mutableStateOf(hasLocationPermissionNow()) }
    var userLocation by remember { mutableStateOf<android.location.Location?>(null) }
    var userPose by remember { mutableStateOf<MapUserPose?>(null) }
    // Seeded from the presentation mode the screen first composed in, then left alone so
    // expanding out of the window keeps whatever the user had set up in it.
    var trackingRequested by rememberSaveable { mutableStateOf(compactPictureInPicture) }
    var cameraFollowEnabled by rememberSaveable { mutableStateOf(compactPictureInPicture) }
    var trackingStatus by remember { mutableStateOf(MapTrackingStatus.INACTIVE) }
    var locationLookupComplete by remember { mutableStateOf(!hasLocationPermission) }
    var lifecycleLocationRefreshJob by remember { mutableStateOf<Job?>(null) }
    val locationTracker = remember(context, locationTrackerFactory) {
        locationTrackerFactory(
            context,
            { pose ->
                userPose = pose
                // A heading-only pose carries a copy of the same fix. Keeping the old instance
                // stops every compass update from re-running the location-keyed work (filtering,
                // routing, camera follow) that reads userLocation.
                if (userLocation?.elapsedRealtimeNanos != pose.location.elapsedRealtimeNanos) {
                    userLocation = pose.location
                }
                locationLookupComplete = true
            },
            { trackingStatus = it }
        )
    }

    fun applyTrackingInteraction(state: MapTrackingInteractionState) {
        trackingRequested = state.trackingRequested
        cameraFollowEnabled = state.cameraFollowEnabled
    }

    fun trackingInteraction() = MapTrackingInteractionState(
        trackingRequested = trackingRequested,
        cameraFollowEnabled = cameraFollowEnabled
    )

    suspend fun loadUserLocation(): android.location.Location? = try {
        CachedLocationProvider.get(
            context = context,
            timeoutMs = 5_000,
            highAccuracy = true
        )?.takeIf { location ->
            validMapCoordinates(location.latitude, location.longitude) != null
        }
    } catch (exception: CancellationException) {
        throw exception
    } catch (_: Throwable) {
        null
    }

    suspend fun refreshLocationState(): android.location.Location? {
        val permissionGranted = hasLocationPermissionNow()
        hasLocationPermission = permissionGranted
        if (!permissionGranted) {
            userLocation = null
            locationLookupComplete = true
            return null
        }

        locationLookupComplete = false
        return loadUserLocation().also { location ->
            userLocation = location
            locationLookupComplete = true
        }
    }

    fun centerOnUserLocation() {
        applyTrackingInteraction(trackingInteraction().onGpsTapped())
        lifecycleLocationRefreshJob?.cancel()
        scope.launch {
            val location = userPose?.location ?: refreshLocationState()

            if (location == null) {
                Toast.makeText(
                    context,
                    context.getString(
                        if (hasLocationPermission) {
                            R.string.map_current_location_unavailable
                        } else {
                            R.string.map_location_permission_needed
                        }
                    ),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }

            val target = MapCameraSnapshot(location.latitude, location.longitude, 16.0)
            updateRetainedCamera(target)
            if (mapSource == MapDisplaySource.GOOGLE) {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngZoom(
                        LatLng(location.latitude, location.longitude),
                        16f
                    ),
                    1_000
                )
            } else {
                openStreetMapController.setCamera(target, animate = true)
            }
        }
    }

    fun showPreciseLocationGuidanceIfNeeded() {
        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted && hasLocationPermissionNow()) {
            Toast.makeText(context, R.string.map_precise_location_recommended, Toast.LENGTH_LONG).show()
        }
    }

    // The hunt's floating map steps aside while this tab is on screen: it would only cover
    // the same hunt, drawn full size underneath. RESUMED is "on screen" because a hidden tab
    // is held at CREATED; the compact picture-in-picture map is not the tab.
    DisposableEffect(lifecycleOwner, compactPictureInPicture) {
        fun publish() {
            com.example.pokemonalertsv2.tracking.InAppMapVisibility.set(
                !compactPictureInPicture &&
                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            )
        }
        val observer = LifecycleEventObserver { _, _ -> publish() }
        lifecycleOwner.lifecycle.addObserver(observer)
        publish()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            com.example.pokemonalertsv2.tracking.InAppMapVisibility.set(false)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                lifecycleLocationRefreshJob?.cancel()
                lifecycleLocationRefreshJob = scope.launch { refreshLocationState() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            lifecycleLocationRefreshJob?.cancel()
        }
    }

    DisposableEffect(lifecycleOwner, trackingRequested, hasLocationPermission, locationTracker) {
        fun updateTrackingForLifecycle() {
            if (
                trackingRequested &&
                hasLocationPermission &&
                lifecycleOwner.lifecycle.currentState.isAtLeast(
                    if (compactPictureInPicture) Lifecycle.State.STARTED else Lifecycle.State.RESUMED
                )
            ) {
                locationTracker.start()
            } else {
                locationTracker.stop()
            }
        }

        val observer = LifecycleEventObserver { _, _ -> updateTrackingForLifecycle() }
        lifecycleOwner.lifecycle.addObserver(observer)
        updateTrackingForLifecycle()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            locationTracker.stop()
        }
    }

    var pendingPictureInPictureLaunch by rememberSaveable { mutableStateOf(false) }

    fun launchPictureInPicture() {
        onEnterPictureInPicture?.invoke()
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        hasLocationPermission =
            permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                hasLocationPermissionNow()

        if (hasLocationPermission) {
            showPreciseLocationGuidanceIfNeeded()
            if (pendingPictureInPictureLaunch) {
                pendingPictureInPictureLaunch = false
                launchPictureInPicture()
            } else {
                centerOnUserLocation()
            }
        } else {
            pendingPictureInPictureLaunch = false
            Toast.makeText(
                context,
                context.getString(R.string.map_location_permission_needed),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // The floating window follows you, so it needs location first; the permission result
    // finishes the launch.
    fun requestFloatingMap() {
        if (hasLocationPermissionNow()) {
            hasLocationPermission = true
            showPreciseLocationGuidanceIfNeeded()
            launchPictureInPicture()
        } else {
            pendingPictureInPictureLaunch = true
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    fun locateUser() {
        if (hasLocationPermissionNow()) {
            hasLocationPermission = true
            showPreciseLocationGuidanceIfNeeded()
            centerOnUserLocation()
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    val expirationClock = rememberCountdownClock(30_000L)

    // Marker countdown refresh, decided below once the marker count is known — the clock
    // itself is created after the marker list so the interval can adapt to map density.
    // (The old declaration here re-created marker bitmaps every second at any density.)

    var selectedWalkingRoute by remember { mutableStateOf<WalkingRouteInfo?>(null) }
    LaunchedEffect(
        selectedAlert?.uniqueId,
        userLocation?.latitude,
        userLocation?.longitude,
        userLocation?.accuracy
    ) {
        val alert = selectedAlert
        val location = userLocation
        selectedWalkingRoute = if (alert == null || location == null) {
            null
        } else {
            WalkingRouteRepository.getInstance()
                .getWalkingRoutes(location, listOf(alert))[alert.uniqueId]
        }
    }

    // Routed whenever we know where the user is, not only when a filter needs it --
    // otherwise every marker sheet fell back to the tilde-prefixed straight-line estimate.
    var walkingRoutes by remember { mutableStateOf<Map<String, WalkingRouteInfo>>(emptyMap()) }
    var routedFromLocation by remember { mutableStateOf<Location?>(null) }
    LaunchedEffect(alerts, userLocation?.latitude, userLocation?.longitude) {
        val location = userLocation
        if (location == null) {
            routedFromLocation = null
            walkingRoutes = emptyMap()
            return@LaunchedEffect
        }
        // Re-route only on real movement; new alerts re-route via the `alerts` key.
        val anchor = routedFromLocation
        val movedMeters = anchor?.let {
            WalkingRouteUtils.straightLineDistanceMeters(
                it.latitude,
                it.longitude,
                location.latitude,
                location.longitude
            )
        }
        if (anchor != null && movedMeters != null && movedMeters < MAP_ROUTE_REFRESH_METERS) {
            return@LaunchedEffect
        }
        routedFromLocation = location
        // Off Main: this ranks every alert by straight-line distance before it can
        // tell whether the cache already covers them, and it now runs every refresh.
        walkingRoutes = withContext(Dispatchers.Default) {
            WalkingRouteRepository.getInstance().getWalkingRoutes(location, alerts)
        }
    }

    val expirationNow = expirationClock.value
    // The running hunt, here or on another device of the group (sync/live): the map draws and
    // drives both the same way.
    val huntView by com.example.pokemonalertsv2.sync.live.LiveSessions.hunt.collectAsStateWithLifecycle()
    val huntSession = huntView?.session
    val huntMirrored = huntView?.isMirror == true
    // A hunt mirrored from another device draws that device's position as the dot: it is the
    // trainer walking, and this phone usually lies beside the one in their hand.
    val displayPose = remember(userPose, huntMirrored, huntView?.ownerLatitude, huntView?.ownerLongitude, huntView?.ownerBearing) {
        val view = huntView
        val latitude = view?.ownerLatitude
        val longitude = view?.ownerLongitude
        if (view != null && view.isMirror && latitude != null && longitude != null) {
            MapUserPose(
                location = android.location.Location("sync").apply {
                    this.latitude = latitude
                    this.longitude = longitude
                    accuracy = 10f
                },
                headingDegrees = view.ownerBearing,
                headingFromSensor = false
            )
        } else {
            userPose
        }
    }
    /** Where the hunt is walked from: this device, or the device running a mirrored hunt. */
    val huntOriginLocation = if (huntMirrored) displayPose?.location else userLocation
    // A phone used as the hunt's second screen lies on the table showing the map: keep it on.
    val rootView = androidx.compose.ui.platform.LocalView.current
    // Tabs stay composed in the background: only while the map is the tab on screen.
    val mapOnScreen by com.example.pokemonalertsv2.tracking.InAppMapVisibility.visible.collectAsStateWithLifecycle()
    val hunting = huntView != null && !compactPictureInPicture && mapOnScreen
    androidx.compose.runtime.DisposableEffect(hunting) {
        rootView.keepScreenOn = hunting
        onDispose { rootView.keepScreenOn = false }
    }
    LaunchedEffect(Unit) {
        com.example.pokemonalertsv2.sync.live.LiveSessions.messages.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    /** A tap on a pin of the hunt's plan walks there at once (as on the floating window); other pins open their card. */
    fun onHuntPinTap(alert: PokemonAlert): Boolean {
        val view = huntView ?: return false
        if (alert.uniqueId == view.targetId) return false
        if ((view.route + view.others + view.outside).none { it.uniqueId == alert.uniqueId }) return false
        com.example.pokemonalertsv2.sync.live.LiveSessions.hunt(context, com.example.pokemonalertsv2.sync.live.LiveAction.RETARGET, alert.uniqueId)
        Toast.makeText(context, context.getString(R.string.hunt_retargeted, huntTargetTitle(alert)), Toast.LENGTH_SHORT).show()
        return true
    }
    val filteredAlerts = rememberOffMain(
        alerts,
        selectedCategories,
        filterDefinition,
        expirationNow,
        dismissedAlertIds,
        mapShowDismissed,
        walkingRoutes,
        userLocation?.latitude,
        userLocation?.longitude
    ) { PerfTrace.section("Map:visibleMapAlerts") {
        visibleMapAlerts(
            alerts = alerts,
            selectedCategories = selectedCategories,
            filterDefinition = filterDefinition,
            dismissedAlertIds = dismissedAlertIds,
            showDismissed = mapShowDismissed,
            nowMillis = expirationNow,
            userLatitude = userLocation?.latitude,
            userLongitude = userLocation?.longitude,
            walkingRoutes = walkingRoutes
        )
    } }

    // A hunt window answers to the hunt, not to whatever the map happens to be
    // filtered to: the whole point is that only the quarry is on screen.
    // The plan is the tracking service's -- here, or on the device running the hunt -- so the
    // map and the floating window always number the same route, and the map never plans a
    // second one of its own (that used to race the service's own target choice).
    val shownHuntPlan = huntView?.let { HuntPlan(it.route, it.others) } ?: HuntPlan.Empty
    // The device running the hunt fills the path cache while it plans; a mirror asks for the
    // line from where that device is.
    val servicePlanning = huntSession != null && !huntMirrored
    val huntRoute = remember(huntSession, shownHuntPlan, dismissedAlertIds) {
        if (huntSession?.definition == null) emptyList()
        else shownHuntPlan.route.filter { it.uniqueId !in dismissedAlertIds }
    }
    val huntTargetAlerts = remember(huntSession, shownHuntPlan, dismissedAlertIds) {
        if (huntSession?.definition == null) emptyList()
        else shownHuntPlan.ordered.filter { it.uniqueId !in dismissedAlertIds }
    }
    val huntOrdinals = remember(huntRoute) {
        huntRoute.take(HUNT_ORDINAL_MAX).mapIndexed { index, alert -> alert.uniqueId to index + 1 }.toMap()
    }
    // The street path is one cache for the app: the service fills it while it plans, the map while it does not.
    val huntPathCache = remember { HuntPathCache.getInstance() }
    val publishedHuntPath by huntPathCache.path.collectAsStateWithLifecycle()
    val huntPathStops = remember(huntRoute) {
        huntRoute.mapNotNull { alert ->
            alert.mapCoordinatesOrNull()?.let { HuntRoutePoint(alert.uniqueId, it.latitude, it.longitude) }
        }
    }
    val huntOwnerLatitude = huntView?.ownerLatitude
    val huntOwnerLongitude = huntView?.ownerLongitude
    val huntPathLocation = if (huntMirrored) {
        if (huntOwnerLatitude != null && huntOwnerLongitude != null) huntLegNode(huntOwnerLatitude, huntOwnerLongitude) else null
    } else {
        userLocation?.let { huntLegNode(it.latitude, it.longitude) }
    }
    LaunchedEffect(showHuntPath, servicePlanning, huntPathStops, huntPathLocation) {
        val latitude = if (huntMirrored) huntOwnerLatitude else userLocation?.latitude
        val longitude = if (huntMirrored) huntOwnerLongitude else userLocation?.longitude
        if (!showHuntPath || servicePlanning || latitude == null || longitude == null || huntPathStops.isEmpty()) return@LaunchedEffect
        runCatching { huntPathCache.request(latitude, longitude, huntPathStops) }
    }
    // Only a line through exactly these numbered stops; a path fetched for an older order is not drawn.
    val huntPath = remember(publishedHuntPath, huntPathStops, showHuntPath, huntSession?.definition) {
        if (showHuntPath && huntSession?.definition != null) huntPathCache.pathFor(huntPathStops) else HuntPath.None
    }
    val renderedAlerts = remember(
        filteredAlerts,
        huntTargetAlerts,
        huntView?.target,
        huntPictureInPicture,
        arrivalTracking.activeDestination,
        compactPictureInPicture,
        expirationNow
    ) {
        mapAlertsForPresentation(
            filteredAlerts = if (huntPictureInPicture) huntTargetAlerts else
                (filteredAlerts + huntRoute.take(HUNT_ORDINAL_MAX) + listOfNotNull(huntView?.target)).distinctBy { it.uniqueId },
            trackedAlert = arrivalTracking.activeDestination?.alert ?: huntView?.target,
            compactPictureInPicture = compactPictureInPicture,
            nowMillis = expirationNow
        )
    }
    val protectedAlertIds = remember(
        huntOrdinals,
        compactPictureInPicture,
        arrivalTracking.activeDestination?.uniqueId,
        selectedAlertId,
        renderedAlerts,
        huntSession
    ) {
        mapPipProtectedAlertIds(
            compactPictureInPicture = compactPictureInPicture,
            trackedAlertId = arrivalTracking.activeDestination?.uniqueId,
            browsedAlertId = selectedAlertId,
            renderedAlerts = renderedAlerts,
            huntActive = huntSession != null
        ) + huntOrdinals.keys
    }
    val emphasizedAlertIds = remember(
        compactPictureInPicture,
        arrivalTracking.activeDestination?.uniqueId,
        huntView?.targetId,
        selectedAlertId,
        huntSession
    ) {
        mapPipEmphasizedAlertIds(
            compactPictureInPicture = compactPictureInPicture,
            trackedAlertId = arrivalTracking.activeDestination?.uniqueId ?: huntView?.targetId,
            browsedAlertId = selectedAlertId,
            huntActive = huntSession != null
        )
    }
    val goDexMatches = rememberGoDexMatchResults(
        alerts = renderedAlerts,
        entries = goDexEntries,
        configured = goDexConfig.isConnected
    )

    // Keep an open stack list aligned with filters, updates, and expiration.
    LaunchedEffect(renderedAlerts) {
        if (selectedAlertId != null && renderedAlerts.none { it.uniqueId == selectedAlertId }) selectedAlertId = null
        if (selectedClusterAlerts.isNotEmpty()) {
            val memberIds = selectedClusterAlerts.mapTo(hashSetOf()) { it.uniqueId }
            selectedClusterAlerts = renderedAlerts.filter { it.uniqueId in memberIds }
        }
    }

    fun moveMapCamera(latitude: Double, longitude: Double, zoom: Double) {
        val target = MapCameraSnapshot(latitude, longitude, zoom)
        updateRetainedCamera(target)
        if (mapSource == MapDisplaySource.GOOGLE) {
            scope.launch {
                runCatching {
                    cameraPositionState.animate(
                        CameraUpdateFactory.newLatLngZoom(
                            LatLng(latitude, longitude),
                            zoom.toFloat()
                        ),
                        400
                    )
                }
            }
        } else {
            openStreetMapController.setCamera(target, animate = true)
        }
    }

    // The window is barely 400 px tall, so the fit padding the full map uses would leave
    // nothing to draw in - and newLatLngBounds rejects padding that large outright.
    // Generous enough that neither marker is drawn flush against an edge or under the chip
    // - the window is only about 145 dp tall, so there is no room for a subtler margin.
    val pipFitPaddingPx = with(density) { 40.dp.roundToPx() }
    var huntFocus by remember(huntSession?.startedAtMillis) { mutableStateOf(HuntMapFocus.READY) }
    var lastFitLatitude by remember { mutableStateOf<Double?>(null) }
    var lastFitLongitude by remember { mutableStateOf<Double?>(null) }

    /**
     * Frames the browsed alert together with the live location, so the window answers both
     * "where is it" and "where am I" at once. Without a fix yet, the alert is all we have.
     */
    fun focusBrowsedAlert(alert: PokemonAlert, from: android.location.Location?) {
        huntFocus = HuntMapFocus.READY
        val coordinates = alert.mapCoordinatesOrNull() ?: return
        if (from == null) {
            lastFitLatitude = null
            lastFitLongitude = null
            moveMapCamera(coordinates.latitude, coordinates.longitude, pipZoom)
            return
        }
        lastFitLatitude = from.latitude
        lastFitLongitude = from.longitude
        when (
            val focus = resolveMapPipFocus(
                userLatitude = from.latitude,
                userLongitude = from.longitude,
                alertLatitude = coordinates.latitude,
                alertLongitude = coordinates.longitude
            )
        ) {
            is MapPipFocus.Centre ->
                moveMapCamera(focus.latitude, focus.longitude, focus.zoom)
            is MapPipFocus.Fit -> {
                if (mapSource == MapDisplaySource.GOOGLE) {
                    scope.launch {
                        runCatching {
                            cameraPositionState.animate(
                                CameraUpdateFactory.newLatLngBounds(
                                    LatLngBounds(
                                        LatLng(focus.south, focus.west),
                                        LatLng(focus.north, focus.east)
                                    ),
                                    pipFitPaddingPx
                                ),
                                500
                            )
                        }
                        val position = cameraPositionState.position
                        updateRetainedCamera(
                            MapCameraSnapshot(
                                position.target.latitude,
                                position.target.longitude,
                                position.zoom.toDouble()
                            )
                        )
                    }
                } else {
                    openStreetMapController.fitAlerts(
                        listOf(
                            AlertMapCoordinates(from.latitude, from.longitude),
                            AlertMapCoordinates(coordinates.latitude, coordinates.longitude)
                        ),
                        pipFitPaddingPx
                    )
                }
            }
        }
    }

    fun fitHuntRoute() {
        val points = huntRouteFocusCoordinates(
            huntRoute, userLocation?.latitude, userLocation?.longitude
        )
        if (points.isEmpty()) return
        applyTrackingInteraction(trackingInteraction().onShowAllAlerts())
        if (points.size == 1) {
            moveMapCamera(points[0].latitude, points[0].longitude, 16.0)
        } else if (mapSource == MapDisplaySource.GOOGLE) {
            scope.launch {
                runCatching {
                    cameraPositionState.animate(CameraUpdateFactory.newLatLngBounds(
                        LatLngBounds.Builder().apply {
                            points.forEach { include(LatLng(it.latitude, it.longitude)) }
                        }.build(), pipFitPaddingPx
                    ), 500)
                    val position = cameraPositionState.position
                    updateRetainedCamera(MapCameraSnapshot(position.target.latitude, position.target.longitude, position.zoom.toDouble()))
                }
            }
        } else openStreetMapController.fitAlerts(points, pipFitPaddingPx)
    }

    fun pressHuntFocus() {
        val next = huntFocus.pressed()
        applyTrackingInteraction(trackingInteraction().onShowAllAlerts())
        if (next == HuntMapFocus.ROUTE) fitHuntRoute()
        else {
            val target = huntView?.target ?: arrivalTracking.activeDestination?.alert ?: huntTargetAlerts.firstOrNull()
            if (target != null) focusBrowsedAlert(target, huntOriginLocation) else fitHuntRoute()
        }
        huntFocus = next
    }

    // A mirrored hunt is somewhere else than this phone: frame it once the other device's
    // position is in, and again for each new target, as the floating window does.
    val mirrorMapLoaded = if (mapSource == MapDisplaySource.GOOGLE) googleMapLoaded else openStreetMapLoaded
    LaunchedEffect(huntMirrored, huntSession?.startedAtMillis, huntView?.ownerLatitude != null, huntView?.targetId, mirrorMapLoaded) {
        if (!huntMirrored || compactPictureInPicture || !mirrorMapLoaded) return@LaunchedEffect
        // After the map has put back its saved camera, which would otherwise win.
        delay(MIRROR_FRAME_DELAY_MILLIS)
        // Following this phone would pull the camera straight back to where it lies.
        cameraFollowEnabled = false
        val target = huntView?.target
        if (target != null) focusBrowsedAlert(target, huntOriginLocation) else fitHuntRoute()
    }

    fun stepBrowseSelection(forward: Boolean) {
        val origin = userLocation
        val ordered = mapPipBrowseOrder(
            alerts = renderedAlerts,
            originLatitude = origin?.latitude ?: retainedLatitude,
            originLongitude = origin?.longitude ?: retainedLongitude
        )
        val nextId = stepMapPipSelection(
            orderedIds = ordered.map(PokemonAlert::uniqueId),
            currentId = selectedAlertId,
            forward = forward
        ) ?: return
        val next = ordered.firstOrNull { it.uniqueId == nextId } ?: return
        selectedAlertId = next.uniqueId
        focusBrowsedAlert(next, userLocation)
    }

    fun handlePipCommand(command: MapPipCommand) {
        when (command) {
            MapPipCommand.TOGGLE_MODE -> {
                val nextMode = pipMode.toggled()
                pipMode = nextMode
                if (nextMode == MapPipMode.BROWSE) {
                    cameraFollowEnabled = false
                    // The camera stops following, but the fix stream has to keep running:
                    // the framing is only live if the location behind it is.
                    trackingRequested = true
                    val current = renderedAlerts.firstOrNull { it.uniqueId == selectedAlertId }
                    if (current != null) {
                        focusBrowsedAlert(current, userLocation)
                    } else {
                        stepBrowseSelection(forward = true)
                    }
                } else {
                    selectedAlertId = null
                    trackingRequested = true
                    cameraFollowEnabled = true
                    userLocation?.let { moveMapCamera(it.latitude, it.longitude, pipZoom) }
                }
            }
            MapPipCommand.PREVIOUS, MapPipCommand.NEXT -> {
                val forward = command == MapPipCommand.NEXT
                if (pipMode == MapPipMode.BROWSE) {
                    stepBrowseSelection(forward)
                } else {
                    pipZoom = normalizeMapPictureInPictureZoom(
                        pipZoom + if (forward) 1.0 else -1.0
                    )
                    val following = userLocation?.takeIf { cameraFollowEnabled }
                    moveMapCamera(
                        following?.latitude ?: retainedLatitude,
                        following?.longitude ?: retainedLongitude,
                        pipZoom
                    )
                }
            }
            MapPipCommand.GOT_IT -> {
                // Retire the target the same way the notification's Got it does, then
                // step to whatever is now nearest so the walk continues without
                // anyone having to unlock the phone.
                val caught = renderedAlerts.firstOrNull { it.uniqueId == selectedAlertId }
                if (caught != null) {
                    scope.launch {
                        recordHuntCatch(context, caught, huntTargetTitle(caught))
                        runCatching {
                            huntRepository.setTarget(null)
                            arrivalTrackingRepository.stopTracking()
                        }
                    }
                    // Stepped from the caught alert, not from nothing: from nothing the
                    // step lands on the nearest alert, which is the one just caught.
                    stepBrowseSelection(forward = true)
                }
            }
        }
    }

    val currentPipCommandHandler by rememberUpdatedState(
        newValue = { command: MapPipCommand -> handlePipCommand(command) }
    )
    LaunchedEffect(pipCommands) {
        pipCommands?.collect { command -> currentPipCommandHandler(command) }
    }

    // Entering the window inherits whatever the full map was showing: an alert that is still
    // live means the user was already looking at it, so open browsing rather than following.
    LaunchedEffect(
        compactPictureInPicture,
        arrivalTracking.activeDestination?.uniqueId
    ) {
        if (!compactPictureInPicture) return@LaunchedEffect
        pipZoom = mapPictureInPictureZoom(
            mapSource = mapSource,
            googleMapZoom = cameraPositionState.position.zoom.toDouble(),
            retainedZoom = retainedZoom
        )
        trackingRequested = true
        val browsedAlertId = initialMapPipBrowsedAlertId(
            selectedAlertId = selectedAlertId,
            trackedAlertId = arrivalTracking.activeDestination?.uniqueId,
            renderedAlerts = renderedAlerts
        )
        // A hunt window is always browsing its quarry — it offers no follow toggle,
        // so falling back to FOLLOW would strand it with no way out.
        val browsing = browsedAlertId != null || huntPictureInPicture
        pipMode = if (browsing) MapPipMode.BROWSE else MapPipMode.FOLLOW
        cameraFollowEnabled = !browsing
        selectedAlertId = browsedAlertId
            ?: renderedAlerts.firstOrNull().takeIf { huntPictureInPicture }?.uniqueId
        if (browsing) {
            lastFitLatitude = null
            lastFitLongitude = null
        }
    }

    // Browsing to an alert in the floating window is the same commitment as tapping "I'm going"
    // on it, so the alert the cursor settles on becomes the arrival destination. Its notification
    // then carries the name, CP, distance and walking time, which is what lets the window drop its
    // own label chip and give that space back to the map.
    var lastPipStartedId by remember { mutableStateOf<String?>(null) }
    var failedPipTargetId by remember { mutableStateOf<String?>(null) }
    val currentCompactPictureInPicture by rememberUpdatedState(compactPictureInPicture)
    val currentRenderedAlerts by rememberUpdatedState(renderedAlerts)
    val currentActiveDestinationId by rememberUpdatedState(
        arrivalTracking.activeDestination?.uniqueId
    )
    LaunchedEffect(Unit) {
        snapshotFlow {
            resolveMapPipTrackingIntent(
                compactPictureInPicture = currentCompactPictureInPicture,
                pipMode = pipMode,
                browsedAlert = currentRenderedAlerts.firstOrNull {
                    it.uniqueId == selectedAlertId
                },
                activeDestinationId = currentActiveDestinationId,
                lastPipStartedId = lastPipStartedId,
                nowMillis = System.currentTimeMillis()
            )
        }
            // By target, never by value: the feed hands back rebuilt alerts on every poll, and
            // structural equality would ask for the same journey again several times a minute.
            .distinctUntilChanged { previous, next -> previous.sameTargetAs(next) }
            .collectLatest { intent ->
                when (intent) {
                    MapPipTrackingIntent.None -> { failedPipTargetId = null }
                    MapPipTrackingIntent.Stop -> {
                        failedPipTargetId = null
                        withContext(NonCancellable) { browseArrivalTracker.stop() }
                        lastPipStartedId = null
                    }
                    is MapPipTrackingIntent.Start -> {
                        failedPipTargetId = null
                        // collectLatest cancels this block when the cursor moves on, so a run of
                        // steps writes the destination once, for the alert the user stops on.
                        delay(MAP_PIP_TRACKING_DEBOUNCE_MILLIS)
                        // NonCancellable so a cursor move mid-write cannot half-apply it;
                        // collectLatest joins the block before starting the next one.
                        withContext(NonCancellable) {
                            if (browseArrivalTracker.start(intent.alert)) {
                                failedPipTargetId = null
                                lastPipStartedId = intent.alert.uniqueId
                                // Record it on the hunt too, so "Got it" knows what it
                                // is retiring even if the window is gone by then.
                                huntRepository.setTarget(intent.alert.uniqueId)
                            } else {
                                failedPipTargetId = intent.alert.uniqueId
                            }
                        }
                    }
                }
            }
    }

    // Which of the three surfaces this device uses. Re-read per composition rather
    // than cached: the overlay grant is handed out in Settings, so the app comes
    // back with it already changed.
    val overlayAllowed by alertPreferences.journeyOverlayEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val journeyReadoutOnMap = shouldLabelJourneyOnMap(
        resolveJourneyReadoutSurface(
            sdkInt = Build.VERSION.SDK_INT,
            canDrawOverlays = JourneyOverlay.canDraw(context),
            overlayAllowed = overlayAllowed
        )
    )
    val journeyDistanceMeters = remember(
        arrivalTracking.activeDestination?.uniqueId,
        userLocation?.latitude,
        userLocation?.longitude
    ) {
        val destination = arrivalTracking.activeDestination ?: return@remember null
        val location = userLocation ?: return@remember null
        haversineMeters(
            location.latitude,
            location.longitude,
            destination.latitude,
            destination.longitude
        ).toFloat()
    }

    // Target choice is the tracking service's alone (maybeAcquireHuntTarget), with or without
    // the floating window: the map used to pick one too, and the two raced.

    val pipCanStep = renderedAlerts.isNotEmpty()
    val pipHasTarget = selectedAlertId != null
    val currentPipStateReporter by rememberUpdatedState(onPipStateChanged)
    LaunchedEffect(pipMode, pipCanStep, huntPictureInPicture, pipHasTarget) {
        currentPipStateReporter?.invoke(
            MapPipUiState(
                mode = pipMode,
                canStep = pipCanStep,
                hunting = huntPictureInPicture,
                hasTarget = pipHasTarget
            )
        )
    }

    val mapUiSettings = remember(hasLocationPermission, compactPictureInPicture) {
        MapUiSettings(
            zoomControlsEnabled = false,
            myLocationButtonEnabled = false,
            compassEnabled = !compactPictureInPicture,
            mapToolbarEnabled = false,
            rotationGesturesEnabled = false,
            tiltGesturesEnabled = !compactPictureInPicture,
            scrollGesturesEnabled = !compactPictureInPicture,
            zoomGesturesEnabled = !compactPictureInPicture
        )
    }

    val mapProperties = remember(hasLocationPermission, mapType, darkTheme) {
        MapProperties(
            isMyLocationEnabled = false,
            mapType = mapType,
            minZoomPreference = 3f,
            maxZoomPreference = 20f,
            mapStyleOptions = if (mapType == MapType.NORMAL) {
                MapStyleOptions(if (darkTheme) DarkMapStyle else LightMapStyle)
            } else {
                null
            }
        )
    }

    val currentMapLoaded = if (mapSource == MapDisplaySource.GOOGLE) {
        googleMapLoaded
    } else {
        openStreetMapLoaded
    }
    LaunchedEffect(huntFocus, huntRoute.take(HUNT_ORDINAL_MAX).map { it.mapCoordinatesOrNull() }, currentMapLoaded, mapSource) {
        if (currentMapLoaded && huntFocus == HuntMapFocus.ROUTE) fitHuntRoute()
    }

    val mapLoadState = resolveMapLoadState(currentMapLoaded, mapLoadFailed)

    LaunchedEffect(mapSource, mapLoadAttempt, currentMapLoaded) {
        if (currentMapLoaded) {
            mapLoadFailed = false
            return@LaunchedEffect
        }
        mapLoadFailed = false
        kotlinx.coroutines.delay(12_000)
        if (!currentMapLoaded) mapLoadFailed = true
    }

    fun retryMapLoad() {
        if (mapSource == MapDisplaySource.GOOGLE) {
            googleMapLoaded = false
        } else {
            openStreetMapLoaded = false
        }
        mapLoadFailed = false
        mapLoadAttempt += 1
    }

    fun toggleMapSource() {
        mapLoadFailed = false
        mapLoadAttempt += 1
        if (mapSource == MapDisplaySource.GOOGLE) {
            val position = cameraPositionState.position
            updateRetainedCamera(
                MapCameraSnapshot(
                    position.target.latitude,
                    position.target.longitude,
                    position.zoom.toDouble()
                )
            )
            openStreetMapLoaded = false
            mapStyle = MapStylePreference.OPENSTREETMAP
            onMapStyleChanged(MapStylePreference.OPENSTREETMAP)
        } else {
            googleMapLoaded = false
            mapStyle = MapStylePreference.GOOGLE_STANDARD
            onMapStyleChanged(MapStylePreference.GOOGLE_STANDARD)
            scope.launch {
                val retained = retainedCamera()
                cameraPositionState.move(
                    CameraUpdateFactory.newLatLngZoom(
                        LatLng(retained.latitude, retained.longitude),
                        retained.zoom.toFloat()
                    )
                )
            }
        }
    }

    LaunchedEffect(cameraPositionState) {
        snapshotFlow {
            cameraPositionState.isMoving to cameraPositionState.cameraMoveStartedReason
        }.collectLatest { (isMoving, reason) ->
            if (isMoving && reason == CameraMoveStartedReason.GESTURE) {
                applyTrackingInteraction(trackingInteraction().onUserCameraGesture())
            }
        }
    }

    LaunchedEffect(
        userPose?.location?.elapsedRealtimeNanos,
        cameraFollowEnabled,
        currentMapLoaded,
        mapSource
    ) {
        val pose = userPose ?: return@LaunchedEffect
        if (!cameraFollowEnabled || !currentMapLoaded) return@LaunchedEffect
        val location = pose.location
        // During a hunt, following keeps you and the target in view together, like a catch
        // route's Follow; the fit/route toggle keeps its own state.
        val huntTarget = if (huntSession != null && !compactPictureInPicture) {
            arrivalTracking.activeDestination?.alert ?: huntTargetAlerts.firstOrNull()
        } else null
        if (huntTarget != null) {
            val previousFocus = huntFocus
            focusBrowsedAlert(huntTarget, location)
            huntFocus = previousFocus
            return@LaunchedEffect
        }
        val currentZoom = if (compactPictureInPicture) {
            pipZoom
        } else if (mapSource == MapDisplaySource.GOOGLE) {
            cameraPositionState.position.zoom.coerceAtLeast(16f).toDouble()
        } else {
            retainedZoom.coerceAtLeast(16.0)
        }
        val target = MapCameraSnapshot(location.latitude, location.longitude, currentZoom)
        updateRetainedCamera(target)
        if (mapSource == MapDisplaySource.GOOGLE) {
            cameraPositionState.animate(
                CameraUpdateFactory.newLatLngZoom(
                    LatLng(location.latitude, location.longitude),
                    currentZoom.toFloat()
                ),
                500
            )
        } else {
            openStreetMapController.setCamera(target, animate = true)
        }
    }

    val currentFocusBrowsedAlert by rememberUpdatedState(
        newValue = { alert: PokemonAlert, from: android.location.Location? ->
            val previousFocus = huntFocus
            focusBrowsedAlert(alert, from)
            huntFocus = previousFocus
        }
    )
    // Re-frame as the user walks, but only once they have actually moved: the fix stream is
    // about 1 Hz and animating the camera every second would be unreadable.
    LaunchedEffect(compactPictureInPicture, pipMode, selectedAlertId, currentMapLoaded, mapSource) {
        if (!compactPictureInPicture || pipMode != MapPipMode.BROWSE || !currentMapLoaded) {
            return@LaunchedEffect
        }
        val alert = renderedAlerts.firstOrNull { it.uniqueId == selectedAlertId } ?: return@LaunchedEffect
        if (mapSource == MapDisplaySource.OPENSTREETMAP) {
            // MapLibre reports its style loaded while Android is still resizing the map into
            // PiP. Let that transition settle before calculating bounds from its final size.
            delay(600)
        }
        snapshotFlow { userPose?.location }.collect { location ->
            if (location == null) return@collect
            val previousLatitude = lastFitLatitude
            val previousLongitude = lastFitLongitude
            val moved = previousLatitude == null || previousLongitude == null ||
                haversineMeters(
                    previousLatitude,
                    previousLongitude,
                    location.latitude,
                    location.longitude
                ) >= MAP_PIP_REFIT_METERS
            if (moved && huntFocus != HuntMapFocus.ROUTE) {
                currentFocusBrowsedAlert(alert, location)
            }
        }
    }

    LaunchedEffect(currentMapLoaded, renderedAlerts, locationLookupComplete, userLocation, mapSource) {
        if (currentMapLoaded && locationLookupComplete && !initialCameraPositioned) {
            val resolvedViewport = resolveInitialMapViewport(
                userLatitude = userLocation?.latitude,
                userLongitude = userLocation?.longitude,
                alerts = renderedAlerts
            )
            val viewport = if (compactPictureInPicture) {
                resolvedViewport.copy(zoom = pipZoom.toFloat())
            } else {
                resolvedViewport
            }
            val target = MapCameraSnapshot(viewport.latitude, viewport.longitude, viewport.zoom.toDouble())
            updateRetainedCamera(target)
            runCatching {
                if (mapSource == MapDisplaySource.GOOGLE) {
                    cameraPositionState.move(
                        CameraUpdateFactory.newLatLngZoom(
                            LatLng(viewport.latitude, viewport.longitude),
                            viewport.zoom
                        )
                    )
                } else {
                    openStreetMapController.setCamera(target)
                }
            }.onSuccess { initialCameraPositioned = true }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag(
                if (compactPictureInPicture) "map_pip_content" else "map_full_content"
            )
    ) {
        val useSidePanel = !compactPictureInPicture && maxWidth >= Dimens.TwoColumnBreakpoint
        val controlsEndPadding = if (useSidePanel) 392.dp else 16.dp
        // Everything the rail cannot express, so the "Filters" chip can say how much is hidden
        // behind it. Alert types are deliberately excluded: the rail already shows those.
        val advancedFilterRuleCount = remember(filterDefinition) {
            filterDefinition.advancedRuleCount +
                (if (filterDefinition.maxDistanceMeters > 0) 1 else 0) +
                (if (filterDefinition.maxWalkingMinutes > 0) 1 else 0)
        }
        // One outlined weather cell per scanned area. Suppressed in picture-in-picture,
        // where a 10km outline covers the whole window.
        val weatherCells = rememberMapWeatherCells(
            alerts = alerts,
            enabled = showWeatherCells && !compactPictureInPicture
        )

        // Measured rather than assumed: the chrome above the map is now the chip rail alone,
        // and the old hardcoded 72dp both overshot it and ignored the status bar, which pushed
        // the Google logo and the OpenStreetMap attribution further down than they needed.
        // The hosting tab already sits below the status bar (MainScaffold consumes that inset), so
        // only the chrome itself is reserved: the top bar and the rail under it.
        val topChromeInset = MapChromeTopInset
        val mapContentPadding = if (compactPictureInPicture) {
            PaddingValues(0.dp)
        } else {
            PaddingValues(
                start = 16.dp,
                top = topChromeInset,
                end = if (useSidePanel) 392.dp else 16.dp,
                bottom = MapChromeBottomInset
            )
        }
        val fitPaddingPx = with(density) {
            (if (useSidePanel) 104.dp else 72.dp).roundToPx()
        }
        val openStreetMapInsets = with(density) {
            MapContentInsets(
                left = if (compactPictureInPicture) 0 else 16.dp.roundToPx(),
                top = if (compactPictureInPicture) 0 else topChromeInset.roundToPx(),
                right = if (compactPictureInPicture) {
                    0
                } else {
                    (if (useSidePanel) 392.dp else 16.dp).roundToPx()
                },
                bottom = if (compactPictureInPicture) {
                    0
                } else {
                    MapChromeBottomInset.roundToPx()
                }
            )
        }
        val visibleCoordinates = remember(renderedAlerts) { resolveFitAllCoordinates(renderedAlerts) }
        // The map box, not the screen: on a tablet the navigation rail takes part of the width.
        val viewportWidthDp = maxWidth.value
        val viewportHeightDp = maxHeight.value
        val cameraAnchor = if (mapSource == MapDisplaySource.GOOGLE) {
            googleCameraAnchor
        } else {
            MapCameraSnapshot(retainedLatitude, retainedLongitude, retainedZoom)
        }
        // Half-zoom steps: reclustering twice per zoom step is visually indistinguishable
        // from reclustering on every frame, and survives a pinch in far fewer passes.
        val clusterZoom = kotlin.math.floor(cameraAnchor.zoom * 2.0) / 2.0
        // Both boxes derive from one retained anchor that survives small pans, so an ordinary
        // scroll no longer re-culls, re-clusters and rebuilds every marker at every idle.
        val retainedAnchor = remember { mutableStateOf<MapCameraSnapshot?>(null) }
        val clusterAnchor = remember(cameraAnchor, clusterZoom, viewportWidthDp, viewportHeightDp) {
            retainedMapAnchor(
                previous = retainedAnchor.value,
                latitude = cameraAnchor.latitude,
                longitude = cameraAnchor.longitude,
                zoom = clusterZoom,
                viewportWidthDp = viewportWidthDp,
                viewportHeightDp = viewportHeightDp
            ).also { retainedAnchor.value = it }
        }
        val viewportBounds = remember(clusterAnchor, viewportWidthDp, viewportHeightDp) {
            mapViewportBounds(
                centreLatitude = clusterAnchor.latitude,
                centreLongitude = clusterAnchor.longitude,
                zoom = clusterAnchor.zoom,
                viewportWidthDp = viewportWidthDp,
                viewportHeightDp = viewportHeightDp
            )
        }
        // The unpadded viewport: what the marker limit is actually counted against.
        val screenBounds = remember(clusterAnchor, viewportWidthDp, viewportHeightDp) {
            mapViewportBounds(
                centreLatitude = clusterAnchor.latitude,
                centreLongitude = clusterAnchor.longitude,
                zoom = clusterAnchor.zoom,
                viewportWidthDp = viewportWidthDp,
                viewportHeightDp = viewportHeightDp,
                marginFactor = 0.0
            )
        }
        val spawnRadiusMeters = spawnRadiusMeters(showSpawnRadius, spacialRendEnabled)
        val baseMarkerSizeDp = mapAlertMarkerSizeDp(
            compactPictureInPicture = compactPictureInPicture,
            emphasized = false,
            zoom = cameraAnchor.zoom.toFloat()
        )
        val emphasizedMarkerSizeDp = mapAlertMarkerSizeDp(
            compactPictureInPicture = compactPictureInPicture,
            emphasized = true,
            zoom = cameraAnchor.zoom.toFloat()
        )
        val clusterMarkerSizeDp = mapClusterMarkerSizeDp(compactPictureInPicture)
        val clusteringPreferences = rememberMapClusteringPreferences()
        val clusteringSettings by clusteringPreferences.settings.collectAsStateWithLifecycle(com.example.pokemonalertsv2.data.MapClusteringSettings())
        val preparedMarkers by rememberPreparedMapMarkers(
            alerts = renderedAlerts,
            bounds = viewportBounds,
            zoom = clusterZoom,
            spawnRadius = spawnRadiusMeters,
            protectedIds = protectedAlertIds,
            config = clusteringConfigOverride ?: clusteringSettings.config,
            screenBounds = screenBounds
        )
        val markerItems by rememberBatchedMapItems(preparedMarkers.items) { item ->
            when (item) {
                is MapMarkerItem.Alert -> item.alert.uniqueId
                is MapMarkerItem.Cluster -> "cluster-${item.id}"
            }
        }
        val circledAlerts by rememberBatchedMapItems(preparedMarkers.spawnAlerts, batchSize = 2) { it.uniqueId }
        // Use the complete target so countdown precision does not switch halfway through a batch.
        val renderedMarkerCount = preparedMarkers.items.count { it is MapMarkerItem.Alert }
        val minutePrecisionCountdown =
            showTimeLabels && renderedMarkerCount > ADAPTIVE_COUNTDOWN_PRECISION_THRESHOLD
        val markerTickMillis = when {
            !showTimeLabels -> 30_000L
            minutePrecisionCountdown -> 60_000L
            else -> 1_000L
        }
        val markerCountdownClock = rememberCountdownClock(markerTickMillis)

        fun fitVisibleAlerts() {
            if (huntSession != null) { pressHuntFocus(); return }
            applyTrackingInteraction(trackingInteraction().onShowAllAlerts())
            if (visibleCoordinates.isEmpty()) {
                Toast.makeText(context, R.string.map_no_alerts_to_show, Toast.LENGTH_SHORT).show()
                return
            }
            if (mapSource == MapDisplaySource.GOOGLE) {
                scope.launch {
                    if (visibleCoordinates.size == 1) {
                        val coordinate = visibleCoordinates.first()
                        cameraPositionState.animate(
                            CameraUpdateFactory.newLatLngZoom(
                                LatLng(coordinate.latitude, coordinate.longitude),
                                16f
                            ),
                            750
                        )
                    } else {
                        val bounds = LatLngBounds.Builder().apply {
                            visibleCoordinates.forEach { include(LatLng(it.latitude, it.longitude)) }
                        }.build()
                        cameraPositionState.animate(
                            CameraUpdateFactory.newLatLngBounds(bounds, fitPaddingPx),
                            750
                        )
                    }
                    val position = cameraPositionState.position
                    updateRetainedCamera(
                        MapCameraSnapshot(position.target.latitude, position.target.longitude, position.zoom.toDouble())
                    )
                }
            } else {
                openStreetMapController.fitAlerts(visibleCoordinates, fitPaddingPx)
            }
        }

        if (mapSource == MapDisplaySource.GOOGLE) {
            key(mapLoadAttempt) {
                GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
                contentPadding = mapContentPadding,
                // Shown where tiles are still missing; Google's own is light beige in both themes.
                googleMapOptionsFactory = { GoogleMapOptions().backgroundColor(if (darkTheme) 0xFF10131F.toInt() else 0xFFF7F9FB.toInt()) },
                onMapLoaded = {
                    googleMapLoaded = true
                    mapLoadFailed = false
                },
                properties = mapProperties,
                uiSettings = mapUiSettings
                ) {
                displayPose?.let { pose ->
                    val location = pose.location
                    Circle(
                        center = LatLng(location.latitude, location.longitude),
                        radius = location.accuracy.toDouble().coerceAtLeast(1.0),
                        fillColor = Color(MAP_USER_LOCATION_BLUE).copy(alpha = 0.14f),
                        strokeColor = Color(MAP_USER_LOCATION_BLUE).copy(alpha = 0.55f),
                        strokeWidth = 2f,
                        zIndex = 900f
                    )
                    Marker(
                        state = MarkerState(LatLng(location.latitude, location.longitude)),
                        icon = BitmapDescriptorFactory.fromBitmap(
                            remember(pose.headingDegrees != null) {
                                createMapUserMarkerBitmap(context, pose.headingDegrees != null)
                            }
                        ),
                        anchor = Offset(0.5f, 0.5f),
                        flat = true,
                        rotation = pose.headingDegrees ?: 0f,
                        zIndex = 1_000f
                    )
                }
                (huntPath as? HuntPath.Resolved)?.let { path ->
                    // Same look as the OpenStreetMap layers (RouteLineStyle.CLASSIC): later legs faded,
                    // the next leg bold with a white casing. Google gets no chevrons.
                    val rest = path.rest.map { LatLng(it.latitude, it.longitude) }
                    val next = path.next.map { LatLng(it.latitude, it.longitude) }
                    val look = RouteLineStyle.CLASSIC
                    @Composable fun line(points: List<LatLng>, stroke: RouteStroke, casing: Boolean, z: Float) {
                        if (points.size < 2) return
                        Polyline(
                            points = points,
                            color = if (casing) Color(stroke.casingColor).copy(alpha = stroke.casingOpacity)
                            else Color(stroke.color).copy(alpha = stroke.opacity),
                            width = (if (casing) stroke.casingWidth else stroke.width) * density.density,
                            startCap = RoundCap(), endCap = RoundCap(), jointType = JointType.ROUND, zIndex = z
                        )
                    }
                    line(rest, look.later, casing = true, 300f)
                    line(rest, look.later, casing = false, 301f)
                    line(next, look.next, casing = true, 302f)
                    line(next, look.next, casing = false, 303f)
                }
                if (cameraAnchor.zoom >= WEATHER_CELL_MIN_ZOOM) {
                    weatherCells.forEach { cell ->
                        key("weather-${cell.area}") {
                            Polygon(
                                points = cell.boundary.map { LatLng(it.latitude, it.longitude) },
                                fillColor = Color(AlertCategory.WEATHER.accentArgb).copy(alpha = 0.07f),
                                strokeColor = Color(AlertCategory.WEATHER.accentArgb).copy(alpha = 0.85f),
                                strokeWidth = 1.6f * density.density,
                                // Under everything: the cell spans kilometres, so anything it
                                // covered would read as tinted rather than as sitting on top.
                                zIndex = 100f
                            )
                            Marker(
                                state = remember(cell.centre) {
                                    MarkerState(
                                        LatLng(cell.centre.latitude, cell.centre.longitude)
                                    )
                                },
                                // No title or snippet: those produced Google's own info bubble,
                                // which is the wrong shape for this and had nothing useful in it.
                                icon = remember(cell.display.glyph, cell.display.confirmed) {
                                    BitmapDescriptorFactory.fromBitmap(
                                        createWeatherCellBitmap(
                                            context = context,
                                            glyph = cell.display.glyph,
                                            confirmed = cell.display.confirmed
                                        )
                                    )
                                },
                                anchor = Offset(0.5f, 0.5f),
                                zIndex = 110f,
                                onClick = {
                                    if (!compactPictureInPicture) selectedWeatherArea = cell.area
                                    true
                                }
                            )
                        }
                    }
                }
                if (spawnRadiusMeters != null && cameraAnchor.zoom >= SPAWN_CIRCLE_MIN_ZOOM) {
                    circledAlerts.forEach { alert ->
                        val coords = alert.mapCoordinatesOrNull() ?: return@forEach
                        key("radius-${alert.uniqueId}") {
                            Circle(
                                center = LatLng(coords.latitude, coords.longitude),
                                radius = spawnRadiusMeters,
                                fillColor = Color(0x471A73E8),
                                strokeColor = Color(0xFF1A73E8),
                                strokeWidth = 2.5f * density.density,
                                zIndex = 800f
                            )
                        }
                    }
                }
                markerItems.forEach { item ->
                    when (item) {
                        is MapMarkerItem.Alert -> key(item.alert.uniqueId) {
                            val emphasized = item.alert.uniqueId in emphasizedAlertIds
                            MapMarker(
                                alert = item.alert,
                                countdownClock = markerCountdownClock,
                                density = density,
                                showTimeLabel = showTimeLabels,
                                minutePrecisionCountdown = minutePrecisionCountdown,
                                goDexMatchResult = goDexMatches[item.alert.uniqueId]
                                    ?: GoDexMatchResult(GoDexMatchStatus.NOT_CONFIGURED),
                                onClick = {
                                    if (!compactPictureInPicture && !onHuntPinTap(item.alert)) {
                                        if (huntSession != null) focusBrowsedAlert(item.alert, huntOriginLocation)
                                        selectedAlertId = item.alert.uniqueId
                                    }
                                },
                                markerSizeDp = if (emphasized) {
                                    emphasizedMarkerSizeDp
                                } else {
                                    baseMarkerSizeDp
                                },
                                emphasized = emphasized,
                                ordinal = huntOrdinals[item.alert.uniqueId]
                            )
                        }
                        is MapMarkerItem.Cluster -> key("cluster-${item.id}") {
                            // Both cluster renderings answer a tap the same way. They used to
                            // differ: the stack marker opened the member list unconditionally,
                            // on the assumption that every non-overview cluster is a pile on one
                            // exact coordinate. The dense path breaks that - when the render
                            // budget forces grid clustering at this zoom the members cover real
                            // ground - and a tap there deserves a zoom, not several hundred rows.
                            val onClusterTap: () -> Unit = {
                                when (
                                    val interaction = if (compactPictureInPicture) {
                                        null
                                    } else {
                                        resolveMapClusterInteraction(
                                            cluster = item,
                                            clusteringCutoff = (clusteringConfigOverride ?: clusteringSettings.config).zoomCutoff.toDouble(),
                                            currentZoom = cameraAnchor.zoom,
                                            maximumZoom = mapProperties.maxZoomPreference.toDouble()
                                        )
                                    }
                                ) {
                                    null -> Unit
                                    MapClusterInteraction.ShowMembers -> {
                                        selectedClusterAlerts = item.alerts
                                    }
                                    is MapClusterInteraction.ZoomTo -> {
                                        scope.launch {
                                            cameraPositionState.animate(
                                                CameraUpdateFactory.newLatLngZoom(
                                                    LatLng(
                                                        interaction.target.latitude,
                                                        interaction.target.longitude
                                                    ),
                                                    interaction.target.zoom.toFloat()
                                                ),
                                                600
                                            )
                                        }
                                    }
                                }
                            }
                            run {
                                Marker(
                                    contentDescription = "${item.alerts.size} alerts",
                                    state = remember(item.latitude, item.longitude) {
                                        MarkerState(LatLng(item.latitude, item.longitude))
                                    },
                                    // fromBitmap copies the bitmap into a native descriptor, so
                                    // leaving it outside the remember paid for a copy of every
                                    // count bubble on every recomposition. Alert pins already
                                    // share one descriptor per icon; clusters do now too.
                                    icon = remember(
                                        item.id,
                                        item.sharedCategory,
                                        item.alerts.size,
                                        clusterMarkerSizeDp
                                    ) {
                                        BitmapDescriptorFactory.fromBitmap(
                                            createClusterMarkerBitmap(
                                                context = context,
                                                count = item.alerts.size,
                                                sharedCategory = item.sharedCategory,
                                                sizeDp = clusterMarkerSizeDp
                                            )
                                        )
                                    },
                                    anchor = Offset(0.5f, 0.5f),
                                    zIndex = MAP_CLUSTER_MARKER_Z_INDEX,
                                    onClick = {
                                        onClusterTap()
                                        true
                                    }
                                )
                            }
                        }
                    }
                }
                }
            }
        } else {
            key(mapLoadAttempt) {
                OpenStreetMapView(
                    modifier = Modifier.fillMaxSize(),
                    alerts = circledAlerts,
                    markerItems = markerItems,
                    countdownTickMillis = markerTickMillis,
                    minutePrecisionCountdown = minutePrecisionCountdown,
                    userPose = displayPose,
                    cameraSnapshot = retainedCamera(),
                    contentInsets = openStreetMapInsets,
                    showTimeLabels = showTimeLabels,
                    countdownClock = markerCountdownClock,
                    goDexMatches = goDexMatches,
                    controller = openStreetMapController,
                    onMapLoaded = {
                        openStreetMapLoaded = true
                        mapLoadFailed = false
                    },
                    onLoadError = {
                        mapLoadFailed = true
                        Toast.makeText(context, R.string.map_openstreetmap_unavailable, Toast.LENGTH_LONG).show()
                    },
                    onAlertClick = {
                        if (!compactPictureInPicture && !onHuntPinTap(it)) {
                            if (huntSession != null) focusBrowsedAlert(it, huntOriginLocation)
                            selectedAlertId = it.uniqueId
                        }
                    },
                    onClusterClick = { cluster ->
                        when (
                            val interaction = if (compactPictureInPicture) {
                                null
                            } else {
                                resolveMapClusterInteraction(
                                    cluster = cluster,
                                    clusteringCutoff = (clusteringConfigOverride ?: clusteringSettings.config).zoomCutoff.toDouble(),
                                    currentZoom = retainedZoom,
                                    maximumZoom = openStreetMapController.maximumZoom
                                )
                            }
                        ) {
                            null -> Unit
                            MapClusterInteraction.ShowMembers -> {
                                selectedClusterAlerts = cluster.alerts
                            }
                            is MapClusterInteraction.ZoomTo -> {
                                openStreetMapController.setCamera(interaction.target, animate = true)
                            }
                        }
                    },
                    onCameraChanged = ::updateRetainedCamera,
                    onUserGesture = {
                        applyTrackingInteraction(trackingInteraction().onUserCameraGesture())
                    },
                    onWeatherCellClick = { area ->
                        if (!compactPictureInPicture) selectedWeatherArea = area
                    },
                    spawnpoints = mapSpawnpoints,
                    selectedSpawnpointId = selectedSpawnpointId,
                    onSpawnpointClick = { id ->
                        if (!compactPictureInPicture) {
                            selectedWeatherArea = null
                            selectedSpawnpointId = id
                        }
                    },
                    onViewportChanged = { viewport, zoom -> spawnpointViewport = viewport to zoom },
                    showSpawnRadius = showSpawnRadius,
                    spacialRendEnabled = spacialRendEnabled,
                    weatherCells = weatherCells,
                    huntPath = huntPath,
                    interactive = !compactPictureInPicture,
                    protectedAlertIds = protectedAlertIds,
                    emphasizedAlertIds = emphasizedAlertIds,
                    huntOrdinals = huntOrdinals,
                    baseMarkerSizeDp = baseMarkerSizeDp,
                    emphasizedMarkerSizeDp = emphasizedMarkerSizeDp,
                    clusterMarkerSizeDp = clusterMarkerSizeDp
                )
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    // Above the Tools button in the bottom-left corner, where the Google logo
                    // goes too.
                    .padding(
                        start = 8.dp,
                        bottom = if (compactPictureInPicture) 8.dp else MapChromeBottomInset
                    )
                    .clickable {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/copyright"))
                        )
                    },
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                shape = MaterialTheme.shapes.extraSmall
            ) {
                Text(
                    text = stringResource(R.string.map_osm_attribution),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = mapLoadState != MapLoadState.READY,
            enter = appFadeIn(),
            exit = appFadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = MaterialTheme.shapes.large,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AnimatedContent(
                            // A map that is ready keeps saying "loading" while this fades away.
                            targetState = mapLoadState == MapLoadState.ERROR,
                            transitionSpec = { appFadeThrough() },
                            label = "map_load_state"
                        ) { failed ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (!failed) {
                                    CircularProgressIndicator(modifier = Modifier.size(36.dp))
                                    Text(
                                        text = "Loading ${
                                            if (mapSource == MapDisplaySource.GOOGLE) "Google Maps" else "OpenStreetMap"
                                        }\u2026",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                } else {
                                    Text(
                                        text = stringResource(R.string.alerts_map_couldn_t_be_loaded),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = stringResource(R.string.alerts_check_your_connection_retry_or_use),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(onClick = ::retryMapLoad) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.events_retry))
                                    }
                                    TextButton(onClick = ::toggleMapSource) {
                                        Text(
                                            if (mapSource == MapDisplaySource.GOOGLE) {
                                                "Use OpenStreetMap"
                                            } else {
                                                "Use Google Maps"
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // The last-resort readout. On a device with the status bar chip, or with the
        // floating pill, this stays off and the map keeps its space; it appears only
        // when neither surface is available, because a journey with no readout at all
        // is worse than one line over the map.
        val journeyDestination = arrivalTracking.activeDestination
        val failedPipTarget = renderedAlerts.firstOrNull {
            it.uniqueId == failedPipTargetId && it.uniqueId == selectedAlertId
        }.takeIf { compactPictureInPicture && pipMode == MapPipMode.BROWSE }
        if (failedPipTarget != null) {
            // A refused start has no notification to carry this information.
            Surface(
                modifier = Modifier.align(Alignment.TopCenter)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("map_pip_browse_chip"),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = stringResource(R.string.map_pip_tracking_unavailable, huntTargetTitle(failedPipTarget)),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        } else if (compactPictureInPicture && journeyDestination != null && journeyReadoutOnMap) {
            Surface(
                modifier = Modifier
                    // Top, not bottom: the OpenStreetMap attribution owns the bottom
                    // edge and the two would sit on top of each other in this window.
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("map_journey_label"),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = journeyDetailText(
                        alert = journeyDestination.alert,
                        distanceMeters = journeyDistanceMeters,
                        inRange = false,
                        huntActive = huntSession != null,
                        inRangeFallback = stringResource(R.string.journey_overlay_in_range),
                        locatingFallback = stringResource(R.string.journey_overlay_locating)
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Any active narrowing can empty the map, not just a muted category, so the recovery
        // action clears both stores at once rather than only the rail.
        AnimatedVisibility(
            visible = !compactPictureInPicture && alerts.isNotEmpty() && filteredAlerts.isEmpty() &&
                (selectedCategories.isNotEmpty() || advancedFilterRuleCount > 0),
            enter = appExpandIn(),
            exit = appCollapseOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            AnimatedEmptyState(
                title = stringResource(R.string.map_no_matches_title),
                message = stringResource(R.string.map_no_matches_message),
                ctaText = stringResource(R.string.map_no_matches_cta),
                onAction = {
                    onSelectedCategoriesChange(emptySet())
                    onFilterDefinitionChange(FilterDefinition())
                },
                modifier = Modifier.padding(Spacing.xxl)
            )
        }

        if (!compactPictureInPicture && preparedMarkers.markerLimitActive) {
            Surface(modifier = Modifier.align(Alignment.TopCenter).padding(top = topChromeInset + Spacing.lg),
                shape = MaterialTheme.shapes.small) {
                Text(stringResource(R.string.alerts_marker_limit_active), modifier = Modifier.padding(8.dp), style = MaterialTheme.typography.labelSmall)
            }
        }
        if (!compactPictureInPicture && showMapTools) {
            MapToolsSheet(onDismiss = { showMapTools = false }) {
                MapToolsContent(
                    refreshing = syncStatus is SyncStatus.Loading || syncStatus is SyncStatus.Refreshing,
                    onRefresh = onRefresh,
                    onEnterPictureInPicture = onEnterPictureInPicture?.let {
                        {
                            showMapTools = false
                            requestFloatingMap()
                        }
                    },
                    onOpenHuntSetup = {
                        showMapTools = false
                        showHuntSetup = true
                    },
                    userLocation = userLocation,
                    onOpenCatchRoutes = {
                        showMapTools = false
                        context.startActivity(
                            android.content.Intent(context, com.example.pokemonalertsv2.catchroutes.CatchRoutesActivity::class.java)
                        )
                    },
                    onOpenMegaBoost = {
                        showMapTools = false
                        showMegaBoost = true
                    }
                )
            }
        }
        if (!compactPictureInPicture && showHuntSetup) {
            HuntTargetSheet(
                catalog = filterCatalog,
                artwork = filterArtwork,
                questRewardThumbnails = questRewardThumbnails,
                categoryCounts = categoryCounts,
                editing = huntSession,
                onDismiss = {
                    showHuntSetup = false
                    onHuntSetupClosed(false)
                },
                onStart = { name, definition, savedHuntId, area ->
                    val editing = huntSession != null
                    val mirrored = huntMirrored
                    showHuntSetup = false
                    scope.launch {
                        if (editing && mirrored) {
                            com.example.pokemonalertsv2.sync.live.LiveSessions.editMirroredHunt(
                                context,
                                com.example.pokemonalertsv2.sync.live.LiveTargets(name, definition, savedHuntId, area)
                            )
                        } else if (editing) {
                            updateHunt(context, name, definition, savedHuntId, area)
                        } else {
                            startHunt(context, name, definition, savedHuntId, area)
                        }
                    }
                    onHuntSetupClosed(true)
                }
            )
        }
        if (!compactPictureInPicture && showMegaBoost) {
            com.example.pokemonalertsv2.megaboost.MegaBoostSheet(onDismiss = { showMegaBoost = false })
        }
        // Filters live on the map so a quick narrowing never costs a trip to Settings.
        // Only one of the filter sheet and the alert detail sheet is ever open.
        // One of the top bar's two sheets, never both, and never over an alert's details.
        if (!compactPictureInPicture && selectedAlert == null) {
            val panelModifier = if (useSidePanel) Modifier.align(Alignment.TopEnd) else Modifier
            when (openPanel) {
                MapPanelScope.FILTERS -> MapFiltersSheet(
                    definition = filterDefinition,
                    catalog = filterCatalog,
                    artwork = filterArtwork,
                    rewardThumbnails = questRewardThumbnails,
                    visibleCount = filteredAlerts.size,
                    totalCount = alerts.size,
                    categoryCounts = categoryCounts,
                    onDefinitionChange = onFilterDefinitionChange,
                    onOpenFilterStudio = { openPanel = null; onOpenFilterStudio() },
                    onDismiss = { openPanel = null },
                    useSidePanel = useSidePanel,
                    modifier = panelModifier
                )
                MapPanelScope.LAYERS -> MapLayersSheet(
                    userLocation = userLocation,
                    weatherCells = weatherCells,
                    // The retained camera, not the Google camera state: that one is not driven
                    // while the OpenStreetMap layer is the visible one.
                    mapCentre = retainedCamera(),
                    mapStyle = mapStyle,
                    onMapStyleChanged = {
                        mapStyle = it
                        onMapStyleChanged(it)
                    },
                    showTimeLabels = showTimeLabels,
                    onToggleTimeLabels = { onShowTimeLabelsChanged(!showTimeLabels) },
                    showWeatherCells = showWeatherCells,
                    onToggleWeatherCells = onToggleWeatherCells,
                    showHuntPath = showHuntPath,
                    onToggleHuntPath = onToggleHuntPath,
                    showSpawnRadius = showSpawnRadius,
                    onToggleSpawnRadius = onToggleSpawnRadius,
                    spacialRendEnabled = spacialRendEnabled,
                    onToggleSpacialRend = onToggleSpacialRend,
                    showSpawnpoints = showSpawnpoints,
                    onToggleSpawnpoints = onToggleSpawnpoints,
                    showDismissed = mapShowDismissed,
                    onToggleDismissed = { onMapShowDismissedChange(!mapShowDismissed) },
                    autoEnterPictureInPicture = autoEnterPictureInPicture,
                    onToggleAutoEnterPictureInPicture = if (onEnterPictureInPicture != null) {
                        onToggleAutoEnterPictureInPicture
                    } else {
                        null
                    },
                    onDismiss = { openPanel = null },
                    useSidePanel = useSidePanel,
                    modifier = panelModifier
                )
                null -> Unit
            }
        }

        if (!compactPictureInPicture && selectedAlert == null && selectedClusterAlerts.isEmpty()) {
            selectedSpawnpointId
                ?.let { id -> mapSpawnpoints.firstOrNull { it.id == id } }
                ?.let { point ->
                    SpawnpointDetailSheet(
                        selections = listOf(
                            SpawnpointSelection(
                                pointId = point.id,
                                point = CatchPoint(point.latitude, point.longitude),
                                opportunities = emptyList(),
                                encounters = emptyList()
                            )
                        ),
                        itinerary = null,
                        loadDetail = { id -> withContext(Dispatchers.IO) { spawnpointDetails.detail(id) } },
                        onDismiss = { selectedSpawnpointId = null }
                    )
                }
        }

        // One sheet at a time: the weather sheet yields to an alert or a cluster the way
        // those two already yield to each other.
        if (!compactPictureInPicture && selectedAlert == null && selectedClusterAlerts.isEmpty()) {
            selectedWeatherArea
                ?.let { area -> weatherCells.firstOrNull { it.area == area } }
                ?.let { cell ->
                    MapWeatherSheet(
                        cell = cell,
                        onDismiss = { selectedWeatherArea = null },
                        onHideWeather = {
                            selectedWeatherArea = null
                            onToggleWeatherCells()
                        }
                    )
                }
        }

        if (!compactPictureInPicture && selectedClusterAlerts.isNotEmpty()) {
            ModalBottomSheet(
                onDismissRequest = { selectedClusterAlerts = emptyList() },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                MapClusterMemberList(
                    alerts = selectedClusterAlerts,
                    countdownClock = markerCountdownClock,
                    onSelect = { alert ->
                        selectedClusterAlerts = emptyList()
                        selectedAlertId = alert.uniqueId
                    }
                )
            }
        }

        if (!compactPictureInPicture) {
            val chromeState = MapChromeState(
                visibleCount = filteredAlerts.size,
                totalCount = alerts.size,
                categoryCounts = categoryCounts,
                mutedCategories = selectedCategories,
                syncStatus = syncStatus,
                advancedFilterRuleCount = advancedFilterRuleCount,
                hunt = huntSession?.let { hunt ->
                    MapChromeHunt(
                        name = hunt.name,
                        target = arrivalTracking.activeDestination?.alert,
                        distanceMeters = journeyDistanceMeters,
                        focus = huntFocus
                    )
                },
                locate = when {
                    cameraFollowEnabled && trackingStatus == MapTrackingStatus.DEGRADED -> MapLocateState.FOLLOWING_DEGRADED
                    cameraFollowEnabled -> MapLocateState.FOLLOWING
                    trackingRequested -> MapLocateState.REQUESTED
                    else -> MapLocateState.IDLE
                },
                mapLoaded = currentMapLoaded,
                alertSelected = selectedAlert != null,
                useSidePanel = useSidePanel,
                showBackButton = showBackButton
            )
            val chromeActions = MapChromeActions(
                onCategoriesChange = onSelectedCategoriesChange,
                onBack = onBack,
                onOpenSettings = onOpenSettings,
                onOpenFilters = { openPanel = MapPanelScope.FILTERS },
                onOpenLayers = { openPanel = MapPanelScope.LAYERS },
                onOpenTools = { showMapTools = true },
                onFit = ::fitVisibleAlerts,
                onLocate = ::locateUser,
                onRefresh = onRefresh
            )
            val liveStreamConnectedAt by com.example.pokemonalertsv2.sync.DeviceSync.streamConnectedAt.collectAsStateWithLifecycle()
            val livePending by com.example.pokemonalertsv2.sync.live.LiveSessions.pending.collectAsStateWithLifecycle()
            val catchMirror by com.example.pokemonalertsv2.sync.live.LiveSessions.catchMirror.collectAsStateWithLifecycle()
            val journeyMirror by com.example.pokemonalertsv2.sync.live.LiveSessions.journeyMirror.collectAsStateWithLifecycle()
            val raidWatchMirror by com.example.pokemonalertsv2.sync.live.LiveSessions.raidWatchMirror.collectAsStateWithLifecycle()
            val huntActions = com.example.pokemonalertsv2.ui.alerts.mapchrome.HuntChromeActions(
                onOpenTarget = { huntView?.target?.let { target -> focusBrowsedAlert(target, huntOriginLocation); selectedAlertId = target.uniqueId } },
                onAction = { action -> com.example.pokemonalertsv2.sync.live.LiveSessions.hunt(context, action) },
                onEditTargets = { showHuntSetup = true },
                onToggleRouteLine = onToggleHuntPath,
                onOpenTools = { showMapTools = true },
                onTakeOver = {
                    scope.launch {
                        val result = com.example.pokemonalertsv2.sync.live.LiveSessions.takeOverHunt(context)
                        val message = when (result) {
                            com.example.pokemonalertsv2.sync.live.LiveSessions.TakeOverResult.DONE -> R.string.live_take_over_done
                            com.example.pokemonalertsv2.sync.live.LiveSessions.TakeOverResult.NEEDS_PERMISSION -> R.string.live_take_over_permission
                            com.example.pokemonalertsv2.sync.live.LiveSessions.TakeOverResult.NOTHING_TO_TAKE -> null
                        }
                        message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                    }
                }
            )
            val hunt = huntView
            val mirrors = buildList<@Composable () -> Unit> {
                catchMirror?.let { route ->
                    add {
                        val session = route.session
                        com.example.pokemonalertsv2.ui.alerts.mapchrome.MirroredSessionCard(
                            title = stringResource(R.string.live_route_on_device, route.owner.deviceName.ifBlank { "?" }),
                            detail = if (session.paused) stringResource(R.string.live_route_paused)
                            else androidx.compose.ui.res.pluralStringResource(R.plurals.live_route_next, session.caught, session.caught,com.example.pokemonalertsv2.hunt.formatHuntDistance(route.position?.walkedMeters ?: session.walkedMeters)),
                            actions = listOf(
                                stringResource(if (session.paused) R.string.live_resume else R.string.live_pause) to {
                                    com.example.pokemonalertsv2.sync.live.LiveSessions.catchRoute(
                                        context,
                                        if (session.paused) com.example.pokemonalertsv2.sync.live.LiveAction.RESUME else com.example.pokemonalertsv2.sync.live.LiveAction.PAUSE
                                    )
                                },
                                stringResource(R.string.live_skip) to { com.example.pokemonalertsv2.sync.live.LiveSessions.catchRoute(context, com.example.pokemonalertsv2.sync.live.LiveAction.SKIP) },
                                stringResource(R.string.live_take_over) to {
                                    scope.launch {
                                        val result = com.example.pokemonalertsv2.sync.live.LiveSessions.takeOverCatchRoute(context)
                                        if (result == com.example.pokemonalertsv2.sync.live.LiveSessions.TakeOverResult.NEEDS_PERMISSION) {
                                            Toast.makeText(context, R.string.live_take_over_permission, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            )
                        )
                    }
                }
                journeyMirror?.let { journey ->
                    add {
                        com.example.pokemonalertsv2.ui.alerts.mapchrome.MirroredSessionCard(
                            title = stringResource(R.string.live_journey_on_device, journey.owner.deviceName.ifBlank { "?" }, huntTargetTitle(journey.alert)),
                            detail = null,
                            actions = listOf(stringResource(R.string.live_stop) to { com.example.pokemonalertsv2.sync.live.LiveSessions.stopJourney(context) })
                        )
                    }
                }
                raidWatchMirror?.let { watch ->
                    add {
                        com.example.pokemonalertsv2.ui.alerts.mapchrome.MirroredSessionCard(
                            title = stringResource(R.string.live_raid_watch_on_device, watch.owner.deviceName.ifBlank { "?" }, huntTargetTitle(watch.alert)),
                            detail = null,
                            actions = listOf(stringResource(R.string.live_stop) to { com.example.pokemonalertsv2.sync.live.LiveSessions.stopRaidWatch(context) })
                        )
                    }
                }
            }
            MapChrome(
                state = chromeState,
                actions = chromeActions,
                huntBanner = hunt?.let { view ->
                    {
                        com.example.pokemonalertsv2.ui.alerts.mapchrome.HuntBanner(
                            view = view,
                            ordinal = view.targetId?.let { huntOrdinals[it] },
                            routeLineShown = showHuntPath,
                            streamConnectedAt = liveStreamConnectedAt,
                            actions = huntActions
                        )
                    }
                },
                huntDock = hunt?.let { view ->
                    {
                        com.example.pokemonalertsv2.ui.alerts.mapchrome.HuntDock(
                            view = view,
                            pending = livePending.takeIf { view.isMirror },
                            onAction = huntActions.onAction
                        )
                    }
                },
                mirroredSessions = mirrors.takeIf { it.isNotEmpty() }?.let { cards -> { cards.forEach { it() } } }
            )
        }

        if (!compactPictureInPicture) selectedAlert?.let { alert ->
            val companions = remember(alert, renderedAlerts) { sameStopCompanions(alert, renderedAlerts) }
            val distanceInfo = remember(
                alert.uniqueId,
                userLocation?.latitude,
                userLocation?.longitude,
                selectedWalkingRoute
            ) {
                resolveMapAlertDistanceInfo(userLocation, alert, selectedWalkingRoute)
            }
            val isDismissed = alert.uniqueId in dismissedAlertIds
            val dismissFromMap = {
                onDismissAlert(alert.uniqueId)
                // The marker is gone once the card closes, unless dismissed alerts are shown.
                if (!mapShowDismissed) selectedAlertId = null
                Toast.makeText(context, com.example.pokemonalertsv2.util.AppText.get(com.example.pokemonalertsv2.R.string.i18n_alert_dismissed), Toast.LENGTH_SHORT).show()
            }
            val restoreFromMap = {
                onRestoreAlert(alert.uniqueId)
                Toast.makeText(context, com.example.pokemonalertsv2.util.AppText.get(com.example.pokemonalertsv2.R.string.i18n_alert_restored), Toast.LENGTH_SHORT).show()
            }
            if (useSidePanel) {
                MapAlertSidePanel(
                    alert = alert,
                    goDexStatus = goDexMatches[alert.uniqueId]
                        ?: GoDexMatchResult(GoDexMatchStatus.NOT_CONFIGURED),
                    distanceInfo = distanceInfo,
                    onDismiss = { selectedAlertId = null },
                    isGoing = arrivalTracking.isTracking(alert),
                    onGoing = { arrivalTracking.onToggle(alert) },
                    onOpenMaps = { openMapForAlert(context, alert) },
                    onShare = { scope.launch { AlertShareCard.share(context, alert) } },
                    onOpenFullDetail = {
                        context.startActivity(AlertDetailActivity.createIntent(context, alert))
                    },
                    modifier = Modifier.align(Alignment.TopEnd),
                    isDismissed = isDismissed,
                    onDismissAlert = dismissFromMap,
                    onRestoreAlert = restoreFromMap,
                    companions = companions,
                    onOpenCompanion = { context.startActivity(AlertDetailActivity.createIntent(context, it)) }
                )
            } else {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
                ModalBottomSheet(
                    onDismissRequest = { selectedAlertId = null },
                    sheetState = sheetState,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    MapAlertDetailContent(
                        alert = alert,
                        goDexStatus = goDexMatches[alert.uniqueId]
                            ?: GoDexMatchResult(GoDexMatchStatus.NOT_CONFIGURED),
                        distanceInfo = distanceInfo,
                        onDismiss = { selectedAlertId = null },
                        isGoing = arrivalTracking.isTracking(alert),
                        onGoing = { arrivalTracking.onToggle(alert) },
                        onOpenMaps = { openMapForAlert(context, alert) },
                        onShare = { scope.launch { AlertShareCard.share(context, alert) } },
                        onOpenFullDetail = {
                            context.startActivity(AlertDetailActivity.createIntent(context, alert))
                        },
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                        isDismissed = isDismissed,
                        onDismissAlert = dismissFromMap,
                        onRestoreAlert = restoreFromMap,
                    companions = companions,
                    onOpenCompanion = { context.startActivity(AlertDetailActivity.createIntent(context, it)) },
                        showCloseButton = false
                    )
                }
            }
        }
    }
}
private const val SPAWNPOINT_LOAD_DEBOUNCE_MILLIS = 300L
