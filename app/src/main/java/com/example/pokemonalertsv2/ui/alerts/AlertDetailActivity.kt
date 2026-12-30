package com.example.pokemonalertsv2.ui.alerts

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.pokemonalertsv2.MainActivity
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.AffectedAlert
import com.example.pokemonalertsv2.data.HundoCP
import com.example.pokemonalertsv2.data.PokemonAlert
import com.example.pokemonalertsv2.data.PokemonMoves
import com.example.pokemonalertsv2.data.PokemonReward
import com.example.pokemonalertsv2.data.PvpRanking
import com.example.pokemonalertsv2.data.PokemonAlertsRepository
import com.example.pokemonalertsv2.ui.counters.RaidCountersActions
import com.example.pokemonalertsv2.ui.counters.RaidCountersViewModel
import com.example.pokemonalertsv2.ui.theme.AppThemeMode
import com.example.pokemonalertsv2.ui.theme.PokemonAlertsV2Theme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }

class AlertDetailActivity : ComponentActivity() {
    private val repository by lazy { PokemonAlertsRepository.create(applicationContext) }
    private var openCountersOnLaunch: Boolean by mutableStateOf(false)
    private var preferPersonalTeamOnLaunch: Boolean by mutableStateOf(false)
    private var currentAlert: PokemonAlert? by mutableStateOf(null)
    private var isInPipMode by mutableStateOf(false)

    /**
     * The detail screen is built from Intent extras and has no ViewModel of its own, but
     * the counters card is async and option-driven, so it needs one to survive rotation.
     */
    private val countersViewModel: RaidCountersViewModel by viewModels()
    private var canEnterPictureInPicture: Boolean = false
    private var openedFromRow = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        currentAlert = intent?.toPokemonAlert() ?: run {
            finish()
            return
        }
        openCountersOnLaunch = intent?.getBooleanExtra(EXTRA_OPEN_COUNTERS, false) == true
        preferPersonalTeamOnLaunch =
            intent?.getBooleanExtra(EXTRA_PREFER_PERSONAL_TEAM, false) == true
        onBackPressedDispatcher.addCallback(this) { navigateBack() }
        val pictureTravel = currentAlert?.takeIf { savedInstanceState == null }?.let(AlertPictureTravel::arrive)
        openedFromRow = pictureTravel != null
        if (openedFromRow) fadeOverList(opening = true)
        syncPictureInPictureState()
        canEnterPictureInPicture =
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        setContent {
            val darkTheme = com.example.pokemonalertsv2.ui.theme.rememberAppDarkTheme()
            PokemonAlertsV2Theme(darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground
                ) {
                    currentAlert?.let { alert ->
                        val inPip = isInPipMode || isInPictureInPictureMode
                        val countersState by countersViewModel.uiState
                            .collectAsStateWithLifecycle()
                        val countersActions = remember(countersViewModel) {
                            RaidCountersActions(
                                onOptionsChanged = countersViewModel::onOptionsChanged,
                                onBossMovesetChanged = countersViewModel::onBossMovesetChanged,
                                onPersonalMovesModeChanged = countersViewModel::onPersonalMovesModeChanged,
                                onSaveAsDefault = countersViewModel::onSaveAsDefault,
                                onActiveMegaChanged = countersViewModel::onActiveMegaChanged,
                                onSourceChanged = countersViewModel::onSourceChanged,
                                onOwnedOnlyChanged = countersViewModel::onOwnedOnlyChanged,
                                onRetry = countersViewModel::onRetry
                            )
                        }
                        // Never start a fetch for a window the user cannot read.
                        LaunchedEffect(alert.uniqueId, inPip, preferPersonalTeamOnLaunch) {
                            if (!inPip) {
                                countersViewModel.onAlertShown(
                                    alert,
                                    preferPersonalTeam = preferPersonalTeamOnLaunch
                                )
                            }
                        }

                        AlertDetailScreen(
                            alert = alert,
                            onBack = { onBackPressedDispatcher.onBackPressed() },
                            isInPictureInPicture = inPip,
                            onEnterPictureInPicture = if (canEnterPictureInPicture) {
                                { enterImagePictureInPicture() }
                            } else {
                                null
                            },
                            raidCountersState = countersState,
                            raidCountersActions = countersActions,
                            startOnCounters = openCountersOnLaunch,
                            pictureTravel = pictureTravel
                        )
                    }
                }
            }
        }
        // Auto-enter PiP if a caller explicitly requests it.
        if (intent?.getBooleanExtra(EXTRA_LAUNCH_PIP, false) == true && canEnterPictureInPicture) {
            window.decorView.post { enterImagePictureInPicture() }
        }
    }

    override fun onStart() {
        super.onStart()
        syncPictureInPictureState()
    }

    override fun onResume() {
        super.onResume()
        syncPictureInPictureState()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        currentAlert = intent.toPokemonAlert() ?: currentAlert
        openCountersOnLaunch = intent.getBooleanExtra(EXTRA_OPEN_COUNTERS, false)
        preferPersonalTeamOnLaunch = intent.getBooleanExtra(EXTRA_PREFER_PERSONAL_TEAM, false)
        syncPictureInPictureState()
        // Auto-enter PiP if a caller explicitly requests it.
        if (intent.getBooleanExtra(EXTRA_LAUNCH_PIP, false) && canEnterPictureInPicture) {
            window.decorView.post { enterImagePictureInPicture() }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }

    private fun enterImagePictureInPicture() {
        if (!canEnterPictureInPicture || isInPictureInPictureMode) return

        val sourceRect = Rect()
        window.decorView.getGlobalVisibleRect(sourceRect)
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setSourceRectHint(sourceRect)
            .build()
        enterPictureInPictureMode(params)
    }

    private fun syncPictureInPictureState() {
        isInPipMode = isInPictureInPictureMode
    }

    /**
     * Fades this page over the list instead of sliding it in, so the Pokémon that travels between
     * them stays where it was until it moves.
     */
    private fun fadeOverList(opening: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.detail_fade_in, R.anim.detail_hold)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.detail_hold, R.anim.detail_fade_out)
        } else {
            @Suppress("DEPRECATION")
            if (opening) overridePendingTransition(R.anim.detail_fade_in, R.anim.detail_hold)
            else overridePendingTransition(R.anim.detail_hold, R.anim.detail_fade_out)
        }
    }

    override fun finish() {
        super.finish()
        if (openedFromRow) fadeOverList(opening = false)
    }

    private fun navigateBack() {
        if (intent.getBooleanExtra(EXTRA_RETURN_TO_ALERTS, false)) {
            startActivity(MainActivity.createAlertsIntent(this))
        }
        finish()
    }

    private fun Intent.toPokemonAlert(): PokemonAlert? {
        val id = getIntExtra(EXTRA_ALERT_ID, -1).takeIf { it >= 0 }
        val name = getStringExtra(EXTRA_ALERT_NAME) ?: return null
        val description = getStringExtra(EXTRA_ALERT_DESCRIPTION) ?: ""
        val imageUrl = getStringExtra(EXTRA_ALERT_IMAGE_URL)
        val thumbnailUrl = getStringExtra(EXTRA_ALERT_THUMBNAIL_URL)
        val latitude = getDoubleExtra(EXTRA_ALERT_LATITUDE, 0.0).takeIf { hasExtra(EXTRA_ALERT_LATITUDE) }
        val longitude = getDoubleExtra(EXTRA_ALERT_LONGITUDE, 0.0).takeIf { hasExtra(EXTRA_ALERT_LONGITUDE) }
        val endTime = getStringExtra(EXTRA_ALERT_END_TIME) ?: ""
        val typeJson = getStringExtra(EXTRA_ALERT_TYPE)
        val type = typeJson?.let {
            runCatching { json.decodeFromString<List<String>>(it) }.getOrNull()
        }

        // New structured fields
        val pokemon = getStringExtra(EXTRA_POKEMON)
        val pokemonForm = getStringExtra(EXTRA_POKEMON_FORM)
        val pokedexId = getIntExtra(EXTRA_POKEDEX_ID, -1).takeIf { it >= 0 }
        val iv = getStringExtra(EXTRA_IV)
        val ivAttack = getIntExtra(EXTRA_IV_ATTACK, -1).takeIf { it >= 0 }
        val ivDefense = getIntExtra(EXTRA_IV_DEFENSE, -1).takeIf { it >= 0 }
        val ivStamina = getIntExtra(EXTRA_IV_STAMINA, -1).takeIf { it >= 0 }
        val gender = getStringExtra(EXTRA_GENDER)
        val isShiny = getBooleanExtra(EXTRA_IS_SHINY, false).takeIf { hasExtra(EXTRA_IS_SHINY) }
        val cp = getIntExtra(EXTRA_CP, -1).takeIf { it >= 0 }
        val level = getDoubleExtra(EXTRA_LEVEL, -1.0).takeIf { it >= 0 }
        val isWeatherBoosted = getBooleanExtra(EXTRA_IS_WEATHER_BOOSTED, false).takeIf { hasExtra(EXTRA_IS_WEATHER_BOOSTED) }
        val currentWeather = getStringExtra(EXTRA_CURRENT_WEATHER)
        val currentWeatherConfirmed = getBooleanExtra(EXTRA_CURRENT_WEATHER_CONFIRMED, false)
            .takeIf { hasExtra(EXTRA_CURRENT_WEATHER_CONFIRMED) }
        val pokemonLocation = getStringExtra(EXTRA_POKEMON_LOCATION)
        val gym = getStringExtra(EXTRA_GYM)
        val pokestop = getStringExtra(EXTRA_POKESTOP)
        val movesFast = getStringExtra(EXTRA_MOVES_FAST)
        val movesCharged = getStringExtra(EXTRA_MOVES_CHARGED)
        val moves = if (movesFast != null || movesCharged != null) {
            PokemonMoves(fast = movesFast, charged = movesCharged)
        } else null
        val hundoCPL20 = getIntExtra(EXTRA_HUNDO_CP_L20, -1).takeIf { it >= 0 }
        val hundoCPL25 = getIntExtra(EXTRA_HUNDO_CP_L25, -1).takeIf { it >= 0 }
        val hundoCP = if (hundoCPL20 != null || hundoCPL25 != null) {
            HundoCP(level20 = hundoCPL20, level25 = hundoCPL25)
        } else null
        val gruntType = getStringExtra(EXTRA_GRUNT_TYPE)
        val questTask = getStringExtra(EXTRA_QUEST_TASK)
        val questReward = getStringExtra(EXTRA_QUEST_REWARD)
        val requiresAR = getBooleanExtra(EXTRA_REQUIRES_AR, false).takeIf { hasExtra(EXTRA_REQUIRES_AR) }
        val createdAt = getStringExtra(EXTRA_CREATED_AT)
        
        // Weather change fields
        val newCp = getIntExtra(EXTRA_NEW_CP, -1).takeIf { it >= 0 }
        val newIv = getStringExtra(EXTRA_NEW_IV)
        val weatherFrom = getStringExtra(EXTRA_WEATHER_FROM)
        val weatherTo = getStringExtra(EXTRA_WEATHER_TO)
        val affectedAlerts = getStringExtra(EXTRA_AFFECTED_ALERTS)?.let {
            runCatching { json.decodeFromString<List<AffectedAlert>>(it) }.getOrNull()
        }.orEmpty()
        val oldSpecies = getStringExtra(EXTRA_OLD_SPECIES)
        val oldIv = getStringExtra(EXTRA_OLD_IV)
        val oldCp = getIntExtra(EXTRA_OLD_CP, -1).takeIf { it >= 0 }
        val newSpecies = getStringExtra(EXTRA_NEW_SPECIES)
        val area = getStringExtra(EXTRA_AREA)
        val invalidatedAt = getStringExtra(EXTRA_INVALIDATED_AT)
        val invalidationReason = getStringExtra(EXTRA_INVALIDATION_REASON)
        val invalidatedByAlertId = getIntExtra(EXTRA_INVALIDATED_BY_ALERT_ID, -1)
            .takeIf { it >= 0 }

        // PvP Rankings (serialized as JSON)
        val pvpRankingsJson = getStringExtra(EXTRA_PVP_RANKINGS)
        val pvpRankings = pvpRankingsJson?.let {
            runCatching { json.decodeFromString<List<PvpRanking>>(it) }.getOrNull()
        }

        // Pokemon Rewards (serialized as JSON)
        val pokemonRewardsJson = getStringExtra(EXTRA_POKEMON_REWARDS)
        val pokemonRewards = pokemonRewardsJson?.let {
            runCatching { json.decodeFromString<List<PokemonReward>>(it) }.getOrNull()
        }

        return PokemonAlert(
            id = id,
            name = name,
            description = description,
            imageUrl = imageUrl,
            longitude = longitude,
            latitude = latitude,
            endTime = endTime,
            type = type,
            thumbnailUrl = thumbnailUrl,
            pokemon = pokemon,
            pokemonForm = pokemonForm,
            pokedexId = pokedexId,
            expiryVerified = getBooleanExtra(EXTRA_EXPIRY_VERIFIED, true).takeIf { hasExtra(EXTRA_EXPIRY_VERIFIED) },
            raidLevel = getIntExtra(EXTRA_RAID_LEVEL, -1).takeIf { it >= 0 },
            breadMode = getIntExtra(EXTRA_BREAD_MODE, -1).takeIf { it >= 0 },
            iv = iv,
            ivAttack = ivAttack,
            ivDefense = ivDefense,
            ivStamina = ivStamina,
            gender = gender,
            isShiny = isShiny,
            cp = cp,
            level = level,
            isWeatherBoosted = isWeatherBoosted,
            currentWeather = currentWeather,
            currentWeatherConfirmed = currentWeatherConfirmed,
            pokemonLocation = pokemonLocation,
            gym = gym,
            pokestop = pokestop,
            moves = moves,
            hundoCP = hundoCP,
            pvpRankings = pvpRankings,
            gruntType = gruntType,
            questTask = questTask,
            questReward = questReward,
            requiresAR = requiresAR,
            pokemonRewards = pokemonRewards,
            createdAt = createdAt,
            newCp = newCp,
            newIv = newIv,
            weatherFrom = weatherFrom,
            weatherTo = weatherTo,
            affectedAlerts = affectedAlerts,
            oldSpecies = oldSpecies,
            oldIv = oldIv,
            oldCp = oldCp,
            newSpecies = newSpecies,
            area = area,
            invalidatedAt = invalidatedAt,
            invalidationReason = invalidationReason,
            invalidatedByAlertId = invalidatedByAlertId
        )
    }

    companion object {
        private const val EXTRA_ALERT_NAME = "extra_alert_name"
        private const val EXTRA_ALERT_ID = "extra_alert_id"
        private const val EXTRA_ALERT_DESCRIPTION = "extra_alert_description"
        private const val EXTRA_ALERT_IMAGE_URL = "extra_alert_image"
        private const val EXTRA_ALERT_LATITUDE = "extra_alert_latitude"
        private const val EXTRA_ALERT_LONGITUDE = "extra_alert_longitude"
        private const val EXTRA_ALERT_END_TIME = "extra_alert_end_time"
        private const val EXTRA_ALERT_TYPE = "extra_alert_type"
        private const val EXTRA_ALERT_THUMBNAIL_URL = "extra_alert_thumbnail"
        
        // New structured field extras
        private const val EXTRA_POKEMON = "extra_pokemon"
        private const val EXTRA_POKEMON_FORM = "extra_pokemon_form"
        private const val EXTRA_POKEDEX_ID = "extra_pokedex_id"
        private const val EXTRA_EXPIRY_VERIFIED = "extra_expiry_verified"
        private const val EXTRA_RAID_LEVEL = "extra_raid_level"
        private const val EXTRA_BREAD_MODE = "extra_bread_mode"
        private const val EXTRA_IV = "extra_iv"
        private const val EXTRA_IV_ATTACK = "extra_iv_attack"
        private const val EXTRA_IV_DEFENSE = "extra_iv_defense"
        private const val EXTRA_IV_STAMINA = "extra_iv_stamina"
        private const val EXTRA_GENDER = "extra_gender"
        private const val EXTRA_IS_SHINY = "extra_is_shiny"
        private const val EXTRA_CP = "extra_cp"
        private const val EXTRA_LEVEL = "extra_level"
        private const val EXTRA_IS_WEATHER_BOOSTED = "extra_is_weather_boosted"
        private const val EXTRA_CURRENT_WEATHER = "extra_current_weather"
        private const val EXTRA_CURRENT_WEATHER_CONFIRMED = "extra_current_weather_confirmed"
        private const val EXTRA_POKEMON_LOCATION = "extra_pokemon_location"
        private const val EXTRA_GYM = "extra_gym"
        private const val EXTRA_POKESTOP = "extra_pokestop"
        private const val EXTRA_MOVES_FAST = "extra_moves_fast"
        private const val EXTRA_MOVES_CHARGED = "extra_moves_charged"
        private const val EXTRA_HUNDO_CP_L20 = "extra_hundo_cp_l20"
        private const val EXTRA_HUNDO_CP_L25 = "extra_hundo_cp_l25"
        private const val EXTRA_GRUNT_TYPE = "extra_grunt_type"
        private const val EXTRA_QUEST_TASK = "extra_quest_task"
        private const val EXTRA_QUEST_REWARD = "extra_quest_reward"
        private const val EXTRA_REQUIRES_AR = "extra_requires_ar"
        private const val EXTRA_CREATED_AT = "extra_created_at"
        private const val EXTRA_PVP_RANKINGS = "extra_pvp_rankings"
        private const val EXTRA_POKEMON_REWARDS = "extra_pokemon_rewards"
        private const val EXTRA_NEW_CP = "extra_new_cp"
        private const val EXTRA_NEW_IV = "extra_new_iv"
        private const val EXTRA_WEATHER_FROM = "extra_weather_from"
        private const val EXTRA_WEATHER_TO = "extra_weather_to"
        private const val EXTRA_AFFECTED_ALERTS = "extra_affected_alerts"
        private const val EXTRA_OLD_SPECIES = "extra_old_species"
        private const val EXTRA_OLD_IV = "extra_old_iv"
        private const val EXTRA_OLD_CP = "extra_old_cp"
        private const val EXTRA_NEW_SPECIES = "extra_new_species"
        private const val EXTRA_AREA = "extra_area"
        private const val EXTRA_INVALIDATED_AT = "extra_invalidated_at"
        private const val EXTRA_INVALIDATION_REASON = "extra_invalidation_reason"
        private const val EXTRA_INVALIDATED_BY_ALERT_ID = "extra_invalidated_by_alert_id"
        private const val EXTRA_RETURN_TO_ALERTS = "extra_return_to_alerts"
        const val EXTRA_LAUNCH_PIP = "extra_launch_pip"

        /**
         * Opens the counters screen immediately instead of the detail page. Used by the
         * raid watch notification, where the user already knows what the boss is and wants
         * to know what to bring.
         */
        const val EXTRA_OPEN_COUNTERS = "extra_open_counters"
        const val EXTRA_PREFER_PERSONAL_TEAM = "extra_prefer_personal_team"

        fun createIntent(
            context: Context,
            alert: PokemonAlert,
            returnToAlerts: Boolean = false
        ): Intent {
            return Intent(context, AlertDetailActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_RETURN_TO_ALERTS, returnToAlerts)
                alert.id?.let { putExtra(EXTRA_ALERT_ID, it) }
                putExtra(EXTRA_ALERT_NAME, alert.name)
                putExtra(EXTRA_ALERT_DESCRIPTION, alert.description)
                putExtra(EXTRA_ALERT_IMAGE_URL, alert.imageUrl)
                alert.latitude?.let { putExtra(EXTRA_ALERT_LATITUDE, it) }
                alert.longitude?.let { putExtra(EXTRA_ALERT_LONGITUDE, it) }
                putExtra(EXTRA_ALERT_END_TIME, alert.endTime)
                alert.type?.let { types ->
                    if (types.isNotEmpty()) {
                        putExtra(EXTRA_ALERT_TYPE, Json.encodeToString(types))
                    }
                }
                putExtra(EXTRA_ALERT_THUMBNAIL_URL, alert.thumbnailUrl)
                
                // New structured fields
                putExtra(EXTRA_POKEMON, alert.pokemon)
                putExtra(EXTRA_POKEMON_FORM, alert.pokemonForm)
                alert.pokedexId?.let { putExtra(EXTRA_POKEDEX_ID, it) }
                alert.expiryVerified?.let { putExtra(EXTRA_EXPIRY_VERIFIED, it) }
                alert.raidLevel?.let { putExtra(EXTRA_RAID_LEVEL, it) }
                alert.breadMode?.let { putExtra(EXTRA_BREAD_MODE, it) }
                putExtra(EXTRA_IV, alert.iv)
                alert.ivAttack?.let { putExtra(EXTRA_IV_ATTACK, it) }
                alert.ivDefense?.let { putExtra(EXTRA_IV_DEFENSE, it) }
                alert.ivStamina?.let { putExtra(EXTRA_IV_STAMINA, it) }
                putExtra(EXTRA_GENDER, alert.gender)
                alert.isShiny?.let { putExtra(EXTRA_IS_SHINY, it) }
                alert.cp?.let { putExtra(EXTRA_CP, it) }
                alert.level?.let { putExtra(EXTRA_LEVEL, it) }
                alert.isWeatherBoosted?.let { putExtra(EXTRA_IS_WEATHER_BOOSTED, it) }
                putExtra(EXTRA_CURRENT_WEATHER, alert.currentWeather)
                alert.currentWeatherConfirmed?.let {
                    putExtra(EXTRA_CURRENT_WEATHER_CONFIRMED, it)
                }
                putExtra(EXTRA_POKEMON_LOCATION, alert.pokemonLocation)
                putExtra(EXTRA_GYM, alert.gym)
                putExtra(EXTRA_POKESTOP, alert.pokestop)
                putExtra(EXTRA_MOVES_FAST, alert.moves?.fast)
                putExtra(EXTRA_MOVES_CHARGED, alert.moves?.charged)
                alert.hundoCP?.level20?.let { putExtra(EXTRA_HUNDO_CP_L20, it) }
                alert.hundoCP?.level25?.let { putExtra(EXTRA_HUNDO_CP_L25, it) }
                putExtra(EXTRA_GRUNT_TYPE, alert.gruntType)
                putExtra(EXTRA_QUEST_TASK, alert.questTask)
                putExtra(EXTRA_QUEST_REWARD, alert.questReward)
                alert.requiresAR?.let { putExtra(EXTRA_REQUIRES_AR, it) }
                putExtra(EXTRA_CREATED_AT, alert.createdAt)
                alert.newCp?.let { putExtra(EXTRA_NEW_CP, it) }
                putExtra(EXTRA_NEW_IV, alert.newIv)
                putExtra(EXTRA_WEATHER_FROM, alert.weatherFrom)
                putExtra(EXTRA_WEATHER_TO, alert.weatherTo)
                if (alert.affectedAlerts.isNotEmpty()) {
                    putExtra(EXTRA_AFFECTED_ALERTS, Json.encodeToString(alert.affectedAlerts))
                }
                putExtra(EXTRA_OLD_SPECIES, alert.oldSpecies)
                putExtra(EXTRA_OLD_IV, alert.oldIv)
                alert.oldCp?.let { putExtra(EXTRA_OLD_CP, it) }
                putExtra(EXTRA_NEW_SPECIES, alert.newSpecies)
                putExtra(EXTRA_AREA, alert.area)
                putExtra(EXTRA_INVALIDATED_AT, alert.invalidatedAt)
                putExtra(EXTRA_INVALIDATION_REASON, alert.invalidationReason)
                alert.invalidatedByAlertId?.let {
                    putExtra(EXTRA_INVALIDATED_BY_ALERT_ID, it)
                }
                alert.pvpRankings?.let { rankings ->
                    if (rankings.isNotEmpty()) {
                        putExtra(EXTRA_PVP_RANKINGS, Json.encodeToString(rankings))
                    }
                }
                alert.pokemonRewards?.let { rewards ->
                    if (rewards.isNotEmpty()) {
                        putExtra(EXTRA_POKEMON_REWARDS, Json.encodeToString(rewards))
                    }
                }
            }
        }
    }
}
