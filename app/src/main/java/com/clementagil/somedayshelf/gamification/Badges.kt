package com.clementagil.somedayshelf.gamification

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.HistoryEdu
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.ui.graphics.vector.ImageVector
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.database.entity.AudiobookEntity
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.core.model.ReadingStatus
import java.util.concurrent.TimeUnit

/** Static badge catalogue. [id] is persisted (unlocked_badge.badgeId): never rename it. */
enum class Badge(
    val id: String,
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
    val icon: ImageVector,
) {
    FIRST_SESSION("first_session", R.string.badge_first_session, R.string.badge_first_session_desc, Icons.Outlined.AutoStories),
    FIRST_FINISH("first_finish", R.string.badge_first_finish, R.string.badge_first_finish_desc, Icons.Outlined.EmojiEvents),
    TEN_FINISHED("ten_finished", R.string.badge_ten_finished, R.string.badge_ten_finished_desc, Icons.Outlined.WorkspacePremium),
    BIG_BOOK("big_book", R.string.badge_big_book, R.string.badge_big_book_desc, Icons.AutoMirrored.Outlined.MenuBook),
    THREE_GENRES("three_genres", R.string.badge_three_genres, R.string.badge_three_genres_desc, Icons.Outlined.Category),
    LONG_HAUL("long_haul", R.string.badge_long_haul, R.string.badge_long_haul_desc, Icons.Outlined.HistoryEdu),
    STREAK_7("streak_7", R.string.badge_streak_7, R.string.badge_streak_7_desc, Icons.Outlined.LocalFireDepartment),
    STREAK_30("streak_30", R.string.badge_streak_30, R.string.badge_streak_30_desc, Icons.Outlined.Whatshot),
    READ_10H("read_10h", R.string.badge_read_10h, R.string.badge_read_10h_desc, Icons.Outlined.Timer),
    LISTEN_100H("listen_100h", R.string.badge_listen_100h, R.string.badge_listen_100h_desc, Icons.Outlined.Headphones),
    ;

    companion object {
        fun byId(id: String): Badge? = entries.firstOrNull { it.id == id }
    }
}

/** Everything badge rules look at. */
data class BadgeInputs(
    val sessionCount: Int,
    val readingMs: Long,
    val listeningMs: Long,
    val longestStreakDays: Int,
    val books: List<BookEntity>,
    val audiobooks: List<AudiobookEntity>,
)

/** Pure badge rules. Unlocks are permanent: callers only ever add what this returns. */
object BadgeEvaluator {
    const val BIG_BOOK_PAGES = 800
    private val LONG_HAUL_MS = TimeUnit.DAYS.toMillis(182)

    fun earned(inputs: BadgeInputs): Set<Badge> {
        val finishedBooks = inputs.books.filter { it.status == ReadingStatus.FINISHED }
        val finishedCount = finishedBooks.size + inputs.audiobooks.count { it.status == ReadingStatus.FINISHED }
        // One genre per book (its first subject): a single book with many subjects does not count as range.
        val genres = inputs.books.filter { it.firstOpenedAt != null }.mapNotNull { it.subjects.firstOrNull()?.lowercase() }.toSet()
        return buildSet {
            if (inputs.sessionCount > 0) add(Badge.FIRST_SESSION)
            if (finishedCount >= 1) add(Badge.FIRST_FINISH)
            if (finishedCount >= 10) add(Badge.TEN_FINISHED)
            if (finishedBooks.any { (it.totalPages ?: 0) >= BIG_BOOK_PAGES }) add(Badge.BIG_BOOK)
            if (genres.size >= 3) add(Badge.THREE_GENRES)
            if (finishedBooks.any { b -> b.firstOpenedAt != null && b.finishedAt != null && b.finishedAt - b.firstOpenedAt >= LONG_HAUL_MS }) {
                add(Badge.LONG_HAUL)
            }
            if (inputs.longestStreakDays >= 7) add(Badge.STREAK_7)
            if (inputs.longestStreakDays >= 30) add(Badge.STREAK_30)
            if (inputs.readingMs >= TimeUnit.HOURS.toMillis(10)) add(Badge.READ_10H)
            if (inputs.listeningMs >= TimeUnit.HOURS.toMillis(100)) add(Badge.LISTEN_100H)
        }
    }
}
