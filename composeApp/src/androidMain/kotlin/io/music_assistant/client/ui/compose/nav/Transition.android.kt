package io.music_assistant.client.ui.compose.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.navigation3.scene.Scene
import androidx.navigationevent.NavigationEvent

private const val TRANSITION_DURATION_MILLISECONDS = 500

actual fun <T : Any> transitionSpec(): AnimatedContentTransitionScope<Scene<T>>.() -> ContentTransform = {
    ContentTransform(
        fadeIn(animationSpec = tween(TRANSITION_DURATION_MILLISECONDS)),
        fadeOut(animationSpec = tween(TRANSITION_DURATION_MILLISECONDS)),
    )
}

actual fun <T : Any> popTransitionSpec(): AnimatedContentTransitionScope<Scene<T>>.() -> ContentTransform = {
    ContentTransform(
        fadeIn(animationSpec = tween(TRANSITION_DURATION_MILLISECONDS)),
        fadeOut(animationSpec = tween(TRANSITION_DURATION_MILLISECONDS)),
    )
}

actual fun <T : Any> predictivePopTransitionSpec():
        AnimatedContentTransitionScope<Scene<T>>.(@NavigationEvent.SwipeEdge Int) -> ContentTransform = {
    ContentTransform(
        fadeIn(animationSpec = tween(TRANSITION_DURATION_MILLISECONDS)),
        fadeOut(animationSpec = tween(TRANSITION_DURATION_MILLISECONDS)),
    )
}
