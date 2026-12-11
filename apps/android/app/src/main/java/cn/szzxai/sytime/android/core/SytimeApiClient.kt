package cn.szzxai.sytime.android.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.roundToInt

class ApiError(
    val status: Int,
    val payload: JsonValue,
) : Exception(resolveMessage(status, payload)) {
    companion object {
        private val hanRegex = Regex("\\p{IsHan}")

        private fun resolveMessage(status: Int, payload: JsonValue): String {
            val raw = payload.text("message", payload.text("error"))
            if (raw.isNotEmpty() && hanRegex.containsMatchIn(raw)) return raw
            return when (status) {
                401 -> "登录已过期，请重新登录"
                403 -> "你没有权限执行此操作"
                404 -> "内容不存在或已被删除"
                409 -> "内容已变化或已有待审核申请，请刷新查看"
                413 -> "图片太大，请选择较小的图片"
                429 -> "操作太频繁，请稍后重试"
                else -> if (status > 0) "服务暂时不可用，请稍后重试（$status）" else "暂时无法连接拾光酥糕，请稍后重试"
            }
        }
    }
}

class SytimeApiClient(
    initialBaseUrl: String,
    client: OkHttpClient? = null,
) {
    @Volatile
    var baseUrl: String = initialBaseUrl

    @Volatile
    var token: String? = null

    @Volatile
    var onUnauthorized: (() -> Unit)? = null

    private val imageCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    val httpClient: OkHttpClient = client ?: OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun resolveUrl(path: String): HttpUrl {
        val base = baseUrl.toHttpUrlOrNull()
            ?: throw ApiError(0, JsonValue.ofStrings(mapOf("error" to "暂时无法连接拾光酥糕，请稍后重试")))
        if (!path.startsWith("/") || path.startsWith("//")) {
            throw ApiError(0, JsonValue.ofStrings(mapOf("error" to "暂时无法连接拾光酥糕，请稍后重试")))
        }
        val resolved = base.resolve(path)
            ?: throw ApiError(0, JsonValue.ofStrings(mapOf("error" to "暂时无法连接拾光酥糕，请稍后重试")))
        if (resolved.scheme != base.scheme || resolved.host != base.host || resolved.port != base.port) {
            throw ApiError(0, JsonValue.ofStrings(mapOf("error" to "暂时无法连接拾光酥糕，请稍后重试")))
        }
        return resolved
    }

    suspend fun request(
        path: String,
        method: String = "GET",
        body: JsonValue? = null,
        authenticated: Boolean = true,
    ): JsonValue = withContext(Dispatchers.IO) {
        val url = resolveUrl(path)
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")

        val requestBody = when {
            body != null -> body.toJsonString().toRequestBody(JSON_MEDIA_TYPE)
            method == "POST" || method == "PUT" || method == "PATCH" -> ByteArray(0).toRequestBody(null)
            else -> null
        }
        reqBuilder.method(method, requestBody)
        execute(reqBuilder, authenticated)
    }

    suspend fun upload(
        path: String,
        fields: Map<String, String>,
        image: ByteArray? = null,
        imageField: String = "image",
        method: String = "POST",
    ): JsonValue = withContext(Dispatchers.IO) {
        if (image != null && image.size > MAX_IMAGE_BYTES) {
            throw ApiError(413, JsonValue.NULL)
        }
        val url = resolveUrl(path)
        val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
        for ((key, value) in fields.toSortedMap()) {
            multipart.addFormDataPart(key, value)
        }
        if (image != null) {
            multipart.addFormDataPart(
                imageField,
                "photo.jpg",
                image.toRequestBody(JPEG_MEDIA_TYPE),
            )
        }
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .method(method, multipart.build())
        execute(reqBuilder, authenticated = true)
    }

    suspend fun fetchImage(path: String): Bitmap? = withContext(Dispatchers.IO) {
        if (path.isBlank()) return@withContext null
        if (path.startsWith("data:image/")) {
            val comma = path.indexOf(',')
            if (comma <= 0) return@withContext null
            val bytes = runCatching { Base64.decode(path.substring(comma + 1), Base64.DEFAULT) }.getOrNull()
                ?: return@withContext null
            return@withContext BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
        val cacheKey = "$baseUrl|$path"
        imageCache.get(cacheKey)?.let { return@withContext it }

        val url = runCatching { resolveUrl(path) }.getOrNull() ?: return@withContext null
        val reqBuilder = Request.Builder().url(url)
        token?.let { reqBuilder.header("Authorization", "Bearer $it") }
        runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val bytes = response.body?.bytes() ?: return@withContext null
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
                imageCache.put(cacheKey, bitmap)
                bitmap
            }
        }.getOrNull()
    }

    fun clearImageCache() {
        imageCache.evictAll()
    }

    data class DownloadedFile(
        val file: File,
        val sizeBytes: Long,
        val sha256: String,
    )

    suspend fun downloadFile(
        path: String,
        destination: File,
        expectedSha256: String? = null,
        maxBytes: Long = MAX_DOWNLOAD_BYTES,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): DownloadedFile = withContext(Dispatchers.IO) {
        val initialUrl = resolveUrl(path)
        val downloadClient = httpClient.newBuilder()
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        var currentRequest = Request.Builder()
            .url(initialUrl)
            .get()
            .build()
        var redirects = 0

        val parentDir = destination.parentFile
        if (parentDir != null && !parentDir.exists()) {
            parentDir.mkdirs()
        }
        val partFile = File(parentDir, "${destination.name}.part")
        if (partFile.exists()) {
            partFile.delete()
        }

        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val call = downloadClient.newCall(currentRequest)
                val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                    if (cause != null) call.cancel()
                }
                val response = try {
                    call.execute()
                } catch (e: IOException) {
                    currentCoroutineContext().ensureActive()
                    throw ApiError(0, JsonValue.ofStrings(mapOf("error" to "下载失败，请检查网络连接后重试")))
                }
                try {
                    response.use { res ->
                        if (res.code in setOf(301, 302, 303, 307, 308) && redirects < 3) {
                            val location = res.header("Location")
                            val nextUrl = location?.let { currentRequest.url.resolve(it) }
                            if (
                                nextUrl != null &&
                                nextUrl.scheme == currentRequest.url.scheme &&
                                nextUrl.host == currentRequest.url.host &&
                                nextUrl.port == currentRequest.url.port
                            ) {
                                redirects++
                                currentRequest = currentRequest.newBuilder().url(nextUrl).build()
                                return@use
                            }
                            throw ApiError(502, JsonValue.ofStrings(mapOf("error" to "拒绝跨站下载重定向，请检查服务器地址")))
                        }

                        if (res.code !in 200..299) {
                            throw ApiError(
                                res.code,
                                JsonValue.ofStrings(mapOf("error" to "安装包下载失败（HTTP ${res.code}）")),
                            )
                        }

                        val body = res.body
                            ?: throw ApiError(502, JsonValue.ofStrings(mapOf("error" to "服务器未返回安装包内容")))
                        val totalBytes = body.contentLength()
                        if (totalBytes > maxBytes) {
                            throw ApiError(413, JsonValue.ofStrings(mapOf("error" to "安装包体积超出允许上限")))
                        }

                        val digest = MessageDigest.getInstance("SHA-256")
                        val buffer = ByteArray(16 * 1024)
                        var bytesRead = 0L
                        var lastReportedBytes = 0L
                        var lastReportedAt = 0L

                        onProgress(0L, totalBytes)

                        body.byteStream().use { input ->
                            FileOutputStream(partFile).use { output ->
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = try {
                                        input.read(buffer)
                                    } catch (e: IOException) {
                                        currentCoroutineContext().ensureActive()
                                        throw ApiError(0, JsonValue.ofStrings(mapOf("error" to "下载中断，请检查网络后重试")))
                                    }
                                    if (read == -1) break
                                    bytesRead += read
                                    if (bytesRead > maxBytes) {
                                        throw ApiError(413, JsonValue.ofStrings(mapOf("error" to "安装包体积超出允许上限")))
                                    }
                                    output.write(buffer, 0, read)
                                    digest.update(buffer, 0, read)

                                    val now = System.currentTimeMillis()
                                    if (bytesRead - lastReportedBytes >= 64 * 1024 || now - lastReportedAt >= 80L) {
                                        lastReportedBytes = bytesRead
                                        lastReportedAt = now
                                        onProgress(bytesRead, totalBytes)
                                    }
                                }
                                output.fd.sync()
                            }
                        }

                        if (bytesRead <= 0L) {
                            throw ApiError(502, JsonValue.ofStrings(mapOf("error" to "下载的安装包为空，请重试")))
                        }
                        if (totalBytes > 0L && bytesRead != totalBytes) {
                            throw ApiError(502, JsonValue.ofStrings(mapOf("error" to "安装包下载不完整，请重试")))
                        }
                        onProgress(bytesRead, if (totalBytes > 0L) totalBytes else bytesRead)

                        val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                        val expected = expectedSha256?.trim()?.lowercase().orEmpty()
                        if (expected.isNotEmpty() && actualSha256 != expected) {
                            throw ApiError(502, JsonValue.ofStrings(mapOf("error" to "安装包校验失败，文件可能已损坏，请重试")))
                        }

                        if (destination.exists()) {
                            destination.delete()
                        }
                        if (!partFile.renameTo(destination)) {
                            partFile.copyTo(destination, overwrite = true)
                            partFile.delete()
                        }
                        return@withContext DownloadedFile(
                            file = destination,
                            sizeBytes = bytesRead,
                            sha256 = actualSha256,
                        )
                    }
                } finally {
                    cancelHandle?.dispose()
                }
            }
            throw ApiError(502, JsonValue.ofStrings(mapOf("error" to "下载未完成，请重试")))
        } catch (e: CancellationException) {
            partFile.delete()
            throw e
        } catch (e: Exception) {
            partFile.delete()
            throw e
        }
    }

    private fun execute(builder: Request.Builder, authenticated: Boolean): JsonValue {
        val sentToken = if (authenticated) token else null
        if (!sentToken.isNullOrEmpty()) {
            builder.header("Authorization", "Bearer $sentToken")
        }
        val initialRequest = builder.build()
        var currentRequest = initialRequest
        var redirects = 0

        while (true) {
            val response = try {
                httpClient.newCall(currentRequest).execute()
            } catch (e: IOException) {
                throw ApiError(0, JsonValue.ofStrings(mapOf("error" to "网络连接失败，请检查网络后重试")))
            }
            response.use { res ->
                if (res.code in setOf(301, 302, 303, 307, 308) && redirects < 3) {
                    val location = res.header("Location")
                    val nextUrl = location?.let { currentRequest.url.resolve(it) }
                    if (
                        nextUrl != null &&
                        nextUrl.scheme == currentRequest.url.scheme &&
                        nextUrl.host == currentRequest.url.host &&
                        nextUrl.port == currentRequest.url.port
                    ) {
                        redirects++
                        currentRequest = currentRequest.newBuilder().url(nextUrl).build()
                        continue
                    }
                    throw ApiError(502, JsonValue.ofStrings(mapOf("error" to "拒绝跨站重定向，请检查连接地址")))
                }
                val rawBody = res.body?.string().orEmpty()
                val payload = JsonValue.parse(rawBody)
                if (res.code !in 200..299) {
                    if (res.code == 401 && sentToken != null && token == sentToken) {
                        onUnauthorized?.invoke()
                    }
                    throw ApiError(res.code, payload)
                }
                if (payload.isNull) {
                    throw ApiError(502, JsonValue.ofStrings(mapOf("error" to "服务器响应格式不正确，请检查连接地址")))
                }
                return payload
            }
        }
    }

    companion object {
        const val MAX_IMAGE_BYTES = 2 * 1024 * 1024
        const val MAX_DOWNLOAD_BYTES = 200L * 1024L * 1024L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val JPEG_MEDIA_TYPE = "image/jpeg".toMediaType()

        fun path(basePath: String, query: Map<String, String>): String {
            val entries = query.entries
                .filter { it.value.isNotEmpty() }
                .sortedBy { it.key }
            if (entries.isEmpty()) return basePath
            val encoded = entries.joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
            }
            return "$basePath?$encoded"
        }

        suspend fun compressUriToJpeg(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw ApiError(0, JsonValue.ofStrings(mapOf("error" to "这张图片无法读取，请重新选择")))
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                ?: throw ApiError(0, JsonValue.ofStrings(mapOf("error" to "不支持的图片格式或文件已损坏")))

            val maxDim = maxOf(decoded.width, decoded.height)
            val ratio = min(1f, 1600f / maxOf(1, maxDim))
            val outW = maxOf(1, (decoded.width * ratio).roundToInt())
            val outH = maxOf(1, (decoded.height * ratio).roundToInt())

            val outputBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(outputBitmap)
            canvas.drawColor(Color.WHITE)
            val scaled = if (outW != decoded.width || outH != decoded.height) {
                Bitmap.createScaledBitmap(decoded, outW, outH, true)
            } else {
                decoded
            }
            canvas.drawBitmap(scaled, 0f, 0f, null)
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()

            val stream = ByteArrayOutputStream()
            outputBitmap.compress(Bitmap.CompressFormat.JPEG, 78, stream)
            outputBitmap.recycle()
            val jpeg = stream.toByteArray()
            if (jpeg.size > MAX_IMAGE_BYTES) {
                throw ApiError(413, JsonValue.NULL)
            }
            jpeg
        }
    }
}
