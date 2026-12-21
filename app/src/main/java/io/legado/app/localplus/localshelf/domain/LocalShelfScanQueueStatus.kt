package io.legado.app.localplus.localshelf.domain

/**
 * 扫描队列的状态值。
 *
 * 队列把「哪一层还没扫描」持久化到索引库，进程被杀后可以只补扫未完成目录，
 * 而不是从源根重头再来。`DONE` 只表示本次扫描会话里这一层已经完成。
 */
object LocalShelfScanQueueStatus {
    const val PENDING = "pending"
    const val SCANNING = "scanning"
    const val DONE = "done"
    const val ERROR = "error"
}
