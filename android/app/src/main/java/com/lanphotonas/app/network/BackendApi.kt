package com.lanphotonas.app.network

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.IOException
import java.nio.ByteBuffer
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Interceptor
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.coroutineContext
import com.lanphotonas.app.i18n.RuntimeI18n

object ApiPaths {
    const val CHECK_HASHES = "/api/media/check_hashes"
    const val UPLOAD_INIT = "/api/upload/init"
    const val UPLOAD_CHUNK = "/api/upload/chunk"
    const val UPLOAD_COMPLETE = "/api/upload/complete"
    const val HEALTH = "/api/health"
    const val TIMELINE = "/api/media/timeline"
    const val FOLDERS = "/api/media/folders"
    const val RULES = "/api/rules"
    const val AUTH_USERS = "/api/auth/users"
    const val AUTH_LOGIN = "/api/auth/login"
    const val LICENSE_STATUS = "/api/license/status"
}

class BackendApi(
    private val contentResolver: ContentResolver,
    private val authStore: AuthStore,
    connectionManager: ConnectionManager,
    private val client: OkHttpClient = defaultClient(
        authStore,
        connectionManager,
    ),
) {
    suspend fun listUsers(baseUrl: String): List<AuthUser> {
        val request = Request.Builder()
            .url(resolveUrl(baseUrl, ApiPaths.AUTH_USERS))
            .get()
            .build()
        val array = JSONArray(executeForText(request))
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                add(
                    AuthUser(
                        id = item.getLong("id"),
                        username = item.getString("username"),
                        displayName = item.getString("display_name"),
                        isAdmin = item.optBoolean("is_admin", false),
                    ),
                )
            }
        }
    }

    suspend fun login(
        baseUrl: String,
        username: String,
        password: String,
    ): LoginResponseDto {
        val payload = JSONObject()
            .put("username", username)
            .put("password", password)
        val request = Request.Builder()
            .url(resolveUrl(baseUrl, ApiPaths.AUTH_LOGIN))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val json = JSONObject(executeForText(request))
        val userJson = json.getJSONObject("user")
        return LoginResponseDto(
            accessToken = json.getString("access_token"),
            user = AuthUser(
                id = userJson.getLong("id"),
                username = userJson.getString("username"),
                displayName = userJson.getString("display_name"),
                isAdmin = userJson.optBoolean("is_admin", false),
            ),
        )
    }

    suspend fun health(baseUrl: String): Boolean {
        val request = Request.Builder()
            .url(resolveUrl(baseUrl, ApiPaths.HEALTH))
            .get()
            .build()
        val body = executeForText(request)
        return runCatching {
            JSONObject(body).optString("status") == "ok"
        }.getOrDefault(false)
    }

    suspend fun getLicenseStatus(baseUrl: String): ServerLicenseStatus {
        val request = Request.Builder()
            .url(resolveUrl(baseUrl, ApiPaths.LICENSE_STATUS))
            .get()
            .build()
        val json = JSONObject(executeForText(request))
        return ServerLicenseStatus(
            isPro = json.optBoolean("is_pro", false),
            licenseId = json.optString("license_id").takeIf {
                it.isNotBlank() && !json.isNull("license_id")
            },
            tier = json.optString("tier", "FREE"),
            trialLimit = json.optInt("trial_limit", 100),
            currentCount = json.optInt("current_count", 0),
        )
    }

    suspend fun checkHashes(
        baseUrl: String,
        hashes: Collection<String>,
    ): Set<String> {
        require(hashes.isNotEmpty()) { "hashes cannot be empty" }
        val payload = JSONObject().put(
            "hashes",
            JSONArray(hashes.map(String::lowercase).distinct()),
        )
        val request = Request.Builder()
            .url(resolveUrl(baseUrl, ApiPaths.CHECK_HASHES))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val body = executeForText(request)
        val array = JSONObject(body).optJSONArray("completed_hashes")
            ?: JSONArray()
        return buildSet {
            for (index in 0 until array.length()) {
                val hash = array.optString(index)
                if (hash.isNotBlank()) add(hash.lowercase())
            }
        }
    }

    suspend fun getTimeline(
        baseUrl: String,
        page: Int = 1,
        pageSize: Int = 200,
        folderName: String? = null,
    ): TimelinePageDto {
        val urlBuilder = resolveUrl(baseUrl, ApiPaths.TIMELINE)
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("page", page.toString())
            .addQueryParameter("page_size", pageSize.toString())
        authStore.session.value?.user?.id?.let { accountId ->
            urlBuilder.addQueryParameter("user_id", accountId.toString())
        }
        folderName?.trim()?.takeIf { it.isNotBlank() }?.let {
            urlBuilder.addQueryParameter("folder_name", it)
        }
        val url = urlBuilder.build()
        val body = executeForText(Request.Builder().url(url).get().build())
        val json = JSONObject(body)
        val itemsJson = json.optJSONArray("items") ?: JSONArray()
        val items = buildList {
            for (index in 0 until itemsJson.length()) {
                val item = itemsJson.optJSONObject(index) ?: continue
                add(parseMediaItem(item))
            }
        }
        return TimelinePageDto(
            items = items,
            total = json.optInt("total"),
            page = json.optInt("page", page),
            pageSize = json.optInt("page_size", pageSize),
            totalPages = json.optInt("total_pages"),
        )
    }

    suspend fun getAllTimeline(
        baseUrl: String,
        pageSize: Int = 200,
        maxItems: Int = 50_000,
    ): List<MediaItemDto> {
        val all = mutableListOf<MediaItemDto>()
        var page = 1
        var totalPages = 1
        while (page <= totalPages && all.size < maxItems) {
            coroutineContext.ensureActive()
            val response = getTimeline(baseUrl, page, pageSize)
            all += response.items
            totalPages = response.totalPages
            if (response.items.isEmpty()) break
            page += 1
        }
        return all.distinctBy { it.fileHash }.take(maxItems)
    }

    suspend fun getMediaFolders(baseUrl: String): List<MediaFolderDto> {
        val urlBuilder = resolveUrl(baseUrl, ApiPaths.FOLDERS).toHttpUrl().newBuilder()
        authStore.session.value?.user?.id?.let { accountId ->
            urlBuilder.addQueryParameter("user_id", accountId.toString())
        }
        val request = Request.Builder()
            .url(urlBuilder.build())
            .get()
            .build()
        val jsonArray = JSONArray(executeForText(request))
        return buildList {
            for (index in 0 until jsonArray.length()) {
                val item = jsonArray.optJSONObject(index) ?: continue
                add(
                    MediaFolderDto(
                        folderName = item.getString("folder_name"),
                        coverMediaId = item.getLong("cover_media_id"),
                        coverThumbUrl = authStore.authorizedAssetUrl(
                            item.getString("cover_thumb_url"),
                        ),
                        coverMediaType = item.getString("cover_media_type"),
                        mediaCount = item.getInt("media_count"),
                        totalSize = item.getLong("total_size"),
                        storageLocation = item.getString("storage_location"),
                        macLocalCount = item.getInt("mac_local_count"),
                        externalDiskCount = item.getInt("external_disk_count"),
                    ),
                )
            }
        }
    }

    suspend fun getFolderTimeline(
        baseUrl: String,
        folderName: String,
    ): List<MediaItemDto> {
        val all = mutableListOf<MediaItemDto>()
        var page = 1
        var totalPages = 1
        while (page <= totalPages) {
            coroutineContext.ensureActive()
            val response = getTimeline(
                baseUrl = baseUrl,
                page = page,
                pageSize = 200,
                folderName = folderName,
            )
            all += response.items
            totalPages = response.totalPages
            if (response.items.isEmpty()) break
            page += 1
        }
        return all
    }

    suspend fun createArchiveRule(
        baseUrl: String,
        rule: ArchiveRuleCreate,
    ): ArchiveRuleDto {
        val payload = JSONObject()
            .put("folder_name", rule.folderName)
            .put("start_date", rule.startDate)
            .put("end_date", rule.endDate)
            .put("apply_immediately", rule.applyImmediately)
        val request = Request.Builder()
            .url(resolveUrl(baseUrl, ApiPaths.RULES))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val json = JSONObject(executeForText(request))
        return ArchiveRuleDto(
            id = json.getLong("id"),
            folderName = json.getString("folder_name"),
            startDate = json.getString("start_date"),
            endDate = json.getString("end_date"),
            createdAt = json.getString("created_at"),
        )
    }

    suspend fun initializeUpload(
        baseUrl: String,
        requestData: UploadInitRequest,
    ): UploadInitResponse {
        val payload = JSONObject()
            .put("file_hash", requestData.fileHash.lowercase())
            .put("file_name", requestData.fileName)
            .put("total_size", requestData.totalSize)
            .put("chunk_size", requestData.chunkSize)
        requestData.takenAtMillis
            ?.takeIf { it > 0L }
            ?.let { payload.put("taken_at", Instant.ofEpochMilli(it).toString()) }

        val request = Request.Builder()
            .url(resolveUrl(baseUrl, ApiPaths.UPLOAD_INIT))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val body = executeForText(request)
        val json = JSONObject(body)
        val uploaded = json.optJSONArray("uploaded_chunks") ?: JSONArray()
        return UploadInitResponse(
            status = json.optString("status"),
            mediaId = json.optLong("media_id").takeIf { json.has("media_id") },
            taskId = json.optString("task_id").takeIf { it.isNotBlank() },
            uploadedChunks = buildSet {
                for (index in 0 until uploaded.length()) {
                    val chunk = uploaded.optInt(index, -1)
                    if (chunk >= 0) add(chunk)
                }
            },
        )
    }

    suspend fun uploadChunk(
        baseUrl: String,
        taskId: String,
        chunkIndex: Int,
        contentUri: Uri,
        offset: Long,
        length: Long,
        mimeType: String?,
    ) {
        val fileBody = ContentUriRangeRequestBody(
            contentResolver = contentResolver,
            uri = contentUri,
            offset = offset,
            length = length,
            mediaType = mimeType ?: DEFAULT_BINARY_TYPE,
        )
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("task_id", taskId)
            .addFormDataPart("chunk_index", chunkIndex.toString())
            .addFormDataPart("file", "chunk-$chunkIndex.part", fileBody)
            .build()
        val request = Request.Builder()
            .url(resolveUrl(baseUrl, ApiPaths.UPLOAD_CHUNK))
            .post(multipart)
            .build()
        executeForText(request)
    }

    suspend fun completeUpload(
        baseUrl: String,
        taskId: String,
    ): UploadCompleteResponse {
        val form = FormBody.Builder()
            .add("task_id", taskId)
            .build()
        val request = Request.Builder()
            .url(resolveUrl(baseUrl, ApiPaths.UPLOAD_COMPLETE))
            .post(form)
            .build()
        val body = executeForText(request)
        val json = JSONObject(body)
        return UploadCompleteResponse(
            mediaId = json.optLong("media_id").takeIf { json.has("media_id") }
                ?: throw IllegalStateException("complete response has no media_id"),
            fileHash = json.optString("file_hash"),
        )
    }

    private suspend fun executeForText(request: Request): String {
        val response = execute(request)
        return response.use {
            val text = withContext(Dispatchers.IO) {
                response.body?.string().orEmpty()
            }
            if (!response.isSuccessful) {
                throw LanPhotoApiException(
                    statusCode = response.code,
                    responseBody = text,
                    message = extractErrorMessage(response.code, text),
                    errorCode = extractErrorCode(text),
                )
            }
            text
        }
    }

    private suspend fun execute(request: Request): Response =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, error: IOException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(error)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (continuation.isActive) {
                            continuation.resume(response)
                        } else {
                            response.close()
                        }
                    }
                },
            )
        }

    private fun extractErrorMessage(statusCode: Int, body: String): String {
        val parsed = runCatching { JSONObject(body) }.getOrNull()
        val detail = parsed?.optString("detail").orEmpty()
        if (detail.isNotBlank()) return detail
        val error = parsed?.optString("error").orEmpty()
        if (error == "disk_offline") {
            val disk = parsed?.optString("disk_name").orEmpty()
            return RuntimeI18n.format(
                "media.diskNotConnected",
                "name" to disk.ifBlank { RuntimeI18n.get("viewer.mobileDisk") },
            )
        }
        if (error == "trial_limit_reached") {
            return RuntimeI18n.get("error.trialLimit")
        }
        if (error == "pro_feature_required") {
            return RuntimeI18n.get("error.proFeature")
        }
        val message = parsed?.optString("message").orEmpty()
        if (message.isNotBlank()) return message
        if (error.isNotBlank()) return error
        return RuntimeI18n.format("error.httpStatus", "status" to statusCode)
    }

    private fun extractErrorCode(body: String): String? =
        runCatching { JSONObject(body).optString("error") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }

    private fun parseMediaItem(json: JSONObject): MediaItemDto = MediaItemDto(
        id = json.getLong("id"),
        fileHash = json.getString("file_hash"),
        fileName = json.getString("file_name"),
        mediaType = json.getString("media_type"),
        takenAt = json.getString("taken_at"),
        width = json.optInt("width"),
        height = json.optInt("height"),
        duration = json.optDouble("duration", 0.0),
        storageType = json.getString("storage_type"),
        diskUuid = json.optString("disk_uuid").takeIf {
            it.isNotBlank() && !json.isNull("disk_uuid")
        },
        relativePath = json.optString("relative_path"),
        folderName = json.optString("folder_name"),
        thumbPath = json.optString("thumb_path"),
        fileSize = json.optLong("file_size"),
        createdAt = json.optString("created_at"),
        thumbUrl = authStore.authorizedAssetUrl(json.getString("thumb_url")),
        rawUrl = authStore.authorizedAssetUrl(json.getString("raw_url")),
        diskName = json.optString("disk_name").takeIf {
            it.isNotBlank() && !json.isNull("disk_name")
        },
        isOnline = json.optBoolean("is_online", true),
        isAvailable = json.optBoolean("is_available", true),
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val DEFAULT_BINARY_TYPE = "application/octet-stream"
        private const val COPY_BUFFER_SIZE = 64 * 1024

        fun defaultClient(
            authStore: AuthStore,
            connectionManager: ConnectionManager,
        ): OkHttpClient = OkHttpClient.Builder()
            .addInterceptor(ConnectionHealthInterceptor(connectionManager))
            .addInterceptor(AuthInterceptor(authStore))
            .connectTimeout(java.time.Duration.ofSeconds(10))
            .readTimeout(java.time.Duration.ofSeconds(20))
            .writeTimeout(java.time.Duration.ofSeconds(20))
            .retryOnConnectionFailure(true)
            .build()

        private fun resolveUrl(baseUrl: String, path: String): String {
            val normalizedBase = baseUrl.trim().trimEnd('/')
            require(normalizedBase.startsWith("http://") ||
                normalizedBase.startsWith("https://")) {
                RuntimeI18n.get("server.invalidScheme")
            }
            normalizedBase.toHttpUrl()
            return "$normalizedBase$path"
        }

    }

    private class AuthInterceptor(
        private val authStore: AuthStore,
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val token = authStore.currentToken
            val request = if (token.isBlank()) {
                chain.request().newBuilder()
                    .header("Accept-Language", RuntimeI18n.languageTag())
                    .build()
            } else {
                chain.request().newBuilder()
                    .header("Authorization", "Bearer $token")
                    .header("Accept-Language", RuntimeI18n.languageTag())
                    .build()
            }
            val response = chain.proceed(request)
            if (
                response.code == 401 &&
                token.isNotBlank() &&
                request.url.encodedPath != ApiPaths.AUTH_LOGIN
            ) {
                authStore.clear()
            }
            return response
        }
    }

    /**
     * Streams exactly [length] bytes starting at [offset] from a content URI.
     * No chunk-sized ByteArray is allocated: OkHttp receives 64 KiB blocks
     * directly from a seekable FileChannel.
     */
    private class ContentUriRangeRequestBody(
        private val contentResolver: ContentResolver,
        private val uri: Uri,
        private val offset: Long,
        private val length: Long,
        private val mediaType: String,
    ) : RequestBody() {
        init {
            require(offset >= 0L) { "offset must be >= 0" }
            require(length >= 0L) { "length must be >= 0" }
        }

        override fun contentType() = mediaType.toMediaTypeOrNull()

        override fun contentLength(): Long = length

        override fun writeTo(sink: BufferedSink) {
            val descriptor = contentResolver.openFileDescriptor(uri, "r")
                ?: throw IOException("Cannot open media content URI: $uri")
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                input.channel.use { channel ->
                    channel.position(offset)
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    var remaining = length
                    while (remaining > 0L) {
                        val requested = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = channel.read(ByteBuffer.wrap(buffer, 0, requested))
                        if (read < 0) {
                            throw IOException(
                                "Unexpected EOF at ${offset + length - remaining}",
                            )
                        }
                        if (read == 0) continue
                        sink.write(buffer, 0, read)
                        remaining -= read
                    }
                }
            }
        }
    }
}

