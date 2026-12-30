package com.example.pokemonalertsv2.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.net.toUri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.pokemonalertsv2.MainActivity
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.alertPreferencesDataStore
import com.example.pokemonalertsv2.events.EventsRepository
import com.example.pokemonalertsv2.events.GameEvent
import com.example.pokemonalertsv2.events.eventTypeName
import com.example.pokemonalertsv2.navigation.DEEP_LINK_SCHEME
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Per-widget event-type choice, stored with the app's other preferences as the types the
 * trainer hid, so event types that appear after the widget was set up show up by default.
 * Widgets set up before 1.26 stored the shown types instead; those are converted on first read.
 */
internal object EventsWidgetSettings {
    private fun legacyShownKey(appWidgetId: Int) = stringPreferencesKey("events_widget_types_$appWidgetId")
    private fun hiddenKey(appWidgetId: Int) = stringPreferencesKey("events_widget_hidden_$appWidgetId")

    private fun tabKey(appWidgetId: Int) = stringPreferencesKey("events_widget_tab_$appWidgetId")

    private fun decode(stored: String): Set<String> = stored.split(',').filter(String::isNotBlank).toSet()

    /** The hidden types; [knownTypes] are the types a legacy allow-list is measured against. */
    suspend fun hiddenTypes(context: Context, appWidgetId: Int, knownTypes: () -> Collection<String>): Set<String> {
        val prefs = context.alertPreferencesDataStore.data.first()
        prefs[hiddenKey(appWidgetId)]?.let { return decode(it) }
        val legacy = prefs[legacyShownKey(appWidgetId)] ?: return emptySet()
        val hidden = knownTypes().toSet() - decode(legacy)
        setHiddenTypes(context, appWidgetId, hidden)
        return hidden
    }

    suspend fun setHiddenTypes(context: Context, appWidgetId: Int, types: Set<String>) {
        context.alertPreferencesDataStore.edit { prefs ->
            prefs.remove(legacyShownKey(appWidgetId))
            prefs[hiddenKey(appWidgetId)] = types.sorted().joinToString(",")
        }
    }

    suspend fun tab(context: Context, appWidgetId: Int): EventsWidgetTab {
        val stored = context.alertPreferencesDataStore.data.first()[tabKey(appWidgetId)]
        return EventsWidgetTab.entries.firstOrNull { it.name == stored } ?: EventsWidgetTab.NOW
    }

    suspend fun setTab(context: Context, appWidgetId: Int, tab: EventsWidgetTab) {
        context.alertPreferencesDataStore.edit { it[tabKey(appWidgetId)] = tab.name }
    }

    suspend fun remove(context: Context, appWidgetId: Int) {
        context.alertPreferencesDataStore.edit { prefs ->
            prefs.remove(legacyShownKey(appWidgetId))
            prefs.remove(hiddenKey(appWidgetId))
            prefs.remove(tabKey(appWidgetId))
        }
    }
}

/** Types seen in the calendar plus the common ones, so a quiet week still offers them. */
internal fun knownEventTypes(events: List<GameEvent>): List<String> =
    (events.map { it.eventType } + COMMON_EVENT_TYPES).distinct().sortedBy(::eventTypeName)

internal val COMMON_EVENT_TYPES = listOf(
    "community-day", "pokemon-spotlight-hour", "raid-hour", "raid-day", "raid-battles",
    "max-battles", "max-mondays", "go-battle-league", "event", "season"
)

/** What one widget shows now, from the stored calendar and pages alone. */
internal suspend fun loadEventsWidgetContent(context: Context, appWidgetId: Int): EventsWidgetContent {
    val repository = EventsRepository(context)
    val events = repository.cached()
    val hidden = EventsWidgetSettings.hiddenTypes(context, appWidgetId) { knownEventTypes(events) }
    val now = System.currentTimeMillis()
    val pages = events.filter { it.hasPage && it.isRunning(now) }
        .mapNotNull { event -> repository.cachedPage(event.id)?.let { event.id to it } }
        .toMap()
    return eventsWidgetContent(events, pages, now, hidden)
}

private fun GameEvent.isRunning(nowMillis: Long): Boolean = nowMillis in startMillis until endMillis

/**
 * Home-screen widget with the next event bonus on top and two lists under it: what is on now, in
 * detail, and what is coming up. Tapping an event opens it in the app's Events tab. Everything is
 * drawn from the calendar and pages kept on disk; both are fetched when they are missing or old.
 */
class EventsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) =
        inBackground { update(context.applicationContext, appWidgetManager, appWidgetIds) }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) =
        inBackground { draw(context.applicationContext, manager, intArrayOf(appWidgetId)) }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) = inBackground {
        appWidgetIds.forEach { EventsWidgetSettings.remove(context.applicationContext, it) }
    }

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(changeIntent(context))
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_EVENT_CHANGE -> refreshInBackground(context.applicationContext)
            ACTION_SELECT_TAB -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                val tab = EventsWidgetTab.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_TAB) }
                if (id == AppWidgetManager.INVALID_APPWIDGET_ID || tab == null) return
                val appContext = context.applicationContext
                inBackground {
                    EventsWidgetSettings.setTab(appContext, id, tab)
                    draw(appContext, AppWidgetManager.getInstance(appContext), intArrayOf(id))
                }
            }
            else -> super.onReceive(context, intent)
        }
    }

    private fun refreshInBackground(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, EventsWidgetProvider::class.java))
        if (ids.isNotEmpty()) inBackground { update(context, manager, ids) }
    }

    /** Keeps the broadcast open while [block] runs. */
    private fun inBackground(block: suspend () -> Unit) {
        val pending = goAsync()
        widgetScope.launch {
            try {
                block()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_SELECT_TAB = "com.example.pokemonalertsv2.widget.ACTION_EVENTS_TAB"
        private const val ACTION_EVENT_CHANGE = "com.example.pokemonalertsv2.widget.ACTION_EVENT_CHANGE"
        private const val EXTRA_TAB = "tab"
        private const val REQUEST_OPEN_EVENTS = 41_001
        private const val REQUEST_OPEN_EVENT = 41_002
        private const val REQUEST_EVENT_CHANGE = 41_003
        private const val STALE_AFTER_MILLIS = 6 * 60 * 60 * 1000L
        private const val PAGE_STALE_AFTER_MILLIS = 24 * 60 * 60 * 1000L
        private const val FETCH_BUDGET_MILLIS = 8_000L
        private const val CHANGE_WINDOW_MILLIS = 10 * 60 * 1000L
        /** Below this width the headline needs the room of the second Pokémon. */
        private const val TWO_PICTURES_FROM_DP = 320
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Re-reads the calendar into every events widget, e.g. after the app fetched it. */
        fun refreshAll(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(ComponentName(appContext, EventsWidgetProvider::class.java))
            if (ids.isEmpty()) return
            widgetScope.launch { update(appContext, manager, ids) }
        }

        /** Redraws one widget, e.g. after its configuration changed. */
        internal suspend fun update(context: Context, appWidgetId: Int) =
            update(context, AppWidgetManager.getInstance(context), intArrayOf(appWidgetId))

        /** Draws what is stored, then again if anything newer could be fetched. */
        private suspend fun update(context: Context, manager: AppWidgetManager, ids: IntArray) {
            draw(context, manager, ids)
            val fetched = withTimeoutOrNull(FETCH_BUDGET_MILLIS) { fetchStale(context) } ?: true
            if (fetched) draw(context, manager, ids)
            scheduleNextChange(context)
        }

        /** Fetches an old calendar and the old pages of running events; true when there was something to fetch. */
        private suspend fun fetchStale(context: Context): Boolean = coroutineScope {
            val repository = EventsRepository(context)
            val calendar = repository.isStale(STALE_AFTER_MILLIS)
            if (calendar) runCatching { repository.refresh(notifyWidgets = false) }
            val now = System.currentTimeMillis()
            val pages = repository.cached().filter {
                it.hasPage && it.isRunning(now) && repository.isPageStale(it.id, PAGE_STALE_AFTER_MILLIS)
            }
            pages.map { async { repository.page(it.id) } }.awaitAll()
            calendar || pages.isNotEmpty()
        }

        /** Hour-long events would otherwise show up to half an hour late. Does not wake the phone. */
        private suspend fun scheduleNextChange(context: Context) {
            val at = nextEventChange(EventsRepository(context).cached(), System.currentTimeMillis()) ?: return
            context.getSystemService(AlarmManager::class.java)
                ?.setWindow(AlarmManager.RTC, at, CHANGE_WINDOW_MILLIS, changeIntent(context))
        }

        private fun changeIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_EVENT_CHANGE,
            Intent(context, EventsWidgetProvider::class.java).setAction(ACTION_EVENT_CHANGE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        private suspend fun draw(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val palette = fixedWidgetPalette(context)
            ids.forEach { id -> manager.updateAppWidget(id, buildViews(context, manager, id, palette)) }
            // From Android 12 the rows go out with the widget. Newer versions answer this call by sending
            // the previous header again, so the selected tab would stay behind.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) manager.notifyAppWidgetViewDataChanged(ids, R.id.events_list)
        }

        internal fun eventDeepLink(eventId: String): Uri =
            Uri.parse("$DEEP_LINK_SCHEME://event/${Uri.encode(eventId)}")

        private suspend fun buildViews(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int,
            palette: WidgetThemePalette?
        ): RemoteViews {
            val content = loadEventsWidgetContent(context, appWidgetId)
            val views = RemoteViews(context.packageName, R.layout.widget_events)
            palette?.let(views::applyEventsWidgetPalette)
            bindHero(context, views, content.hero, manager.getAppWidgetOptions(appWidgetId))
            val tab = content.tab(EventsWidgetSettings.tab(context, appWidgetId))
            bindTab(context, views, appWidgetId, EventsWidgetTab.NOW, tab, palette,
                context.getString(R.string.widget_events_tab_now, content.running.size))
            bindTab(context, views, appWidgetId, EventsWidgetTab.UPCOMING, tab, palette,
                context.getString(R.string.widget_events_tab_upcoming))

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val list = loadEventsWidgetList(context, content.rows(tab), palette)
                val items = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
                list.rows.forEach { items.addItem(it.stableId, list.views(it)) }
                views.setRemoteAdapter(R.id.events_list, items.build())
            } else {
                val serviceIntent = Intent(context, EventsWidgetService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    // A distinct data Uri per widget, or the system hands every widget the same factory.
                    data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
                }
                views.setRemoteAdapter(R.id.events_list, serviceIntent)
            }
            views.setEmptyView(R.id.events_list, R.id.events_empty)
            views.setOnClickPendingIntent(R.id.events_empty, openIntent(context, REQUEST_OPEN_EVENTS, Uri.parse("$DEEP_LINK_SCHEME://events")))

            // Rows fill in the event's link; the template must be mutable for that.
            val template = PendingIntent.getActivity(
                context,
                REQUEST_OPEN_EVENT,
                Intent(Intent.ACTION_VIEW, null, context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            views.setPendingIntentTemplate(R.id.events_list, template)
            return views
        }

        private fun openIntent(context: Context, requestCode: Int, link: Uri): PendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            Intent(Intent.ACTION_VIEW, link, context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        private suspend fun bindHero(context: Context, views: RemoteViews, hero: EventsWidgetHero?, options: Bundle) {
            views.setViewVisibility(R.id.events_hero, if (hero == null) View.GONE else View.VISIBLE)
            if (hero == null) return
            views.setTextViewText(R.id.events_hero_time, hero.time)
            views.setTextViewText(R.id.events_hero_headline, hero.headline)
            views.setTextViewText(R.id.events_hero_name, hero.name)
            views.setViewVisibility(R.id.events_hero_name, if (hero.name == null) View.GONE else View.VISIBLE)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val pictures = hero.event.featured.mapNotNull { it.image }.take(if (width >= TWO_PICTURES_FROM_DP) 2 else 1)
            listOf(R.id.events_hero_image, R.id.events_hero_image_2).forEachIndexed { index, viewId ->
                views.setImage(viewId, pictures.getOrNull(index)?.let { loadWidgetPokemon(context, it, HERO_IMAGE_DP) })
            }
            views.setOnClickPendingIntent(R.id.events_hero, openIntent(context, REQUEST_OPEN_EVENTS, eventDeepLink(hero.event.id)))
        }

        private fun bindTab(
            context: Context,
            views: RemoteViews,
            appWidgetId: Int,
            tab: EventsWidgetTab,
            selected: EventsWidgetTab,
            palette: WidgetThemePalette?,
            label: String
        ) {
            val (button, text, line) = when (tab) {
                EventsWidgetTab.NOW -> Triple(R.id.events_tab_now, R.id.events_tab_now_text, R.id.events_tab_now_line)
                EventsWidgetTab.UPCOMING -> Triple(R.id.events_tab_next, R.id.events_tab_next_text, R.id.events_tab_next_line)
            }
            val on = tab == selected
            views.setTextViewText(text, label)
            views.setContentDescription(button, if (on) context.getString(R.string.widget_events_tab_selected_cd, label) else label)
            views.setViewVisibility(line, if (on) View.VISIBLE else View.INVISIBLE)
            when {
                palette != null -> views.setTextColor(text, if (on) palette.primary else palette.onSurfaceVariant)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    views.setColor(text, "setTextColor", if (on) R.color.widget_primary else R.color.widget_on_surface_variant)
            }
            views.setOnClickPendingIntent(
                button,
                PendingIntent.getBroadcast(
                    context,
                    appWidgetId,
                    // The action's data keeps the two tabs' intents apart.
                    Intent(context, EventsWidgetProvider::class.java).setAction(ACTION_SELECT_TAB)
                        .setData("$DEEP_LINK_SCHEME://events-widget/$appWidgetId/${tab.name}".toUri())
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        .putExtra(EXTRA_TAB, tab.name),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }

        private const val HERO_IMAGE_DP = 56
    }
}

/**
 * Shows [bitmap], or hides the view when there is none. Sent as an icon of its own: the bitmaps a
 * list's rows share through setImageViewBitmap came out on the wrong rows (seen on Android 16).
 */
internal fun RemoteViews.setImage(viewId: Int, bitmap: Bitmap?) {
    setViewVisibility(viewId, if (bitmap == null) View.GONE else View.VISIBLE)
    if (bitmap != null) setImageViewIcon(viewId, Icon.createWithBitmap(bitmap))
}
