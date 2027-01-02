package io.music_assistant.client.feature

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.SEARCH_PROVIDERS_MIN_SCHEMA
import io.music_assistant.client.data.model.server.ServerMediaItem
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.get
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.HomePage
import io.music_assistant.client.support.pages.ItemPage
import io.music_assistant.client.support.pages.assertMediaDisplayed
import io.music_assistant.client.support.pages.assertMediaNotDisplayed
import io.music_assistant.client.support.pages.clickHome
import io.music_assistant.client.support.pages.clickSearch
import io.music_assistant.client.support.pages.enableFilter
import io.music_assistant.client.support.rules.createTestRuleChain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.media_type_albums
import musicassistantclient.composeapp.generated.resources.nav_discover
import musicassistantclient.composeapp.generated.resources.nav_search
import musicassistantclient.composeapp.generated.resources.search_in_library_only
import musicassistantclient.composeapp.generated.resources.search_source_library
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class SearchTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)

    @Test
    fun `can navigate to items via search`() {
        val album = ServerMediaItemFixtures.album(name = "The Exploding Onion Conspiracy")
        serviceClient.addItems(album)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSearch()
            .search("onion")
            .assertMediaDisplayed(album)
            .clickOnMedia(album)
    }

    @Test
    fun `can filter search results by media type`() {
        val album = ServerMediaItemFixtures.album(name = "The Exploding Onion Conspiracy")
        val track = ServerMediaItemFixtures.track(name = "Onion Dip")
        serviceClient.addItems(album, track)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSearch()
            .search("onion")
            .assertMediaDisplayed(album)
            .assertMediaDisplayed(track)
            .enableFilter {
                it.enableChip(Res.string.media_type_albums.get())
            }
            .assertMediaDisplayed(album)
            .assertMediaNotDisplayed(track)
            .clickOnMedia(album)
    }

    @Test
    fun `can navigate to a genre via search`() {
        val genre = ServerMediaItemFixtures.genre(name = "Onion Jazz")
        serviceClient.addItems(genre)
        serviceClient.addToLibrary(genre)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSearch()
            .search("onion")
            .assertMediaDisplayed(genre)
            .clickOnMedia(genre)
    }

    @Test
    fun `can filter search results to library only`() {
        val libraryAlbum = ServerMediaItemFixtures.album(name = "The Exploding Onion Conspiracy")
        val globalAlbum =
            ServerMediaItemFixtures.album(name = "A Tale of Onions")
        serviceClient.addItems(libraryAlbum)
        serviceClient.addToLibrary(libraryAlbum)
        serviceClient.addItems(globalAlbum)
        // The switch shows below the source picker schema only. Such a server is below the supported floor.
        serviceClient.schemaVersion = SEARCH_PROVIDERS_MIN_SCHEMA - 1

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSearch()
            .search("onion")
            .enableFilter {
                it.enableSwitch(Res.string.search_in_library_only.get())
            }
            .assertMediaDisplayed(libraryAlbum, provider = ServerMediaItem.LIBRARY_PROVIDER)
            .assertMediaNotDisplayed(globalAlbum)
    }

    @Test
    fun `can limit search to the library with the source picker`() {
        val libraryAlbum = ServerMediaItemFixtures.album(name = "The Exploding Onion Conspiracy")
        val globalAlbum = ServerMediaItemFixtures.album(name = "A Tale of Onions")
        serviceClient.addItems(libraryAlbum)
        serviceClient.addToLibrary(libraryAlbum)
        serviceClient.addItems(globalAlbum)
        serviceClient.schemaVersion = SEARCH_PROVIDERS_MIN_SCHEMA

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSearch()
            .search("onion")
            .enableFilter {
                it.assertNoSwitch(Res.string.search_in_library_only.get())
                it.pickSources(Res.string.search_source_library.get())
            }
            .assertMediaDisplayed(libraryAlbum, provider = ServerMediaItem.LIBRARY_PROVIDER)
            .assertMediaNotDisplayed(globalAlbum)

        assertEquals(JsonArray(listOf(JsonPrimitive("library"))), serviceClient.preferences["search.sources"])
    }

    @Test
    fun `opening a result saves the query as a recent search`() {
        val album = ServerMediaItemFixtures.album(name = "The Exploding Onion Conspiracy")
        serviceClient.addItems(album)
        serviceClient.setPreference("theme", JsonPrimitive("dark"))

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSearch()
            .search("onion")
            .clickOnMedia(album)

        composeTestRule.waitUntil("the server holds 'onion' as a recent search") {
            serviceClient.preferences["search.recent"] == JsonArray(listOf(JsonPrimitive("onion")))
        }
        // The whole object is replaced, so the keys of other clients must be sent back.
        assertEquals(JsonPrimitive("dark"), serviceClient.preferences["theme"])
    }

    @Test
    fun `a recent search runs again on tap`() {
        val album = ServerMediaItemFixtures.album(name = "The Exploding Onion Conspiracy")
        serviceClient.addItems(album)
        serviceClient.setPreference("search.recent", JsonArray(listOf(JsonPrimitive("onion"))))

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSearch()
            .assertRecentSearches("onion")
            .clickRecentSearch("onion")
            .assertMediaDisplayed(album)
    }

    @Test
    fun `the button of a recent search removes it`() {
        setRecentSearches("onion", "garlic")

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSearch()
            .clickRemoveRecentSearch("onion")
            .assertNoRecentSearch("onion")
            .assertRecentSearches("garlic")

        assertEquals(terms("garlic"), serviceClient.preferences["search.recent"])
    }

    @Test
    fun `a swipe to the left removes a recent search`() {
        setRecentSearches("onion", "garlic")

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSearch()
            .swipeRecentSearchAway("onion")
            .assertNoRecentSearch("onion")
            .assertRecentSearches("garlic")

        assertEquals(terms("garlic"), serviceClient.preferences["search.recent"])
    }

    @Test
    fun `a swiped recent search comes back when the server refuses to remove it`() {
        setRecentSearches("leek", "onion", "garlic")
        val accepted = CompletableDeferred<Boolean>()

        val page = launchLoggedInApp(composeTestRule, serviceClient).clickSearch()
        serviceClient.preferencesGate = accepted
        page.swipeRecentSearchAway("onion")
            .assertNoRecentSearch("onion")
            .assertRecentSearches("leek", "garlic")

        accepted.complete(false)

        page.assertRecentSearches("leek", "onion", "garlic")
            .assertRecentSearchOrder("leek", "onion", "garlic")
        assertEquals(1, serviceClient.preferencesWrites)
    }

    @Test
    fun `a swiped recent search slides back when its removal fails at once`() {
        setRecentSearches("onion", "garlic")

        val page = launchLoggedInApp(composeTestRule, serviceClient).clickSearch()
        serviceClient.preferencesGate = CompletableDeferred(false)

        page.swipeRecentSearchAway("onion")
            .assertRecentSearches("onion", "garlic")
        assertEquals(1, serviceClient.preferencesWrites)
    }

    @Test
    fun `a recent search is removed when the user leaves the page at once`() {
        setRecentSearches("onion", "garlic")
        val accepted = CompletableDeferred<Boolean>()

        val page = launchLoggedInApp(composeTestRule, serviceClient).clickSearch()
        serviceClient.preferencesGate = accepted
        page.clickRemoveRecentSearch("onion").clickHome(HomePage(composeTestRule))
        accepted.complete(true)
        composeTestRule.waitForIdle()

        assertEquals(terms("garlic"), serviceClient.preferences["search.recent"])
    }

    @Test
    fun `clicking clear clears results`() {
        val album = ServerMediaItemFixtures.album(name = "Blast from Dastardly Past")
        serviceClient.addItems(album)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSearch()
            .search("blast")
            .clearQuery()
            .assertNoResults()
    }

    @Test
    fun `search has its own backstack`() {
        val album1 = ServerMediaItemFixtures.album()
        val album2 = ServerMediaItemFixtures.album()
        serviceClient.addItems(album1, album2)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album1)
            .clickSearch()
            .search(album2.name.substring(3))
            .clickOnMedia(album2)
            .clickHome(
                ItemPage(
                    album1,
                    navigationItem = Res.string.nav_discover.get(),
                    composeTestRule = composeTestRule,
                ),
            )
            .clickSearch(
                ItemPage(
                    album2,
                    navigationItem = Res.string.nav_search.get(),
                    composeTestRule = composeTestRule,
                ),
            )
    }

    private fun setRecentSearches(vararg searches: String) =
        serviceClient.setPreference("search.recent", terms(*searches))

    private fun terms(vararg terms: String) = JsonArray(terms.map(::JsonPrimitive))
}
