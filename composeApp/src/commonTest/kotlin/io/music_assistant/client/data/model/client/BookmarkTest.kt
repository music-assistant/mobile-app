package io.music_assistant.client.data.model.client

import io.music_assistant.client.data.model.client.ChapterListRow.BookmarkRow
import io.music_assistant.client.data.model.client.ChapterListRow.ChapterRow
import io.music_assistant.client.ui.compose.item.ChapterFilter
import io.music_assistant.client.ui.compose.item.chapterFilters
import kotlin.test.Test
import kotlin.test.assertEquals

class BookmarkTest {
    private val chapters = listOf(
        Chapter(position = 1, name = "One", start = 0.0, end = 100.0),
        Chapter(position = 2, name = "Two", start = 100.0, end = 200.0),
        Chapter(position = 3, name = "Three", start = 200.0, end = null),
    )

    private fun bookmark(start: Double) = Bookmark(
        name = "at $start",
        start = start,
        providerInstance = "abs--1",
        itemId = "book",
        mediaType = MediaType.AUDIOBOOK,
        editable = true,
    )

    private fun List<ChapterListRow>.labels() = map {
        when (it) {
            is ChapterRow -> it.chapter.name
            is BookmarkRow -> it.bookmark.start.toString()
        }
    }

    @Test
    fun eachChapterIsFollowedByTheBookmarksInsideIt() {
        val rows = chapterListRows(chapters, listOf(bookmark(250.0), bookmark(100.0), bookmark(50.0)))

        assertEquals(listOf("One", "50.0", "Two", "100.0", "Three", "250.0"), rows.labels())
    }

    @Test
    fun aBookmarkBeforeTheFirstChapterGoesUnderTheFirstChapter() {
        val late = chapters.map { it.copy(start = it.start + 10) }

        assertEquals(listOf("One", "5.0", "Two", "Three"), chapterListRows(late, listOf(bookmark(5.0))).labels())
    }

    @Test
    fun chaptersThatDoNotFitPutAllBookmarksAfterThem() {
        val rows = chapterListRows(chapters, listOf(bookmark(150.0), bookmark(50.0)), chaptersFit = false)

        assertEquals(listOf("One", "Two", "Three", "50.0", "150.0"), rows.labels())
    }

    @Test
    fun withoutChaptersTheBookmarksAreSortedByStart() {
        assertEquals(
            listOf("20.0", "30.0"),
            chapterListRows(emptyList(), listOf(bookmark(30.0), bookmark(20.0))).labels(),
        )
    }

    @Test
    fun allIsOfferedOnlyWhileTheChaptersFitTheBookmarks() {
        assertEquals(
            listOf(ChapterFilter.ALL, ChapterFilter.CHAPTERS, ChapterFilter.BOOKMARKS),
            chapterFilters(hasChapters = true, hasBookmarks = true, chaptersFit = true),
        )
        assertEquals(
            listOf(ChapterFilter.CHAPTERS, ChapterFilter.BOOKMARKS),
            chapterFilters(hasChapters = true, hasBookmarks = true, chaptersFit = false),
        )
        assertEquals(
            listOf(ChapterFilter.BOOKMARKS),
            chapterFilters(hasChapters = false, hasBookmarks = true, chaptersFit = true),
        )
        assertEquals(
            listOf(ChapterFilter.CHAPTERS),
            chapterFilters(hasChapters = true, hasBookmarks = false, chaptersFit = true),
        )
    }

    @Test
    fun theCopyUriIsTheUriThatTheServerNamesInItsEvent() {
        assertEquals("abs--1://audiobook/book", bookmark(1.0).copyUri)
    }
}
