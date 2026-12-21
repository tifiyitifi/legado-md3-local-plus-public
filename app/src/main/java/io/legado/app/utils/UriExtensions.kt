package io.legado.app.utils

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import androidx.fragment.app.Fragment
import io.legado.app.R
import io.legado.app.constant.AppLog
import io.legado.app.exception.NoStackTraceException
import io.legado.app.lib.permission.Permissions
import io.legado.app.lib.permission.PermissionsCompat
import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import splitties.init.appCtx
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.Charset

fun Uri.isContentScheme() = this.scheme == "content"

fun Uri.isFileScheme() = this.scheme == "file"

/**
 * Some vendors return non-persistable content Uris even in system picker flows.
 * Try to persist read/write grants separately and never throw.
 */
fun Uri.takePersistablePermissionSafely(
    context: Context,
    modeFlags: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
): Boolean {
    if (!isContentScheme()) return false
    kotlin.runCatching {
        context.contentResolver.takePersistableUriPermission(this, modeFlags)
    }.onSuccess {
        return true
    }.onFailure {
        AppLog.put("持久化读写权限失败(组合模式): $this", it)
    }
    var granted = false
    if (modeFlags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
        kotlin.runCatching {
            context.contentResolver.takePersistableUriPermission(
                this,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }.onSuccess {
            granted = true
        }.onFailure {
            AppLog.put("持久化读取权限失败: $this", it)
        }
    }
    if (modeFlags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0) {
        kotlin.runCatching {
            context.contentResolver.takePersistableUriPermission(
                this,
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }.onSuccess {
            granted = true
        }.onFailure {
            AppLog.put("持久化写入权限失败: $this", it)
        }
    }
    return granted
}

/**
 * 读取URI
 */
fun AppCompatActivity.readUri(
    uri: Uri?,
    success: (fileDoc: FileDoc, inputStream: InputStream) -> Unit
) {
    uri ?: return
    if (uri.isContentScheme()) {
        // 只把“打开流”放进 catch：success 里的导入/解析异常必须回到调用方，
        // 否则 UnsupportedTextFileException 会被吞掉，界面永远停在加载态。
        val opened = try {
            val doc = DocumentFile.fromSingleUri(this, uri)
                ?: throw NoStackTraceException("未获取到文件")
            val fileDoc = FileDoc.fromDocumentFile(doc)
            val inputStream = contentResolver.openInputStream(uri)
                ?: throw NoStackTraceException("未获取到文件")
            fileDoc to inputStream
        } catch (e: Exception) {
            e.printOnDebug()
            AppLog.put("读取Uri出错\n$e", e, true)
            if (e is SecurityException) throw e
            return
        }
        opened.second.use { inputStream ->
            success.invoke(opened.first, inputStream)
        }
        return
    }
    try {
        PermissionsCompat.Builder()
            .addPermissions(*Permissions.Group.STORAGE)
            .rationale(R.string.get_storage_per)
            .onGranted {
                RealPathUtil.getPath(this, uri)?.let { path ->
                    val file = File(path)
                    val fileDoc = FileDoc.fromFile(file)
                    FileInputStream(file).use { inputStream ->
                        success.invoke(fileDoc, inputStream)
                    }
                }
            }
            .request()
    } catch (e: Exception) {
        e.printOnDebug()
        AppLog.put("读取Uri出错\n$e", e, true)
        if (e is SecurityException) {
            throw e
        }
    }
}

/**
 * 读取URI
 */
fun Fragment.readUri(uri: Uri?, success: (fileDoc: FileDoc, inputStream: InputStream) -> Unit) {
    uri ?: return
    if (uri.isContentScheme()) {
        val opened = try {
            val doc = DocumentFile.fromSingleUri(requireContext(), uri)
                ?: throw NoStackTraceException("未获取到文件")
            val fileDoc = FileDoc.fromDocumentFile(doc)
            val inputStream = requireContext().contentResolver.openInputStream(uri)
                ?: throw NoStackTraceException("未获取到文件")
            fileDoc to inputStream
        } catch (e: Exception) {
            e.printOnDebug()
            AppLog.put("读取Uri出错\n$e", e, true)
            if (e is SecurityException) throw e
            return
        }
        opened.second.use { inputStream ->
            success.invoke(opened.first, inputStream)
        }
        return
    }
    try {
        PermissionsCompat.Builder()
            .addPermissions(*Permissions.Group.STORAGE)
            .rationale(R.string.get_storage_per)
            .onGranted {
                RealPathUtil.getPath(requireContext(), uri)?.let { path ->
                    val file = File(path)
                    val fileDoc = FileDoc.fromFile(file)
                    FileInputStream(file).use { inputStream ->
                        success.invoke(fileDoc, inputStream)
                    }
                }
            }
            .request()
    } catch (e: Exception) {
        e.printOnDebug()
        AppLog.put("读取Uri出错\n$e", e, true)
    }
}

@Throws(Exception::class)
fun Uri.readBytes(context: Context): ByteArray {
    return if (this.isContentScheme()) {
        // available() 在 content provider 上经常小于真实长度，单次 read 会截断文件。
        context.contentResolver.openInputStream(this)?.use { it.readBytes() }
            ?: throw NoStackTraceException("打开文件失败\n${this}")
    } else {
        val path = RealPathUtil.getPath(context, this)
        if (path?.isNotEmpty() == true) {
            File(path).readBytes()
        } else {
            throw NoStackTraceException("获取文件真实地址失败\n${this.path}")
        }
    }
}

@Throws(Exception::class)
fun Uri.readText(context: Context): String {
    readBytes(context).let {
        return String(it)
    }
}

@Throws(Exception::class)
fun Uri.writeBytes(
    context: Context,
    byteArray: ByteArray
): Boolean {
    if (this.isContentScheme()) {
        context.contentResolver.openOutputStream(this)?.let {
            it.write(byteArray)
            it.close()
            return true
        }
        return false
    } else {
        val path = RealPathUtil.getPath(context, this)
        if (path?.isNotEmpty() == true) {
            File(path).writeBytes(byteArray)
            return true
        }
    }
    return false
}

@Throws(Exception::class)
fun Uri.writeText(context: Context, text: String, charset: Charset = Charsets.UTF_8): Boolean {
    return writeBytes(context, text.toByteArray(charset))
}

fun Uri.writeBytes(
    context: Context,
    fileName: String,
    byteArray: ByteArray
): Boolean {
    if (this.isContentScheme()) {
        DocumentFile.fromTreeUri(context, this)?.let { pDoc ->
            DocumentUtils.createFileIfNotExist(pDoc, fileName)?.let {
                return it.uri.writeBytes(context, byteArray)
            }
        }
    } else {
        FileUtils.createFileWithReplace(path + File.separatorChar + fileName)
            .writeBytes(byteArray)
        return true
    }
    return false
}

fun Uri.inputStream(context: Context): Result<InputStream> {
    val uri = this
    return kotlin.runCatching {
        try {
            if (isContentScheme()) {
                // 不走 RealPathUtil：分身/双开、SD 卡和第三方 provider 的 content Uri
                // 不能可靠地映射成当前用户的真实路径。优先 openInputStream：它会遵守
                // AssetFileDescriptor 的 startOffset；openFileDescriptor 会丢掉这个偏移，
                // 归档条目/虚拟文档会从错误位置开始读。
                val stream = runCatching {
                    context.contentResolver.openInputStream(uri)
                }.getOrNull()
                if (stream != null) {
                    return@runCatching stream
                }
                val pfd = runCatching {
                    context.contentResolver.openFileDescriptor(uri, "r")
                }.getOrNull()
                if (pfd != null) {
                    return@runCatching ParcelFileDescriptor.AutoCloseInputStream(pfd)
                }
                throw NoStackTraceException("未获取到文件")
            } else {
                val path = RealPathUtil.getPath(context, uri)
                    ?: throw NoStackTraceException("未获取到文件")
                val file = File(path)
                if (file.exists()) {
                    return@runCatching FileInputStream(file)
                } else {
                    throw NoStackTraceException("文件不存在")
                }
            }
        } catch (e: Exception) {
            e.printOnDebug()
            AppLog.put("读取inputStream失败：${e.localizedMessage}", e)
            throw e
        }
    }
}

fun Uri.outputStream(context: Context): Result<OutputStream> {
    val uri = this
    return kotlin.runCatching {
        try {
            if (isContentScheme()) {
                return@runCatching context.contentResolver.openOutputStream(uri)
                    ?: throw NoStackTraceException("未获取到文件")
            } else {
                val path = RealPathUtil.getPath(context, uri)
                    ?: throw NoStackTraceException("未获取到文件")
                val file = File(path)
                if (file.exists()) {
                    return@runCatching FileOutputStream(file)
                } else {
                    throw NoStackTraceException("文件不存在")
                }
            }
        } catch (e: Exception) {
            e.printOnDebug()
            AppLog.put("读取inputStream失败：${e.localizedMessage}", e)
            throw e
        }
    }
}

fun Uri.toReadPfd(context: Context): Result<ParcelFileDescriptor> {
    val uri = this
    return kotlin.runCatching {
        try {
            if (isContentScheme()) {
                return@runCatching context.contentResolver.openFileDescriptor(uri, "r")
                    ?: throw NoStackTraceException("未获取到文件")
            } else {
                val path = RealPathUtil.getPath(context, uri)
                    ?: throw NoStackTraceException("未获取到文件")
                val file = File(path)
                if (file.exists()) {
                    return@runCatching ParcelFileDescriptor.open(
                        file,
                        ParcelFileDescriptor.MODE_READ_ONLY
                    )
                } else {
                    throw NoStackTraceException("文件不存在")
                }
            }


        } catch (e: Exception) {
            e.printOnDebug()
            AppLog.put("读取inputStream失败：${e.localizedMessage}", e)
            throw e
        }
    }
}

fun Uri.toWritePfd(context: Context): Result<ParcelFileDescriptor> {
    val uri = this
    return kotlin.runCatching {
        try {
            if (isContentScheme()) {
                return@runCatching context.contentResolver.openFileDescriptor(uri, "w")
                    ?: throw NoStackTraceException("未获取到文件")
            } else {
                val path = RealPathUtil.getPath(context, uri)
                    ?: throw NoStackTraceException("未获取到文件")
                val file = File(path)
                if (file.exists()) {
                    return@runCatching ParcelFileDescriptor.open(
                        file,
                        ParcelFileDescriptor.MODE_WRITE_ONLY
                    )
                } else {
                    throw NoStackTraceException("文件不存在")
                }
            }


        } catch (e: Exception) {
            e.printOnDebug()
            AppLog.put("读取inputStream失败：${e.localizedMessage}", e)
            throw e
        }
    }
}

fun Uri.toRequestBody(contentType: MediaType? = null): RequestBody {
    val uri = this
    return object : RequestBody() {
        override fun contentType() = contentType

        override fun contentLength(): Long {
            val length = uri.inputStream(appCtx).getOrThrow().available().toLong()
            return if (length > 0) length else -1
        }

        override fun writeTo(sink: BufferedSink) {
            uri.inputStream(appCtx).getOrThrow().source().use { source ->
                sink.writeAll(source)
            }
        }
    }
}

fun Uri.canRead(): Boolean {
    return appCtx.checkSelfUriPermission(
        this,
        Intent.FLAG_GRANT_READ_URI_PERMISSION
    ) == PackageManager.PERMISSION_GRANTED
}
