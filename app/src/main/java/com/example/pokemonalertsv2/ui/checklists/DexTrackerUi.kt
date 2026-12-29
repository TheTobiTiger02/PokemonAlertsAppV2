package com.example.pokemonalertsv2.ui.checklists

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pokemonalertsv2.data.dextracker.DexTrackerCollection
import com.example.pokemonalertsv2.data.dextracker.DexTrackerEntry
import com.example.pokemonalertsv2.data.dextracker.DexTrackerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/** One Dex Tracker collection with its entries. */
internal data class DexTrackerList(val collection: DexTrackerCollection, val entries: List<DexTrackerEntry>)

/** Dex Tracker as a source of lists: null when this build or phone cannot use it. */
internal class DexTrackerSource(
    val connected: Boolean,
    val busy: Boolean,
    /** Some lists have not been read yet, so [lists] is not the whole picture. */
    val loading: Boolean,
    val lists: List<DexTrackerList>,
    val connect: () -> Unit,
    val disconnect: () -> Unit
)

/** The signed-in account's open collections, kept up to date while the Checklists tab shows. */
@Composable
internal fun rememberDexTrackerSource(onMessage: (String) -> Unit): DexTrackerSource? {
    if (!DexTrackerRepository.isConfigured) return null
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context) { DexTrackerRepository.getInstance(context) }
    if (!repository.available) return null
    val uid by repository.uid.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    val user = uid
    var loading = false
    val lists = if (user == null) emptyList() else {
        val collections by remember(user) {
            repository.collections(user).settled { onMessage(it.message ?: "Dex Tracker could not be read") }
        }.collectAsStateWithLifecycle(initialValue = null)
        if (collections == null) loading = true
        collections.orEmpty().filterNot { it.archived }.mapNotNull { collection ->
            key(collection.id) {
                val entries by remember(user, collection.id) {
                    repository.entries(user, collection.id).settled { }
                }.collectAsStateWithLifecycle(initialValue = null)
                if (entries == null) loading = true
                entries?.let { DexTrackerList(collection, it) }
            }
        }
    }
    return DexTrackerSource(
        connected = user != null,
        busy = busy,
        loading = loading,
        lists = lists,
        connect = {
            if (!busy) {
                busy = true
                scope.launch {
                    try {
                        repository.signIn(context.findActivity() ?: context)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        onMessage(error.message ?: error.javaClass.simpleName)
                    } finally {
                        busy = false
                    }
                }
            }
        },
        disconnect = { scope.launch { repository.signOut(context) } }
    )
}

/** Keeps the last list when reading fails; a list that never came counts as empty, not as loading. */
private fun <T> Flow<List<T>>.settled(onError: suspend (Throwable) -> Unit): Flow<List<T>?> = flow {
    var seen = false
    emitAll(onEach { seen = true }.catch { error ->
        onError(error)
        if (!seen) emit(emptyList())
    })
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
