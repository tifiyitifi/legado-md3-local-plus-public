package io.legado.app.ui.main.bookshelf

import androidx.compose.runtime.Stable
import io.legado.app.constant.BookType
import io.legado.app.data.entities.Book
import io.legado.app.domain.model.PrivateAccessState
import io.legado.app.help.book.BookLocation
import io.legado.app.help.book.localLocationCandidate
import io.legado.app.help.book.shouldOpenMangaReader
import io.legado.app.utils.SearchTokens
import io.legado.app.utils.splitNotBlank
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.max

@Stable
data class BookShelfItem(
    val bookUrl: String,
    val name: String,
    val author: String,
    val origin: String,
    val originName: String,
    val coverUrl: String?,
    val customCoverUrl: String?,
    val durChapterTitle: String?,
    val durChapterTime: Long,
    val durChapterPos: Int,
    val latestChapterTitle: String?,
    val latestChapterTime: Long,
    val lastCheckCount: Int,
    val totalChapterNum: Int,
    val durChapterIndex: Int,
    val type: Int,
    val group: Long,
    val order: Int,
    val canUpdate: Boolean = true,
    val intro: String? = null,
    val kind: String? = null,
    val customTag: String? = null,
    /** 收纳系列名，null 表示未收纳；同一系列的书共享这个值 */
    val seriesId: String? = null,
    /** 系列内卷序，仅 [seriesId] 非空时有意义 */
    val seriesOrder: Int = 0,
    val wordCount: String? = null
) {
    fun getDisplayCover() = if (customCoverUrl.isNullOrEmpty()) coverUrl else customCoverUrl

    val isLocal: Boolean get() = (type and BookType.local) > 0

    val isAudio: Boolean get() = (type and BookType.audio) > 0

    val isImage: Boolean get() = (type and BookType.image) > 0

    fun shouldOpenMangaReader(showMangaUi: Boolean): Boolean =
        toLightBook().shouldOpenMangaReader(showMangaUi)

    val isVideo: Boolean get() = (type and BookType.video) > 0

    val isNotShelf: Boolean get() = (type and BookType.notShelf) > 0

    val isNew: Boolean get() = lastCheckCount > 0

    fun getUnreadChapterNum() = max(totalChapterNum - durChapterIndex - 1, 0)

    /** 仅筛选展示内容；搜索仍使用包含全部来源的 [BookUiItem.displayTags]。 */
    fun getDisplayTags(
        showCustomTags: Boolean = true,
        showSourceTags: Boolean = true,
        showWordCount: Boolean = true,
    ): ImmutableList<String> {
        val tagList = mutableListOf<String>()
        if (showCustomTags) {
            customTag?.splitNotBlank(",", "\n")?.filter { it.isNotBlank() }?.let {
                tagList.addAll(it)
            }
        }
        if (showSourceTags) {
            kind?.splitNotBlank(",", "\n")?.filter { it.isNotBlank() }?.let {
                tagList.addAll(it.filterNot(tagList::contains))
            }
        }
        if (showWordCount && !wordCount.isNullOrBlank() && !tagList.contains(wordCount)) {
            tagList.add(wordCount)
        }
        return tagList.toImmutableList()
    }

    /** [isPrivate] 由书架计算单本标记与私密分组的并集，这里只携带结果。 */
    fun toUiItem(isPrivate: Boolean = false): BookUiItem {
        return BookUiItem(
            book = this,
            displayTags = getDisplayTags(),
            isPrivate = isPrivate
        )
    }
}

/**
 * 理想实现：专为 UI 设计的状态类
 */
@Stable
        /**
         * 这本书此刻是否处于锁定态（需要脱敏）。
         *
         * 唯一实现：凡是判断"某本书要不要遮"的地方都走这里，
         * 避免 UiState 与 ViewModel 各自复制一份谓词后漂移。
         */
fun BookUiItem.isLocked(access: PrivateAccessState, verifyOnOpenBook: Boolean): Boolean =
    isPrivate && verifyOnOpenBook && !access.isTargetGranted(book.bookUrl, book.group)

data class BookUiItem(
    val book: BookShelfItem,
    val displayTags: ImmutableList<String>,
    val isPrivate: Boolean = false,
    /**
     * 本地书的位置提示；是否为空、是否真的区分同名书都由
     * [io.legado.app.help.book.BookLocation] 决定。
     *
     * 放在 UI item 而不是 [BookShelfItem]：后者是 Room 投影，路径由 bookUrl 推导，
     * 不该落库，也不该让每个查询都带一个恒为空的列。
     */
    val pathHint: BookLocation.Hint? = null
) {
    fun matches(key: String): Boolean = matches(SearchTokens.of(key))

    /** 每个关键词至少命中书名/作者/来源/标签/位置之一；空关键词不参与过滤。 */
    fun matches(tokens: List<String>): Boolean = tokens.all { token ->
        book.name.contains(token, true) ||
                book.author.contains(token, true) ||
                book.originName.contains(token, true) ||
                pathHint?.text?.contains(token, true) == true ||
                displayTags.any { it.contains(token, true) }
    }
}

/**
 * 给本地书补上位置提示。
 *
 * 策略由 [mode] 决定（见 [BookLocation.hintsDetailed]）：默认每本书都有父目录基线，
 * 同名冲突时自动加深；关闭时原样返回。在线书与 WebDAV 书不参与：前者没有本地路径，
 * 后者的 bookUrl 是远端 URL，拼出来的"目录"对用户没有意义。
 */
internal fun List<BookUiItem>.withPathHints(
    mode: BookLocation.LocationHintMode,
): List<BookUiItem> {
    if (mode == BookLocation.LocationHintMode.Off || isEmpty()) return this
    val candidates = mapNotNull { item ->
        val book = item.book
        localLocationCandidate(
            title = book.name,
            author = book.author,
            bookUrl = book.bookUrl,
            origin = book.origin,
            isLocal = book.isLocal,
        )
    }
    if (candidates.isEmpty()) return this
    val hints = BookLocation.hintsDetailed(candidates, mode)
    if (hints.isEmpty()) return this
    return map { item ->
        hints[item.book.bookUrl]?.let { item.copy(pathHint = it) } ?: item
    }
}

/**
 * 搜索态来源标签：只有所有关键词都命中来源名时才展示，
 * 避免多关键词搜索里某个词碰巧命中来源就误报来源标签。
 */
internal fun searchMatchedSourceLabel(searchKey: String, originName: String): String? {
    val tokens = SearchTokens.of(searchKey)
    return originName.takeIf {
        tokens.isNotEmpty() && tokens.all { token ->
            originName.contains(token, ignoreCase = true)
        }
    }
}

fun BookShelfItem.toLightBook() = Book(
    bookUrl = bookUrl,
    origin = origin,
    originName = originName,
    name = name,
    author = author,
    coverUrl = coverUrl,
    customCoverUrl = customCoverUrl,
    latestChapterTitle = latestChapterTitle,
    latestChapterTime = latestChapterTime,
    lastCheckCount = lastCheckCount,
    totalChapterNum = totalChapterNum,
    durChapterTitle = durChapterTitle,
    durChapterIndex = durChapterIndex,
    durChapterPos = durChapterPos,
    durChapterTime = durChapterTime,
    type = type,
    group = group,
    order = order,
    canUpdate = canUpdate,
    wordCount = wordCount,
    kind = kind,
    customTag = customTag,
    seriesId = seriesId,
    seriesOrder = seriesOrder
)
