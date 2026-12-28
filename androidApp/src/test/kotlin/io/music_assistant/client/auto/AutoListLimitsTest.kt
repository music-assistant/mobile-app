package io.music_assistant.client.auto

import android.os.Parcel
import android.support.v4.media.MediaBrowserCompat.MediaItem
import android.support.v4.media.MediaDescriptionCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.data.model.client.MediaType
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class AutoListLimitsTest {
    @Test
    fun `a name goes under its first letter without accents`() {
        assertEquals("A", nameBucketOf("abba"))
        assertEquals("E", nameBucketOf("Émile Simon"))
        assertEquals("O", nameBucketOf("  Ólafur Arnalds"))
        assertEquals("Б", nameBucketOf("би-2"))
    }

    @Test
    fun `digits, symbols, caseless scripts and blank names go under the other bucket`() {
        assertEquals(OTHER_BUCKET, nameBucketOf("2Pac"))
        assertEquals(OTHER_BUCKET, nameBucketOf("!!!"))
        assertEquals(OTHER_BUCKET, nameBucketOf("坂本龍一"))
        assertEquals(OTHER_BUCKET, nameBucketOf(""))
        assertEquals(OTHER_BUCKET, nameBucketOf(null))
    }

    @Test
    fun `buckets put the other bucket first, then letters, and keep the input order inside`() {
        val buckets = groupByNameBucket(listOf("beck", "abba", "2pac", "björk", "air")) { it }

        assertEquals(listOf(OTHER_BUCKET, "A", "B"), buckets.map { it.key })
        assertEquals(listOf("beck", "björk"), buckets.last().items)
        assertEquals(listOf("abba", "air"), buckets[1].items)
    }

    @Test
    fun `a letter folder id round-trips for every lettered sub-list, also for the other bucket and a non-ASCII letter`() {
        LETTERED_SUB_LISTS.forEach { subList ->
            listOf("A", OTHER_BUCKET, "Б").forEach { letter ->
                val id = MediaIds.letterFolderIdOf(MediaIds.subListIdOf(MediaType.ARTIST, subList), letter)

                assertEquals(LetterFolderRef(MediaType.ARTIST, subList, letter), MediaIds.parseLetterFolderId(id))
                assertTrue('#' !in id, "media id carries '#': $id")
                assertNull(MediaIds.parseSubListId(id), "letter folder id parsed as a sub-list: $id")
                assertNull(ParentRef.parse(id), "letter folder id parsed as a parent ref: $id")
            }
        }
    }

    @Test
    fun `favorites and by name are lettered, recent and new are not`() {
        assertEquals(setOf(AutoSubList.BY_NAME, AutoSubList.FAVORITES), LETTERED_SUB_LISTS)
    }

    @Test
    fun `a sub-list id or a letter of a sub-list that is not lettered is not a letter folder id`() {
        assertNull(MediaIds.parseLetterFolderId(MediaIds.subListIdOf(MediaType.ARTIST, AutoSubList.BY_NAME)))
        assertNull(MediaIds.parseLetterFolderId(MediaIds.subListIdOf(MediaType.ARTIST, AutoSubList.RECENT) + "|65"))
        assertNull(MediaIds.parseLetterFolderId(MediaIds.subListIdOf(MediaType.ARTIST, AutoSubList.BY_NAME) + "|x"))
    }

    @Test
    fun `the preview shows the first names and marks that more follow`() {
        assertEquals("Beatles · Beck · Björk …", namePreview(listOf("Beatles", "Beck", "Björk", "Blur")))
        assertEquals("Beatles · Beck · Björk", namePreview(listOf("Beatles", "Beck", "Björk")))
        assertEquals("Beck", namePreview(listOf("Beck")))
    }

    @Test
    fun `a list over the budget is cut to a prefix that fits`() {
        val items = (0 until 2_000).map(::item)

        val fitted = items.withinBinderBudget()

        assertTrue(items.exceedsBinderBudget())
        assertTrue(!fitted.exceedsBinderBudget())
        assertTrue(fitted.size in 1 until items.size, "kept ${fitted.size} of ${items.size}")
        assertEquals(items.take(fitted.size), fitted)
        assertTrue(parcelSize(fitted) <= CAR_LIST_BYTE_BUDGET, "parcel ${parcelSize(fitted)} bytes")
    }

    @Test
    fun `a list under the budget is kept whole`() {
        val items = (0 until 20).map(::item)

        assertEquals(items, items.withinBinderBudget())
    }

    private fun item(index: Int) = MediaItem(
        MediaDescriptionCompat.Builder()
            .setMediaId("artist${index}__library://artist/${index}__ARTIST__library")
            .setTitle("Artist number $index")
            .setSubtitle("Some subtitle text")
            .setIconUri(android.net.Uri.parse("content://io.music_assistant.client.artwork/a/" + "x".repeat(200)))
            .build(),
        MediaItem.FLAG_BROWSABLE,
    )

    private fun parcelSize(items: List<MediaItem>): Int {
        val parcel = Parcel.obtain()
        return try {
            items.forEach { it.writeToParcel(parcel, 0) }
            parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    }
}
