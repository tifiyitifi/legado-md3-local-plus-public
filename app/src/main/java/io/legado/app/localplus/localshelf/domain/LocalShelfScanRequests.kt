package io.legado.app.localplus.localshelf.domain

/**
 * 扫描请求的去重集合。
 *
 * 用户可能连续点「扫描全部源」或在多个源上重复点重扫；同一个源只应排队一次。
 * 正在运行的任务也算在集合里，结束后才能再次入队。
 */
class LocalShelfScanRequests {

    private val pending = LinkedHashSet<String>()

    @Synchronized
    fun enqueue(sourceId: String): Boolean = pending.add(sourceId)

    @Synchronized
    fun finish(sourceId: String) {
        pending.remove(sourceId)
    }

    @Synchronized
    fun contains(sourceId: String): Boolean = sourceId in pending

    @Synchronized
    fun size(): Int = pending.size

    /** 清空排队请求并返回被丢弃的源 id，用于「取消所有扫描」。 */
    @Synchronized
    fun clear(): List<String> {
        val dropped = pending.toList()
        pending.clear()
        return dropped
    }
}
