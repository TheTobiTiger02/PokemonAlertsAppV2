package com.example.pokemonalertsv2.ui.checklists

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.rememberScrollState
import com.example.pokemonalertsv2.ui.motion.appSharedAxisX
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.checklists.ChecklistKind
import com.example.pokemonalertsv2.data.checklists.ChecklistRepository
import com.example.pokemonalertsv2.data.database.ChecklistEntity
import com.example.pokemonalertsv2.data.database.isGoDexAccount
import com.example.pokemonalertsv2.data.database.GoDexEntryEntity
import com.example.pokemonalertsv2.data.gamemaster.GameMasterRepository
import com.example.pokemonalertsv2.data.godex.GoDexRepository
import com.example.pokemonalertsv2.data.godex.GoDexSessionState
import com.example.pokemonalertsv2.ui.godex.GoDexLoginActivity
import com.example.pokemonalertsv2.util.AppText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * A checklist someone asked to open from outside the tab (a deep link, the GoDex settings page),
 * waiting for the Checklists tab to show it.
 */
object ChecklistDeepLink {
    /** The GoDex Hundo collection; other checklists use their own ids. */
    const val GODEX = "godex"

    private val pendingState = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = pendingState.asStateFlow()

    fun open(checklistId: String = GODEX) {
        pendingState.value = checklistId
    }

    fun consume() {
        pendingState.value = null
    }
}

/** What the Checklists tab shows: the lists, or one of them. */
private sealed class ChecklistPage(val key: String) {
    data object Lists : ChecklistPage("lists")
    data object GoDex : ChecklistPage("godex")
    data class Other(val checklist: ChecklistEntity) : ChecklistPage("other-" + checklist.id)
    data class DexTracker(val collection: com.example.pokemonalertsv2.data.dextracker.DexTrackerCollection) : ChecklistPage("dextracker-" + collection.id)
}

/** The Checklists tab: the user's checklists with their progress, and the editor for one. */
@Composable
internal fun ChecklistsRoute(onOpenGoDexSettings: () -> Unit, onOpenSettings: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val goDex = remember(context) { GoDexRepository.getInstance(context) }
    val checklistRepository = remember(context) { ChecklistRepository.getInstance(context) }
    val goDexEntries by goDex.entries.collectAsStateWithLifecycle()
    val config by goDex.config.collectAsStateWithLifecycle()
    val allChecklists by checklistRepository.checklists.collectAsStateWithLifecycle(initialValue = emptyList())
    // Dex Tracker collections keep only their settings here and are listed in their own section.
    val others = allChecklists.filter { it.source != ChecklistEntity.SOURCE_DEXTRACKER }
    val requested by ChecklistDeepLink.pending.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var settingsFor by remember { mutableStateOf<ChecklistEntity?>(null) }
    var dexTrackerOpen by remember { mutableStateOf<com.example.pokemonalertsv2.data.dextracker.DexTrackerCollection?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var accountCollections by rememberSaveable { mutableStateOf(false) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(requested) {
        requested?.let {
            openId = it
            ChecklistDeepLink.consume()
        }
    }
    val openOther = others.firstOrNull { it.id == openId }
    val editingGoDex = openId == ChecklistDeepLink.GODEX && config.isConnected
    BackHandler(enabled = editingGoDex || openOther != null) { openId = null }
    BackHandler(enabled = dexTrackerOpen != null) { dexTrackerOpen = null }
    val dexTracker = rememberDexTrackerSource { message -> scope.launch { snackbarHostState.showSnackbar(message) } }

    fun run(action: suspend () -> String?) {
        if (busy) return
        busy = true
        scope.launch {
            val message = try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                error.message ?: error.javaClass.simpleName
            } finally {
                busy = false
            }
            message?.let { snackbarHostState.showSnackbar(it) }
        }
    }

    val badging = remember(allChecklists) { allChecklists.filter { it.useForAlerts }.mapTo(HashSet()) { it.id } }
    // Read here rather than in the list view, so the lists are complete the moment the user comes back to them.
    val lists = buildList<ChecklistSummary> {
        if (config.isConnected) add(
            checklistSummary(
                id = ChecklistDeepLink.GODEX,
                title = config.collectionTitle.ifBlank { stringResource(R.string.settings_godex_collection) },
                source = stringResource(R.string.checklists_source_godex),
                entries = goDexEntries
            ) { openId = ChecklistDeepLink.GODEX }
        )
        others.forEach { checklist ->
            val rows by key(checklist.id) {
                remember(checklist.id) { checklistRepository.entries(checklist.id) }.collectAsStateWithLifecycle(initialValue = null)
            }
            // Left out until it is read: a list that says 0 of 0 claims something that is not true.
            rows?.let { read ->
                add(
                    checklistSummary(
                        id = checklist.id,
                        title = checklist.title,
                        source = stringResource(if (checklist.source == ChecklistEntity.SOURCE_LOCAL) R.string.checklists_source_local else R.string.checklists_source_godex) +
                            " · " + kindLabel(ChecklistKind.fromName(checklist.kind)),
                        entries = remember(read) { read.map { it.asGoDexEntry() } },
                        badges = checklist.id in badging
                    ) { openId = checklist.id }
                )
            }
        }
        dexTracker?.lists.orEmpty().forEach { list ->
            add(dexTrackerSummary(list, ChecklistRepository.dexTrackerChecklistId(list.collection.id) in badging) { dexTrackerOpen = list.collection })
        }
    }
    val listScroll = rememberScrollState()
    val page = dexTrackerOpen?.let { ChecklistPage.DexTracker(it) }
        ?: ChecklistPage.GoDex.takeIf { editingGoDex }
        ?: openOther?.let { ChecklistPage.Other(it) }
        ?: ChecklistPage.Lists

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = page,
            transitionSpec = { appSharedAxisX(forward = targetState != ChecklistPage.Lists) },
            contentKey = { it.key },
            label = "checklist_page"
        ) { shown ->
            // Only what [shown] carries: the page that leaves is still drawn after it was closed.
            when (shown) {
                is ChecklistPage.DexTracker -> com.example.pokemonalertsv2.ui.checklists.dextracker.DexTrackerCollectionScreen(
                    shown.collection,
                    initialEntries = dexTracker?.lists?.firstOrNull { it.collection.id == shown.collection.id }?.entries,
                    onBack = { dexTrackerOpen = null },
                    onSettings = { scope.launch { settingsFor = checklistRepository.dexTrackerSettings(shown.collection) } }
                )
                ChecklistPage.GoDex -> GoDexHundoEditor(goDex, goDexEntries, config.collectionTitle, onSettings = onOpenGoDexSettings, onBack = { openId = null })
                is ChecklistPage.Other -> OtherChecklistEditor(checklistRepository, shown.checklist, onSettings = { settingsFor = shown.checklist }, onBack = { openId = null })
                ChecklistPage.Lists -> ChecklistList(
                    lists = lists,
                    scroll = listScroll,
                    goDexConnected = config.isConnected,
                    goDexLists = others.count { it.source != ChecklistEntity.SOURCE_LOCAL } + if (config.isConnected) 1 else 0,
                    dexTracker = dexTracker,
                    busy = busy,
                    onAddGoDex = { adding = true },
                    onAccountCollections = if (config.sessionCookies.isNotBlank()) ({ accountCollections = true }) else null,
                    onNewChecklist = { creating = true },
                    onOpenGoDexSettings = onOpenGoDexSettings,
                    onOpenSettings = onOpenSettings
                )
            }
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }

    if (adding) {
        AddGoDexDialog(
            busy = busy,
            onDismiss = { adding = false },
            onAdd = { url ->
                run {
                    val added = checklistRepository.addGoDex(url)
                    adding = false
                    AppText.get(R.string.checklists_added, added.title)
                }
            }
        )
    }
    if (accountCollections) {
        GoDexCollectionsSheet(
            mode = GoDexCollectionsMode.ADD,
            onDismiss = { accountCollections = false },
            onMessage = { message -> scope.launch { snackbarHostState.showSnackbar(message) } }
        )
    }
    if (creating) {
        NewChecklistDialog(
            busy = busy,
            onDismiss = { creating = false },
            onCreate = { title, kind, range ->
                run {
                    com.example.pokemonalertsv2.data.PokemonSpeciesRepository.getInstance(context).syncIfNeeded()
                    val created = checklistRepository.createLocal(title, kind, range)
                    creating = false
                    openId = created.id
                    null
                }
            }
        )
    }
    settingsFor?.let { checklist ->
        ChecklistSettingsSheet(
            checklist = checklist,
            busy = busy,
            onDismiss = { settingsFor = null },
            onChange = { changed ->
                settingsFor = changed
                scope.launch { checklistRepository.update(changed) }
            },
            onRefresh = { run { checklistRepository.refresh(checklist.id); AppText.get(R.string.checklists_refreshed) } },
            onRemove = {
                settingsFor = null
                run { checklistRepository.delete(checklist.id); null }
            }
        )
    }
}

@Composable
internal fun kindLabel(kind: ChecklistKind): String = stringResource(
    when (kind) {
        ChecklistKind.HUNDO -> R.string.checklists_kind_hundo
        ChecklistKind.SHINY -> R.string.checklists_kind_shiny
        ChecklistKind.XXL -> R.string.checklists_kind_xxl
        ChecklistKind.XXS -> R.string.checklists_kind_xxs
        ChecklistKind.COSTUME -> R.string.checklists_kind_costume
        ChecklistKind.LUCKY -> R.string.checklists_kind_lucky
        ChecklistKind.SHADOW -> R.string.checklists_kind_shadow
        ChecklistKind.DYNAMAX -> R.string.checklists_kind_dynamax
        ChecklistKind.ANY -> R.string.checklists_kind_any
    }
)

/** The GoDex Hundo collection: editable when signed in, marks go back to goDex. */
@Composable
private fun GoDexHundoEditor(goDex: GoDexRepository, entries: List<GoDexEntryEntity>, title: String, onSettings: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val config by goDex.config.collectAsStateWithLifecycle()
    val pendingKeys by goDex.pendingEntryKeys.collectAsStateWithLifecycle()
    val sync by goDex.syncUiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { runCatching { goDex.refreshForPageEntry() } }
    EditorFrame(title.ifBlank { stringResource(R.string.settings_godex_collection) }, entries, onBack, onSettings = onSettings) { families, types ->
        GoDexChecklistEditor(
            entries = entries,
            pendingEntryKeys = pendingKeys,
            canEdit = config.hasWriteBackUrl,
            sessionState = sync.sessionState,
            isSyncing = sync.isSyncing,
            syncError = sync.errorMessage,
            pendingCount = sync.pendingCount,
            families = families,
            typesByDexAndRegion = types,
            onSetCaught = { keys, caught -> goDex.setCaught(keys, caught) },
            onUndo = { goDex.undo(it) },
            onSignIn = { context.startActivity(GoDexLoginActivity.createIntent(context)) }
        )
    }
}

/**
 * A goDex collection (read-only when added by link; marked here and written back when it is the
 * signed-in account's own) or a checklist made in the app (marked here, Pokémon added and
 * removed here).
 */
@Composable
private fun OtherChecklistEditor(repository: ChecklistRepository, checklist: ChecklistEntity, onSettings: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows by remember(checklist.id) { repository.entries(checklist.id) }.collectAsStateWithLifecycle(initialValue = null)
    val entries = remember(rows) { rows.orEmpty().map { it.asGoDexEntry() } }
    val local = checklist.source == ChecklistEntity.SOURCE_LOCAL
    val account = checklist.isGoDexAccount
    val goDex = remember(context) { GoDexRepository.getInstance(context) }
    val sync by goDex.syncUiState.collectAsStateWithLifecycle()
    val pendingByChecklist by repository.pendingEntryKeys.collectAsStateWithLifecycle(initialValue = emptyMap())
    val pending = pendingByChecklist[checklist.id].orEmpty()
    var addingSpecies by rememberSaveable { mutableStateOf(false) }
    EditorFrame(
        checklist.title,
        entries,
        onBack,
        onSettings = onSettings,
        actions = {
            if (local) {
                IconButton(onClick = { addingSpecies = true }) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.checklists_add_pokemon))
                }
            }
        }
    ) { families, types ->
        if (rows != null) GoDexChecklistEditor(
            entries = entries,
            pendingEntryKeys = pending,
            canEdit = local || account,
            sessionState = if (account) sync.sessionState else GoDexSessionState.NONE,
            isSyncing = false,
            syncError = if (account) sync.errorMessage else null,
            pendingCount = pending.size,
            families = families,
            typesByDexAndRegion = types,
            onSetCaught = { keys, caught ->
                if (account) repository.setGoDexCaught(checklist.id, keys, caught) else repository.setLocalCaught(checklist.id, keys, caught)
            },
            onUndo = { if (account) repository.undoGoDex(checklist.id, it) else repository.undoLocal(checklist.id, it) },
            onSignIn = if (account) ({ context.startActivity(GoDexLoginActivity.createIntent(context)) }) else null,
            onRemove = if (local) ({ keys -> scope.launch { repository.removeEntries(checklist.id, keys) } }) else null
        )
    }
    if (addingSpecies) {
        AddSpeciesDialog(
            present = remember(entries) { entries.mapTo(HashSet()) { it.pokedexId } },
            onDismiss = { addingSpecies = false },
            onAdd = { dex ->
                addingSpecies = false
                scope.launch { repository.addSpecies(checklist.id, dex) }
            }
        )
    }
}

/** Back arrow and title over an editor, plus the families and types its filters need. */
@Composable
private fun EditorFrame(
    title: String,
    entries: List<GoDexEntryEntity>,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    actions: @Composable () -> Unit = {},
    content: @Composable (families: Map<Int, Int>, types: Map<Pair<Int, String?>, List<String>>) -> Unit
) {
    val context = LocalContext.current
    val families = remember(context) { evolutionFamilies(GoDexRepository.getInstance(context).evolutionEdges) }
    var types by remember { mutableStateOf<Map<Pair<Int, String?>, List<String>>>(emptyMap()) }
    val dexNumbers = remember(entries) { entries.map { it.pokedexId }.toSet() }
    LaunchedEffect(dexNumbers) {
        if (dexNumbers.isEmpty()) return@LaunchedEffect
        val gameMaster = GameMasterRepository.getInstance(context)
        runCatching { gameMaster.syncIfNeeded() }
        types = runCatching { gameMaster.typesByDexAndRegion(dexNumbers) }.getOrDefault(emptyMap())
    }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.catchroutes_back))
            }
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            actions()
            IconButton(onClick = onSettings) {
                Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.checklists_settings, title))
            }
        }
        content(families, types)
    }
}

