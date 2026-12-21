package io.legado.app.model.localBook

import io.legado.app.R
import io.legado.app.constant.AppLog
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.TxtTocRule
import io.legado.app.domain.gateway.ReadSettingsGateway
import io.legado.app.exception.EmptyFileException
import io.legado.app.exception.UnsupportedTextFileException
import io.legado.app.help.DefaultData
import io.legado.app.help.book.isLocalModified
import io.legado.app.help.book.text.TextFileKind
import io.legado.app.help.book.text.TextFileProbe
import io.legado.app.help.book.text.TextProbeResult
import io.legado.app.help.book.text.TxtBlockByteCursor
import io.legado.app.help.book.text.TxtBom
import io.legado.app.help.book.text.TxtLineBreak
import io.legado.app.help.book.text.isRejectedAsText
import io.legado.app.help.book.text.stripLeadingChapterTitle
import io.legado.app.help.book.text.titleBuriedInsideBody
import io.legado.app.help.book.upKind
import io.legado.app.localplus.toc.TxtTocApplyPolicy
import io.legado.app.localplus.toc.TxtTocBookDetector
import io.legado.app.localplus.toc.TxtTocCandidateRule
import io.legado.app.localplus.toc.TxtTocDetectionPolicy
import io.legado.app.localplus.toc.TxtTocSubSplitter
import io.legado.app.localplus.toc.setTocRuleOrigin
import io.legado.app.localplus.toc.tocRuleOrigin
import io.legado.app.utils.EncodingDetect
import io.legado.app.utils.MD5Utils
import io.legado.app.utils.StringUtils
import org.koin.core.context.GlobalContext
import splitties.init.appCtx
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.regex.PatternSyntaxException
import kotlin.math.min

class TextFile(private var book: Book) {

    private val readSettingsGateway get() = GlobalContext.get().get<ReadSettingsGateway>()

    @Suppress("ConstPropertyName")
    companion object {
        private val padRegex = "^[\\n\\s]+".toRegex()
        private const val txtBufferSize = 8 * 1024 * 1024
        private var textFile: TextFile? = null

        @Synchronized
        private fun getTextFile(book: Book): TextFile {
            if (textFile == null || textFile?.book?.bookUrl != book.bookUrl || book.isLocalModified()) {
                textFile = TextFile(book)
                return textFile!!
            }
            textFile?.book = book
            return textFile!!
        }

        @Throws(FileNotFoundException::class)
        fun getChapterList(book: Book): ArrayList<BookChapter> {
            return getTextFile(book).getChapterList()
        }

        @Synchronized
        @Throws(FileNotFoundException::class)
        fun getContent(book: Book, bookChapter: BookChapter): String {
            return getTextFile(book).getContent(bookChapter)
        }

        fun clear() {
            textFile = null
        }

    }

    //默认从文件中获取数据的长度
    private val bufferSize = 512000

    //使用正则划分目录，每个章节的最大允许长度
    private val maxLengthWithToc = 102400

    private var charset: Charset = book.fileCharset()

    private var txtBuffer: ByteArray? = null
    private var bufferStart = -1L
    private var bufferEnd = -1L

    private fun refreshCharset() {
        charset = book.fileCharset()
    }

    /**
     * 先判断文件是否真是文本。
     *
     * 加密/压缩/二进制文件过去会被 ICU 以低置信度猜成 UTF-16LE，整本书显示成乱码。
     * 这里独立于 charset 缓存每次都检查，保证已经导入的旧书也会被拦下。
     */
    private fun assertReadableText(): TextProbeResult {
        LocalBook.getBookInputStream(book).use { input ->
            val sample = TextFileProbe.readSample(input)
            val result = TextFileProbe.probe(sample)
            if (result.kind.isRejectedAsText()) {
                throw UnsupportedTextFileException(
                    appCtx.getString(R.string.unsupported_text_file)
                )
            }
            return result
        }
    }

    /**
     * 旧版本把低置信度的 UTF-16LE 猜写进了 book.charset，导致正常 GBK 书一直乱码。
     * 只修复“缓存的 UTF-16 与高置信度探测冲突”这一种情况，保留用户手动选择的其他编码。
     */
    private fun repairLegacyCharset(probe: TextProbeResult) {
        val cached = book.charset ?: return
        if (!cached.startsWith("UTF-16", ignoreCase = true)) return
        val detected = probe.charset ?: return
        if (probe.kind != TextFileKind.TEXT || probe.confidence < 70) return
        if (detected.equals(cached, ignoreCase = true)) return
        book.charset = detected
        charset = book.fileCharset()
    }

    /**
     * 获取目录
     */
    @Throws(FileNotFoundException::class, SecurityException::class, EmptyFileException::class)
    fun getChapterList(): ArrayList<BookChapter> {
        val probe = assertReadableText()
        repairLegacyCharset(probe)
        refreshCharset()
        val modified = book.isLocalModified()
        if (book.charset == null || book.tocUrl.isBlank() || modified) {
            LocalBook.getBookInputStream(book).use { bis ->
                val buffer = ByteArray(bufferSize)
                val length = readFully(bis, buffer)
                if (length == 0) throw EmptyFileException("Unexpected Empty Txt File")
                if (book.charset.isNullOrBlank() || modified) {
                    val sample = buffer.copyOf(length)
                    val sampleProbe = TextFileProbe.probe(sample)
                    book.charset = when {
                        sampleProbe.kind == TextFileKind.TEXT && sampleProbe.charset != null -> {
                            sampleProbe.charset
                        }

                        else -> EncodingDetect.getEncode(sample)
                    }
                }
                charset = book.fileCharset()
                if (book.tocUrl.isBlank() || modified) {
                    val blockContent = String(buffer, 0, length, charset)
                    val settings = readSettingsGateway.currentSettings
                    val origin = book.tocRuleOrigin()
                    val plan = TxtTocDetectionPolicy.plan(
                        existingTocUrl = book.tocUrl,
                        existingOrigin = origin,
                        fileModified = modified,
                        smartEnabled = settings.smartTxtTocEnabled,
                        reevaluateOnChange = settings.smartTxtTocReevaluateOnChange,
                    )
                    val detection = if (plan.shouldDetect) {
                        TxtTocBookDetector.detect(
                            book = book,
                            presets = getTocRules().map {
                                TxtTocCandidateRule(
                                    id = it.id.toString(),
                                    name = it.name,
                                    chapterRule = it.chapterRule,
                                    volumeRule = it.volumeRule,
                                )
                            },
                        )
                    } else {
                        null
                    }
                    val decision = TxtTocApplyPolicy.decide(
                        existingTocUrl = book.tocUrl,
                        existingOrigin = origin,
                        allowReplaceExisting = plan.shouldDetect,
                        detectedChapterRule = detection?.chapterRule,
                        detectedVolumeRule = detection?.volumeRule,
                        detectedAutoApplicable = detection?.autoApplicable == true,
                        fallbackChapterRule = if (
                            book.tocUrl.isBlank() &&
                            !plan.locked &&
                            detection?.autoApplicable != true
                        ) {
                            getTocRule(blockContent)?.chapterRule
                        } else {
                            null
                        },
                    )
                    book.tocUrl = decision.tocUrl
                    book.setTocRuleOrigin(decision.origin)
                    if (decision.autoApplied) {
                        TxtTocBookDetector.rememberVolumeRule(
                            decision.tocUrl,
                            decision.volumeRule,
                        )
                    }
                }
            }
        }
        val volumePattern = getVolumePattern(book.tocUrl)
        val (toc, wordCount) = analyze(Regex(book.tocUrl, RegexOption.MULTILINE), volumePattern)
        book.wordCount = StringUtils.wordCountFormat(wordCount)
        book.upKind()
        toc.forEachIndexed { index, bookChapter ->
            bookChapter.index = index
            bookChapter.bookUrl = book.bookUrl
            bookChapter.url = MD5Utils.md5Encode16(book.originName + index + bookChapter.title)
        }
        var tocLevel = 0
        toc.forEach { chapter ->
            if (chapter.isVolume) tocLevel = 0
            chapter.tocLevel = tocLevel
            if (chapter.isVolume) tocLevel = 1
        }
        return toc
    }

    fun getContent(chapter: BookChapter): String {
        refreshCharset()
        val start = chapter.start!!
        val end = chapter.end!!
        val count = (end - start).toInt()
        if (count <= 0) return ""
        val buffer = if (ensureBuffer(start)) {
            val offset = (start - bufferStart).toInt()
            val window = txtBuffer
            if (window != null && offset >= 0 && offset + count <= window.size) {
                window.copyOfRange(offset, offset + count)
            } else {
                readDirect(start, count)
            }
        } else {
            readDirect(start, count)
        }

        val raw = String(buffer, charset)
        if (titleBuriedInsideBody(raw, chapter.title)) {
            AppLog.put("本地TXT章节偏移可能失配: ${book.name} ${chapter.title}(index=${chapter.index})")
        }
        return stripLeadingChapterTitle(raw, chapter.title)
            .replace(padRegex, "　　")
    }

    /**
     * 读取 [start] 所在的 8 MB 窗口。content provider 的 available() 经常是 0，
     * 因此这里用 skip 循环和有界 read，而不是按 available() 预分配。
     */
    private fun ensureBuffer(start: Long): Boolean {
        val cached = txtBuffer
        if (cached != null && start >= bufferStart && start < bufferEnd) {
            return true
        }
        val windowStart = txtBufferSize * (start / txtBufferSize)
        val window = ByteArray(txtBufferSize)
        var read = 0
        LocalBook.getBookInputStream(book).use { input ->
            skipFully(input, windowStart)
            read = readFully(input, window)
        }
        txtBuffer = if (read == window.size) window else window.copyOf(read)
        bufferStart = windowStart
        bufferEnd = windowStart + read
        return start >= bufferStart && start < bufferEnd
    }

    private fun readDirect(start: Long, count: Int): ByteArray {
        val buffer = ByteArray(count)
        LocalBook.getBookInputStream(book).use { input ->
            skipFully(input, start)
            val read = readFully(input, buffer)
            return if (read == count) buffer else buffer.copyOf(read)
        }
    }

    private fun skipFully(input: InputStream, count: Long) {
        var remaining = count
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
                continue
            }
            if (input.read() == -1) return
            remaining--
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var read = 0
        while (read < buffer.size) {
            val count = input.read(buffer, read, buffer.size - read)
            if (count <= 0) break
            read += count
        }
        return read
    }

    /**
     * 按规则解析目录
     */
    private fun analyze(
        pattern: Regex?,
        volumePattern: Regex? = null,
    ): Pair<ArrayList<BookChapter>, Int> {
        if (pattern == null || pattern.pattern.isEmpty()) {
            return analyze()
        }
        val toc = arrayListOf<BookChapter>()
        var bookWordCount = 0
        LocalBook.getBookInputStream(book).use { bis ->
            var blockContent: String
            //加载章节
            var curOffset: Long = 0
            //读取的长度
            var length: Int
            var lastChapterWordCount = 0
            val buffer = ByteArray(bufferSize)
            var bufferStart = TxtBom.readPrefix(bis, buffer)
            if (TxtBom.isUtf8Bom(buffer, bufferStart)) {
                bufferStart = 0
                curOffset = 3
            }
            //获取文件中的数据到buffer，直到没有数据为止
            while (bis.read(
                    buffer, bufferStart, bufferSize - bufferStart
                ).also { length = it } > 0
            ) {
                var end = bufferStart + length
                if (end == bufferSize) {
                    val lineBreak = TxtLineBreak.lastLineBreakStart(
                        buffer,
                        0,
                        end,
                        charset.name(),
                    )
                    if (lineBreak >= 0) end = lineBreak
                }
                //将数据转换成String, 不能超过length
                blockContent = String(buffer, 0, end, charset)
                buffer.copyInto(buffer, 0, end, bufferStart + length)
                bufferStart = bufferStart + length - end
                length = end
                //当前Block下使过的String的指针
                var seekPos = 0
                //块内字符下标 → 文件绝对字节偏移
                val byteCursor = TxtBlockByteCursor(blockContent, curOffset, charset)
                //进行正则匹配
                for (m in pattern.findAll(blockContent)) { //获取匹配到的字符在字符串中的起始位置
                    val chapterStart = m.range.first
                    //获取章节内容
                    val chapterContent = blockContent.substring(seekPos, chapterStart)
                    // 标题的绝对偏移 = 块起点 + 块内前缀字节数。
                    // 不能用 curOffset + chapterLength：那会漏掉块内已消费的前缀，
                    // 长章节拆分时终点算短，整段正文无人引用（随后又被按标题裁剪）。
                    val matchByteStart = byteCursor.byteOffsetOf(chapterStart)
                    val lastStart = toc.lastOrNull()?.start ?: curOffset
                    if (book.getSplitLongChapter() && matchByteStart - lastStart > maxLengthWithToc) {
                        // 章节太长：整段（含标题行）交给子章，并把原章从目录里去掉。
                        // 不能保留 end == start 的空壳原章——读它既拿不到正文（会被当成“无内容”），
                        // 又把标题行排除在所有子章之外；整本书只识别出一章时，这个空壳正好是第 0 章，
                        // 打开书就直接读不出内容。
                        val lastTitle = toc.lastOrNull()?.title
                        if (toc.isNotEmpty()) {
                            toc.removeAt(toc.lastIndex)
                        }
                        val (chapters, _) = analyzeByHeadings(lastStart, matchByteStart)
                            ?: analyze(lastStart, matchByteStart)
                        if (chapters.lastOrNull()?.end == matchByteStart) {
                            lastTitle?.let { title ->
                                chapters.forEachIndexed { index, bookChapter ->
                                    bookChapter.title = "$title(${index + 1})"
                                }
                            }
                            toc.addAll(chapters)
                            // 只能补计当前块内尚未计入的前缀；analyzeByHeadings 返回的是
                            // [lastStart, matchByteStart] 全段，跨块章节的前几块已在块尾计过。
                            bookWordCount += chapterContent.length
                        } else {
                            // 子章没有覆盖到下一个标题：宁可整章不拆，也不要把中间正文漏掉。
                            AppLog.put(
                                "本地TXT超长章拆分覆盖不完整，已保留整章: " +
                                    "${book.name} ${lastTitle ?: "前言"}"
                            )
                            val wholeChapter = BookChapter()
                            wholeChapter.title = lastTitle ?: "前言"
                            wholeChapter.start = lastStart
                            wholeChapter.end = matchByteStart
                            toc.add(wholeChapter)
                        }
                        //创建当前章节
                        val curChapter = BookChapter()
                        curChapter.title = m.value
                        curChapter.start = matchByteStart
                        curChapter.end = curChapter.start
                        toc.add(curChapter)
                        lastChapterWordCount = 0
                    } else if (seekPos == 0 && chapterStart != 0) {
                        /**
                         * 如果 seekPos == 0 && chapterStart != 0 表示当前block处前面有一段内容
                         * 第一种情况一定是序章 第二种情况是上一个章节的内容
                         */
                        if (toc.isEmpty()) { //如果当前没有章节，那么就是序章
                            //加入简介
                            if (chapterContent.isNotBlank()) {
                                val qyChapter = BookChapter()
                                qyChapter.title = "前言"
                                qyChapter.start = curOffset
                                qyChapter.end = matchByteStart
                                qyChapter.wordCount =
                                    StringUtils.wordCountFormat(chapterContent.length)
                                toc.add(qyChapter)
                                book.intro = if (chapterContent.length <= 500) {
                                    chapterContent
                                } else {
                                    chapterContent.substring(0, 500)
                                }
                            }
                            //创建当前章节
                            val curChapter = BookChapter()
                            curChapter.title = m.value
                            curChapter.start = matchByteStart
                            curChapter.end = curChapter.start
                            toc.add(curChapter)
                        } else { //否则就block分割之后，上一个章节的剩余内容
                            //获取上一章节
                            val lastChapter = toc.last()
                            if (volumePattern == null) {
                                lastChapter.isVolume =
                                    chapterContent.substringAfter(lastChapter.title).isBlank()
                            } else {
                                lastChapter.isVolume = volumePattern.containsMatchIn(lastChapter.title)
                            }
                            //将当前段落添加上一章去
                            lastChapter.end = matchByteStart
                            lastChapterWordCount += chapterContent.length
                            lastChapter.wordCount =
                                StringUtils.wordCountFormat(lastChapterWordCount)
                            //创建当前章节
                            val curChapter = BookChapter()
                            curChapter.title = m.value
                            curChapter.start = lastChapter.end
                            curChapter.end = curChapter.start
                            toc.add(curChapter)
                        }
                        bookWordCount += chapterContent.length
                        lastChapterWordCount = 0
                    } else {
                        if (toc.isNotEmpty()) { //获取章节内容
                            //获取上一章节
                            val lastChapter = toc.last()
                            if (volumePattern == null) {
                                lastChapter.isVolume =
                                    chapterContent.substringAfter(lastChapter.title).isBlank()
                            } else {
                                lastChapter.isVolume = volumePattern.containsMatchIn(lastChapter.title)
                            }
                            lastChapter.end = matchByteStart
                            lastChapter.wordCount =
                                StringUtils.wordCountFormat(chapterContent.length)
                            //创建当前章节
                            val curChapter = BookChapter()
                            curChapter.title = m.value
                            curChapter.start = lastChapter.end
                            curChapter.end = curChapter.start
                            toc.add(curChapter)
                        } else { //如果章节不存在则创建章节
                            val curChapter = BookChapter()
                            curChapter.title = m.value
                            curChapter.start = curOffset
                            curChapter.end = curOffset
                            curChapter.wordCount =
                                StringUtils.wordCountFormat(chapterContent.length)
                            toc.add(curChapter)
                        }
                        bookWordCount += chapterContent.length
                        lastChapterWordCount = 0
                    }
                    //设置指针偏移
                    seekPos += chapterContent.length
                }
                val wordCount = blockContent.length - seekPos
                bookWordCount += wordCount
                lastChapterWordCount += wordCount
                //block的偏移点
                curOffset += length.toLong()
                //设置上一章的结尾
                toc.lastOrNull()?.let {
                    it.end = curOffset
                    it.wordCount = StringUtils.wordCountFormat(lastChapterWordCount)
                }
            }
            // 检查最后一章是否为分卷（循环中无法检测到最后一章），并处理长章节拆分
            toc.lastOrNull()?.let { chapter ->
                if (volumePattern != null) {
                    chapter.isVolume = volumePattern.containsMatchIn(chapter.title)
                }
                //章节字数太多进行拆分
                if (book.getSplitLongChapter() && chapter.end!! - chapter.start!! > maxLengthWithToc) {
                    // 同上：整段（含标题行）交给子章，不留零长度空壳原章
                    val start = chapter.start!!
                    val end = chapter.end!!
                    val lastTitle = chapter.title
                    if (toc.isNotEmpty()) {
                        toc.removeAt(toc.lastIndex)
                    }
                    val (chapters, _) = analyzeByHeadings(start, end) ?: analyze(start, end)
                    if (chapters.lastOrNull()?.end == end) {
                        chapters.forEachIndexed { index, bookChapter ->
                            bookChapter.title = "$lastTitle(${index + 1})"
                        }
                        toc.addAll(chapters)
                    } else {
                        AppLog.put(
                            "本地TXT末章拆分覆盖不完整，已保留整章: ${book.name} $lastTitle"
                        )
                        val wholeChapter = BookChapter()
                        wholeChapter.title = lastTitle
                        wholeChapter.start = start
                        wholeChapter.end = end
                        toc.add(wholeChapter)
                    }
                }
            }
        }
        System.gc()
        System.runFinalization()
        return toc to bookWordCount
    }

    /**
     * 无规则拆分目录
     */
    private fun analyze(
        fileStart: Long = 0L, fileEnd: Long = Long.MAX_VALUE
    ): Pair<ArrayList<BookChapter>, Int> {
        val toc = arrayListOf<BookChapter>()
        var bookWordCount = 0
        val maxByteLengthWithNoToc = maxLengthWithNoTocBytes(
            charset, readSettingsGateway.currentSettings.maxLengthWithNoToc
        )
        LocalBook.getBookInputStream(book).use { bis ->
            //block的个数
            var blockPos = 0
            //加载章节
            var curOffset: Long = 0
            var chapterPos = 0
            //读取的长度
            var length = 0
            var lastChapterWordCount = 0
            val buffer = ByteArray(bufferSize)
            var bufferStart = 0
            if (fileStart == 0L) {
                bufferStart = TxtBom.readPrefix(bis, buffer)
                if (TxtBom.isUtf8Bom(buffer, bufferStart)) {
                    bufferStart = 0
                    curOffset = 3
                }
            } else {
                skipFully(bis, fileStart)
                curOffset = fileStart
                bufferStart = 0
            }
            //获取文件中的数据到buffer，直到没有数据为止
            while (fileEnd - curOffset - bufferStart > 0 && bis.read(
                    buffer, bufferStart, min(
                        (bufferSize - bufferStart).toLong(), fileEnd - curOffset - bufferStart
                    ).toInt()
                ).also { length = it } > 0
            ) {
                blockPos++
                //章节在buffer的偏移量
                var chapterOffset = 0
                //当前剩余可分配的长度
                length += bufferStart
                var strLength = length
                //分章的位置
                chapterPos = 0
                while (strLength > 0) {
                    chapterPos++
                    //是否长度超过一章
                    if (strLength > maxByteLengthWithNoToc) { //在buffer中一章的终止点
                        //寻找换行符作为终止点；UTF-16 必须按代码单元对齐
                        val lineBreak = TxtLineBreak.firstLineBreakStart(
                            buffer,
                            chapterOffset + maxByteLengthWithNoToc,
                            length,
                            charset.name(),
                        )
                        val end = if (lineBreak >= 0) lineBreak else length
                        val content = String(buffer, chapterOffset, end - chapterOffset, charset)
                        bookWordCount += content.length
                        lastChapterWordCount = content.length
                        val chapter = BookChapter()
                        chapter.title = "第${blockPos}章($chapterPos)"
                        chapter.start = toc.lastOrNull()?.end ?: curOffset
                        chapter.end = chapter.start!! + end - chapterOffset
                        chapter.wordCount = StringUtils.wordCountFormat(content.length)
                        toc.add(chapter)
                        //减去已经被分配的长度
                        strLength -= (end - chapterOffset)
                        //设置偏移的位置
                        chapterOffset = end
                    } else {
                        buffer.copyInto(buffer, 0, length - strLength, length)
                        length -= strLength
                        bufferStart = strLength
                        strLength = 0
                    }
                }
                //block的偏移点
                curOffset += length.toLong()
            }
            //设置结尾章节
            val content = String(buffer, 0, bufferStart, charset)
            bookWordCount += content.length
            if (bufferStart > 100 || toc.isEmpty()) {
                val chapter = BookChapter()
                chapter.title = "第${blockPos}章(${chapterPos})"
                chapter.start = toc.lastOrNull()?.end ?: curOffset
                chapter.end = chapter.start!! + bufferStart
                chapter.wordCount = StringUtils.wordCountFormat(content.length)
                toc.add(chapter)
            } else {
                val wordCount = lastChapterWordCount + content.length
                toc.lastOrNull()?.let {
                    it.end = it.end!! + bufferStart
                    it.wordCount = StringUtils.wordCountFormat(wordCount)
                }
            }
        }
        return toc to bookWordCount
    }

    /**
     * 超长章优先按标题二次切分；识别不到可靠子标题时返回 null，由调用方回退按字数拆。
     */
    private fun analyzeByHeadings(
        fileStart: Long,
        fileEnd: Long,
    ): Pair<ArrayList<BookChapter>, Int>? {
        val length = fileEnd - fileStart
        if (length <= 0 || length > 4L * 1024 * 1024) return null
        // UTF-16（带 BOM）逐段 toByteArray 会重复写入 BOM，字节偏移不可靠，直接回退。
        if (charset.name().uppercase() == "UTF-16") return null
        val bytes = ByteArray(length.toInt())
        var read = 0
        runCatching {
            LocalBook.getBookInputStream(book).use { bis ->
                var skipped = 0L
                val discard = ByteArray(8 * 1024)
                while (skipped < fileStart) {
                    val step = bis.skip(fileStart - skipped)
                    if (step > 0) {
                        skipped += step
                        continue
                    }
                    val n = bis.read(
                        discard, 0,
                        min(discard.size.toLong(), fileStart - skipped).toInt()
                    )
                    if (n <= 0) return@use
                    skipped += n
                }
                while (read < bytes.size) {
                    val n = bis.read(bytes, read, bytes.size - read)
                    if (n <= 0) break
                    read += n
                }
            }
        }.getOrNull() ?: return null
        if (read <= 0) return null
        val text = String(bytes, 0, read, charset)
        val rules = buildList {
            if (book.tocUrl.isNotBlank()) add(book.tocUrl)
            addAll(getTocRules().map { it.chapterRule })
        }
        val segments = TxtTocSubSplitter.split(text, rules) ?: return null

        val boundaryChars = buildList {
            segments.forEach {
                add(it.startChar)
                add(it.endChar)
            }
            add(0)
        }.distinct().sorted()
        val byteOffsets = HashMap<Int, Int>(boundaryChars.size)
        var lastChar = 0
        var lastByte = 0
        for (charIndex in boundaryChars) {
            if (charIndex > lastChar) {
                lastByte += text.substring(lastChar, charIndex).toByteArray(charset).size
                lastChar = charIndex
            }
            byteOffsets[charIndex] = lastByte
        }

        val toc = arrayListOf<BookChapter>()
        var wordCount = 0
        for (segment in segments) {
            val startByte = fileStart + (byteOffsets[segment.startChar] ?: continue)
            val endByte = fileStart + (byteOffsets[segment.endChar] ?: continue)
            if (endByte <= startByte) continue
            val content = text.substring(segment.startChar, segment.endChar)
            wordCount += content.length
            val chapter = BookChapter()
            chapter.title = segment.title
            chapter.start = startByte
            chapter.end = endByte
            chapter.wordCount = StringUtils.wordCountFormat(content.length)
            toc.add(chapter)
        }
        return if (toc.size >= 2) toc to wordCount else null
    }

    /**
     * 把无目录时章节的"字数"上限换算成 buffer 的字节长度上限。
     * 不同编码单个汉字占用的字节数不同：UTF-8 为 3 字节、GBK/GB18030 为 2 字节、
     * UTF-16 基本平面为 2 字节（代理对按 2 字节估算），其余单字节编码按 1 字节处理。
     */
    private fun maxLengthWithNoTocBytes(charset: Charset, chars: Int): Int {
        val name = charset.name().uppercase()
        val bytesPerChar = when {
            name.contains("UTF-8") -> 3
            name.startsWith("GB") -> 2
            name.contains("UTF-16") -> 2
            else -> 1
        }
        return chars * bytesPerChar
    }

    /**
     * 获取合适的目录规则
     */
    private fun getTocRule(content: String): TxtTocRule? {
        return selectTxtTocRule(
            rules = getTocRules(),
            sample = content,
            onInvalidPattern = { tocRule, error ->
                AppLog.put("TXT目录规则正则语法错误:${tocRule.name}\n$error", error)
            },
        )
    }

    /**
     * 根据章节正则查找对应的分卷正则（搜索全部规则，含已禁用的）
     */
    private fun getVolumePattern(chapterPattern: String): Regex? {
        if (chapterPattern.isBlank()) return null
        val dbRule = appDb.txtTocRuleDao.all.find { it.chapterRule == chapterPattern }
        val volumeRule = TxtTocBookDetector.volumeRuleFor(chapterPattern)
            ?: dbRule?.volumeRule
        if (volumeRule.isNullOrBlank()) return null
        return try {
            Regex(volumeRule, RegexOption.MULTILINE)
        } catch (e: PatternSyntaxException) {
            AppLog.put("TXT分卷规则正则语法错误:${dbRule?.name ?: "派生规则"}\n$e", e)
            null
        }
    }

    /**
     * 获取启用的目录规则
     */
    private fun getTocRules(): List<TxtTocRule> {
        var rules = appDb.txtTocRuleDao.enabled
        if (appDb.txtTocRuleDao.count == 0) {
            rules = DefaultData.txtTocRules.apply {
                appDb.txtTocRuleDao.insert(*this.toTypedArray())
            }.filter {
                it.enable
            }
        }
        return rules
    }

}
