package io.legado.app.localplus.localshelf.domain

/**
 * 扫描剩余时间的纯计算。
 *
 * 只在样本足够时给估算，避免扫描刚开始时用一两个目录的耗时线性外推，
 * 让 ETA 在几十秒内剧烈跳动。
 */
object LocalShelfScanEta {

    const val MIN_SAMPLES = 20

    /**
     * @param scannedDirs 本次扫描已完成的目录数
     * @param totalDirs 预计目录总数（历史值与本轮发现值取大）
     * @param startedAt 本轮开始时间，毫秒
     * @param now 当前时间，毫秒
     * @return 预计剩余毫秒；样本不足或已完成时返回 null
     */
    fun remainingMillis(
        scannedDirs: Int,
        totalDirs: Int,
        startedAt: Long,
        now: Long,
    ): Long? {
        if (scannedDirs < MIN_SAMPLES) return null
        if (totalDirs <= scannedDirs) return null
        if (startedAt <= 0 || now <= startedAt) return null
        val elapsed = now - startedAt
        val perDir = elapsed.toDouble() / scannedDirs
        return ((totalDirs - scannedDirs) * perDir).toLong().coerceAtLeast(0)
    }
}
