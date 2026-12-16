package io.music_assistant.client.ui.compose.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.defaultPopTransitionSpec
import androidx.navigation3.ui.defaultPredictivePopTransitionSpec
import androidx.navigation3.ui.defaultTransitionSpec
import androidx.navigationevent.NavigationEvent

actual fun <T : Any> transitionSpec(): AnimatedContentTransitionScope<Scene<T>>.() -> ContentTransform =
    defaultTransitionSpec()

actual fun <T : Any> popTransitionSpec(): AnimatedContentTransitionScope<Scene<T>>.() -> ContentTransform =
    defaultPopTransitionSpec()

actual fun <T : Any> predictivePopTransitionSpec():
        AnimatedContentTransitionScope<Scene<T>>.(@NavigationEvent.SwipeEdge Int) -> ContentTransform =
    defaultPredictivePopTransitionSpec()
