package com.example.pokemonalertsv2.ui.components

import com.example.pokemonalertsv2.ui.motion.AppMotion
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Keeps [content] composed while it is off screen, instead of disposing and rebuilding it.
 *
 * Built for the map tab: composing it costs three frames of 150 ms or more on a phone, every
 * time the tab is opened. While [visible] is false the content is not placed, so it neither
 * draws nor takes touches, and it sees a lifecycle held at CREATED - so everything that
 * follows the lifecycle (the map view's start/stop, location tracking, refresh loops) stops
 * exactly as if the app had gone to the background.
 *
 * Switching fades the two over each other: what leaves stays placed until it has faded out, so
 * there is never an empty screen between them. Its lifecycle drops at once, and it takes no
 * touches while it fades.
 */
@Composable
fun KeepAlive(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val parent = LocalLifecycleOwner.current
    val owner = remember(parent) { CappedLifecycleOwner(parent) }
    SideEffect { owner.setCap(if (visible) Lifecycle.State.RESUMED else Lifecycle.State.CREATED) }
    DisposableEffect(parent, owner) {
        val observer = LifecycleEventObserver { _, _ -> owner.sync() }
        parent.lifecycle.addObserver(observer)
        onDispose {
            parent.lifecycle.removeObserver(observer)
            owner.destroy()
        }
    }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(visible) { alpha.animateTo(if (visible) 1f else 0f, tween(AppMotion.Quick)) }
    val placed by remember { derivedStateOf { alpha.value > 0f } }
    Box(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha.value }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    // Arriving content lies on top of what it replaces.
                    if (visible || placed) placeable.place(0, 0, zIndex = if (visible) 1f else 0f)
                }
            }
            .then(if (visible) Modifier else NoTouches)
    ) {
        CompositionLocalProvider(LocalLifecycleOwner provides owner) { content() }
    }
}

private val NoTouches = Modifier.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

/** Follows [parent], but never above [cap]. */
private class CappedLifecycleOwner(private val parent: LifecycleOwner) : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    private var cap = Lifecycle.State.RESUMED
    override val lifecycle: Lifecycle get() = registry

    init {
        sync()
    }

    fun setCap(value: Lifecycle.State) {
        if (cap == value) return
        cap = value
        sync()
    }

    fun sync() {
        if (registry.currentState == Lifecycle.State.DESTROYED) return
        val parentState = parent.lifecycle.currentState
        // A registry cannot leave DESTROYED, and cannot enter it before INITIALIZED moves on.
        if (parentState == Lifecycle.State.DESTROYED) {
            destroy()
            return
        }
        registry.currentState = minOf(parentState, cap)
    }

    fun destroy() {
        if (registry.currentState == Lifecycle.State.INITIALIZED) {
            registry.currentState = Lifecycle.State.CREATED
        }
        if (registry.currentState != Lifecycle.State.DESTROYED) {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }
}
