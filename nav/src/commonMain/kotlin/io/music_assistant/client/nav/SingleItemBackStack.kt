package io.music_assistant.client.nav

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey

class SingleItemBackStack(val backstack: NavBackStack<NavKey>) {
    /**
     * Replace the current single item of this backstack. If the item is already [navKey], this
     * will have no effect.
     */
    fun replace(navKey: NavKey) {
        if (backstack.last() != navKey) {
            backstack.clear()
            backstack.add(navKey)
        }
    }
}
