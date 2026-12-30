package com.example.pokemonalertsv2.ui.alerts

import com.example.pokemonalertsv2.util.AppText
import androidx.compose.foundation.layout.widthIn
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.ui.components.AnimatedRefreshIcon
import com.example.pokemonalertsv2.ui.components.SegmentedChoice
import com.example.pokemonalertsv2.ui.components.SpringSegmentedRow
import com.example.pokemonalertsv2.ui.motion.appCrossfade
import com.example.pokemonalertsv2.ui.motion.appCut
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * The views that share the Alerts tab. [INSIGHTS] is not a segment of the switch: it opens from
 * a button on the history screen and has its own back arrow.
 */
enum class AlertsSection(private val labelRes: Int) {
    LIVE(R.string.alerts_live),
    HISTORY(R.string.alerts_history),
    INSIGHTS(R.string.alerts_insights);

    /** Read on every access, so a language switch shows at once. */
    val label: String get() = AppText.get(labelRes)
}

/** The two sections the Live | History switch offers, in display order. */
private val SWITCH_SECTIONS = listOf(AlertsSection.LIVE, AlertsSection.HISTORY)

/**
 * The Alerts tab: live feed and history behind one segmented switch, with spawn insights one
 * tap further inside history.
 *
 * One header row carries the switch, a single refresh that acts on whichever section is
 * showing, and the gear that opens Settings.
 */
@Composable
fun AlertsTab(
    section: AlertsSection,
    onSectionChange: (AlertsSection) -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    live: @Composable () -> Unit,
    history: @Composable () -> Unit,
    insights: @Composable () -> Unit,
    /** Takes the header's width while insights is showing: its title, or the species it is about. */
    insightsTitle: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    /** Where Back leaves insights for. History, unless insights was opened from somewhere else. */
    onInsightsBack: () -> Unit = { onSectionChange(AlertsSection.HISTORY) }
) {
    BackHandler(enabled = section == AlertsSection.INSIGHTS) { onInsightsBack() }
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (section == AlertsSection.INSIGHTS) {
                IconButton(onClick = onInsightsBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.alerts_back_to_history))
                }
                insightsTitle()
            } else {
                // Capped, so on a tablet the switch stays a switch rather than two buttons
                // half a screen wide; the actions still sit at the far end.
                Box(modifier = Modifier.weight(1f)) {
                SpringSegmentedRow(
                    selectedIndex = SWITCH_SECTIONS.indexOf(section),
                    segmentCount = SWITCH_SECTIONS.size,
                    modifier = Modifier.widthIn(max = SegmentedSwitchMaxWidth)
                ) {
                    SWITCH_SECTIONS.forEach { entry ->
                        SegmentedChoice(
                            label = entry.label,
                            selected = entry == section,
                            transparent = true,
                            modifier = Modifier.weight(1f),
                            onClick = { onSectionChange(entry) }
                        )
                    }
                }
                }
                IconButton(
                    onClick = onRefresh,
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    AnimatedRefreshIcon(
                        refreshing = refreshing,
                        contentDescription = stringResource(id = R.string.refresh_alerts)
                    )
                }
            }
            IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("open_settings")) {
                Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.events_settings))
            }
        }
        // Opened from Tools, the section changes while this tab is still out of sight: the tab
        // then fades in on its new section instead of showing the feed first.
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        AnimatedContent(
            targetState = section,
            transitionSpec = { if (lifecycle.currentState == Lifecycle.State.RESUMED) appCrossfade() else appCut() },
            label = "alerts_section"
        ) { shown ->
            Box(modifier = Modifier.fillMaxSize()) {
                when (shown) {
                    AlertsSection.LIVE -> live()
                    AlertsSection.HISTORY -> history()
                    AlertsSection.INSIGHTS -> insights()
                }
            }
        }
    }
}

/** Widest the Live / History switch grows; past this its labels float in empty pills. */
private val SegmentedSwitchMaxWidth = 480.dp
