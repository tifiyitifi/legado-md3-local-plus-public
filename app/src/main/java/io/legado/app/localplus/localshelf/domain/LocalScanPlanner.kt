package io.legado.app.localplus.localshelf.domain

/** 一次成功 listing 中看到的直接子项。 */
data class LocalScannedChild(
    val path: String,
    val name: String,
    val kind: LocalEntryKind,
    val size: Long,
    val modifiedAt: Long,
    val format: String?,
)

/** 索引里已存的直接子项（只保留 diff 需要的字段）。 */
data class LocalExistingChild(
    val path: String,
    val name: String,
    val kind: LocalEntryKind,
    val size: Long,
    val modifiedAt: Long,
    val format: String?,
    val isPresent: Boolean = true,
)

/**
 * 同一目录内被判定为「改名」的一对路径。
 *
 * 改名不改变文件内容，因此保留原索引行（以及它的 `bookUrl`），只重写位置字段，
 * 已打开书籍的阅读进度才不会丢。
 */
data class LocalRename(
    val oldPath: String,
    val oldName: String,
    val newPath: String,
    val newName: String,
)

data class LocalScanPlan(
    val upserts: List<LocalScannedChild>,
    val missingFiles: List<String>,
    val missingDirs: List<String>,
    val renames: List<LocalRename> = emptyList(),
)

/**
 * 扫描写回时决定索引行最终使用的 kind。
 *
 * [LocalEntryClassifier] 只能按目录名把目录归为 DIR，看不到扫描阶段才识别的
 * MANGA_DIR；重新扫描父目录时不能把已识别的漫画目录降级回 DIR，否则会丢失
 * 漫画身份和已物化 Book 的链接。
 */
fun effectiveEntryKind(oldKind: String?, freshKind: LocalEntryKind): String =
    if (oldKind == LocalEntryKind.MANGA_DIR.name && freshKind == LocalEntryKind.DIR) {
        LocalEntryKind.MANGA_DIR.name
    } else {
        freshKind.name
    }

/**
 * 单目录增量 diff。
 *
 * 目录的 modified time 会随子项变化而变化，但目录行本身不需要因为 mtime 重写；
 * 文件只在 size / mtime / 格式变化时写回。缺失的目录交给调用方做整棵子树软失效。
 *
 * 除新增/缺失外，还会把「同一目录里一个文件消失、另一个文件出现，且大小、修改时间、
 * 格式完全一致」判定为改名，交给调用方原地改路径而不是软失效 + 插新行。
 * 修改时间为 0（provider 不提供）时不做改名判定，避免把两个同尺寸文件错配。
 */
fun planLocalScan(
    existing: List<LocalExistingChild>,
    fresh: List<LocalScannedChild>,
): LocalScanPlan {
    val existingByName = existing.associateBy { it.name }
    val freshByName = fresh.associateBy { it.name }

    val missingFiles = ArrayList<LocalExistingChild>()
    val missingDirs = ArrayList<String>()
    for (row in existing) {
        if (freshByName.containsKey(row.name)) continue
        // 已经失效的旧行不能参与改名配对：它可能是上一轮留下、文件早已不存在的记录。
        // 新文件必须走 upserts，不能继承旧行的 bookUrl / 阅读进度。
        if (!row.isPresent) continue
        if (row.kind == LocalEntryKind.DIR) missingDirs.add(row.path) else missingFiles.add(row)
    }

    val upserts = ArrayList<LocalScannedChild>()
    val newFiles = ArrayList<LocalScannedChild>()
    for (child in fresh) {
        val row = existingByName[child.name]
        if (row == null) {
            upserts.add(child)
            if (child.kind != LocalEntryKind.DIR) newFiles.add(child)
            continue
        }
        if (row.kind != child.kind) {
            if (row.kind == LocalEntryKind.DIR) missingDirs.add(row.path)
            upserts.add(child)
            continue
        }
        // 之前被标记失效、这次又出现了：必须写回 isPresent=1。
        if (!row.isPresent) {
            upserts.add(child)
            continue
        }
        if (child.kind == LocalEntryKind.DIR) continue
        if (row.size != child.size || row.modifiedAt != child.modifiedAt || row.format != child.format) {
            upserts.add(child)
        }
    }

    val renames = ArrayList<LocalRename>()
    if (missingFiles.isNotEmpty() && newFiles.isNotEmpty()) {
        val pairedOldPaths = HashSet<String>()
        val pairedNewPaths = HashSet<String>()
        for (gone in missingFiles) {
            if (gone.size <= 0 || gone.modifiedAt <= 0) continue
            val candidate = newFiles.firstOrNull { fresh ->
                fresh.path !in pairedNewPaths &&
                    fresh.kind == gone.kind &&
                    fresh.size == gone.size &&
                    fresh.modifiedAt == gone.modifiedAt &&
                    fresh.format == gone.format
            } ?: continue
            pairedOldPaths.add(gone.path)
            pairedNewPaths.add(candidate.path)
            renames.add(
                LocalRename(
                    oldPath = gone.path,
                    oldName = gone.name,
                    newPath = candidate.path,
                    newName = candidate.name,
                )
            )
        }
        if (renames.isNotEmpty()) {
            upserts.removeAll { it.path in pairedNewPaths }
            missingFiles.removeAll { it.path in pairedOldPaths }
        }
    }

    return LocalScanPlan(
        upserts = upserts,
        missingFiles = missingFiles.map { it.path },
        missingDirs = missingDirs,
        renames = renames,
    )
}

/**
 * listing 失败时返回 null，调用方不得据此做任何软失效。
 */
fun planLocalScan(
    listingSucceeded: Boolean,
    existing: List<LocalExistingChild>,
    fresh: List<LocalScannedChild>,
): LocalScanPlan? {
    if (!listingSucceeded) return null
    return planLocalScan(existing, fresh)
}

/** 已有子项的目录被成功列出为空时，本次扫描应如何处理。 */
enum class EmptyListingOutcome {
    /** 授权失效：保留索引并报告需要重新授权。 */
    FORBIDDEN,

    /** 目录不存在/不可读：保留索引并报告读取失败。 */
    UNREADABLE,

    /** 第一次空结果：只记为可疑，保留索引，等下一次扫描确认。 */
    KEEP_SUSPECT,

    /** 权限有效且连续第二次为空：确认文件已被删除，允许把旧行标为缺失。 */
    CONFIRM_ABSENT,
}

/**
 * SAF provider 抖动或授权失效都可能返回空 cursor，此时 [planLocalScan] 会把所有旧行
 * 判成 missing。已有子项的目录出现空结果时，第一次只记为可疑；权限有效且目录仍存在，
 * 下一次扫描仍为空才确认缺失。这样既能清掉真实删除，也不会被一次空 cursor 清空整层索引。
 */
fun emptyListingOutcome(
    permissionValid: Boolean,
    directoryExists: Boolean,
    alreadySuspected: Boolean,
): EmptyListingOutcome = when {
    !permissionValid -> EmptyListingOutcome.FORBIDDEN
    !directoryExists -> EmptyListingOutcome.UNREADABLE
    alreadySuspected -> EmptyListingOutcome.CONFIRM_ABSENT
    else -> EmptyListingOutcome.KEEP_SUSPECT
}
