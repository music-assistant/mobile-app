package io.music_assistant.client.auto

import android.os.Parcel
import android.support.v4.media.MediaBrowserCompat.MediaItem
import java.text.Normalizer

/** The sub-lists sorted by name. A long one shows one folder for each first letter instead of all its rows. */
internal val LETTERED_SUB_LISTS = setOf(AutoSubList.BY_NAME, AutoSubList.FAVORITES)

/** A lettered sub-list up to this size stays flat. A longer one gets one folder for each first letter. */
internal const val LETTERED_FLAT_MAX = 100

/** How many names the subtitle of a letter folder shows. */
internal const val PREVIEW_NAMES = 3

/**
 * The most parcel bytes that one browse answer may take. The answer reaches the host as a one-way
 * binder call, and the process shares about 512 KB of one-way buffer for all of its calls. A call
 * over it fails with only a `FAILED BINDER TRANSACTION` log line: the host never gets the list and
 * shows its loading spinner forever. A "By name" list of a large library measured 608 KB.
 */
internal const val CAR_LIST_BYTE_BUDGET = 200 * 1024

/** The key of the bucket for the items whose name has no cased first letter (digits, symbols, CJK). */
internal const val OTHER_BUCKET = "#"

internal data class NameBucket<T>(val key: String, val items: List<T>)

/**
 * The bucket of a name: its first letter in upper case, without accents, so "Émile" goes under E.
 * A letter of a cased script (Latin, Cyrillic, Greek) is its own bucket. Everything else, also a
 * script without case such as CJK, goes under [OTHER_BUCKET], because one folder for each CJK
 * character would make a list as long as the one it replaces.
 */
internal fun nameBucketOf(name: String?): String {
    val first = name?.trim()?.firstOrNull() ?: return OTHER_BUCKET
    val base = Normalizer.normalize(first.toString(), Normalizer.Form.NFD).first().uppercaseChar()
    return base.takeIf { it.isLetter() && it.isUpperCase() }?.toString() ?: OTHER_BUCKET
}

/** [items] grouped by [nameBucketOf], [OTHER_BUCKET] first, then by letter. Each bucket keeps the input order. */
internal fun <T> groupByNameBucket(items: List<T>, nameOf: (T) -> String?): List<NameBucket<T>> =
    items.groupBy { nameBucketOf(nameOf(it)) }
        .map { (key, bucketItems) -> NameBucket(key, bucketItems) }
        .sortedWith(compareBy<NameBucket<T>> { it.key != OTHER_BUCKET }.thenBy { it.key })

/** The subtitle of a letter folder: its first names, so the user sees what is inside. */
internal fun namePreview(names: List<String>, count: Int = PREVIEW_NAMES): String =
    names.take(count).joinToString(" · ") + if (names.size > count) " …" else ""

/** The longest prefix of the list whose parcel fits in [CAR_LIST_BYTE_BUDGET]. */
internal fun List<MediaItem>.withinBinderBudget(): List<MediaItem> {
    val count = countWithinBinderBudget()
    if (count == size) return this
    androidAutoLog.w { "Car list cut to $count of $size loaded items to fit the binder budget" }
    return take(count)
}

/** True when [withinBinderBudget] cuts the list, so more rows after these can never show. */
internal fun List<MediaItem>.exceedsBinderBudget(): Boolean = countWithinBinderBudget() < size

private fun List<MediaItem>.countWithinBinderBudget(): Int {
    val parcel = Parcel.obtain()
    try {
        forEachIndexed { index, item ->
            item.writeToParcel(parcel, 0)
            if (parcel.dataSize() > CAR_LIST_BYTE_BUDGET) return index
        }
        return size
    } finally {
        parcel.recycle()
    }
}
