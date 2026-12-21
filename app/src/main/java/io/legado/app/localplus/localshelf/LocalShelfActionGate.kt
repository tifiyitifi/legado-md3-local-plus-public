package io.legado.app.localplus.localshelf

/**
 * 以条目为粒度的动作门闩。
 *
 * 「加入书架」会解析文件、导入 Book 并刷新列表，耗时足以让用户重复点击；
 * 同一 `sourceId:path` 在飞行中时直接忽略后续意图，避免并行导入与重复提示。
 */
class LocalShelfActionGate {

    private val inFlight = mutableSetOf<String>()

    @Synchronized
    fun tryStart(key: String): Boolean = inFlight.add(key)

    @Synchronized
    fun finish(key: String) {
        inFlight.remove(key)
    }

    @Synchronized
    fun isRunning(key: String): Boolean = key in inFlight
}
