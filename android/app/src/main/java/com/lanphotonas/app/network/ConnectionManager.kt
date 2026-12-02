package com.lanphotonas.app.network

import android.content.Context
import com.lanphotonas.app.NsdDiscoveryHelper
import com.lanphotonas.app.i18n.RuntimeI18n
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject

sealed class ConnectionState {
    abstract val endpoint: NsdDiscoveryHelper.Endpoint?

    data class Connected(
        override val endpoint: NsdDiscoveryHelper.Endpoint,
    ) : ConnectionState()

    data class Reconnecting(
        override val endpoint: NsdDiscoveryHelper.Endpoint?,
        val consecutiveFailures: Int,
        val reason: String,
    ) : ConnectionState()

    data class Disconnected(
        override val endpoint: NsdDiscoveryHelper.Endpoint?,
        val reason: String,
    ) : ConnectionState()
}

/**
 * Owns service discovery and connection health.
 *
 * mDNS is used only to obtain an address once. Runtime health is determined by
 * successful HTTP traffic and a debounced ping loop. The ping loop stops while
 * any business request is active, so saturated Wi-Fi does not create competing
 * heartbeat traffic.
 */
class ConnectionManager(
    context: Context,
    private val discovery: NsdDiscoveryHelper = NsdDiscoveryHelper(context),
    heartbeatIntervalMillis: Long = DEFAULT_HEARTBEAT_INTERVAL_MS,
    private val pingTimeoutMillis: Long = DEFAULT_PING_TIMEOUT_MS,
    private val failureThreshold: Int = DEFAULT_FAILURE_THRESHOLD,
) : Closeable {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(
        CONNECTION_PREFS,
        Context.MODE_PRIVATE,
    )
    private val legacyPreferences = appContext.getSharedPreferences(
        LEGACY_SERVER_PREFS,
        Context.MODE_PRIVATE,
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)
    private val activeBusinessRequests = AtomicInteger(0)
    private val failuresLock = Any()
    private var consecutiveFailures = 0
    private var rediscovering = false
    private val heartbeatInterval = heartbeatIntervalMillis.coerceAtLeast(1_000L)

    private val pingClient = OkHttpClient.Builder()
        .connectTimeout(java.time.Duration.ofMillis(pingTimeoutMillis))
        .readTimeout(java.time.Duration.ofMillis(pingTimeoutMillis))
        .writeTimeout(java.time.Duration.ofMillis(pingTimeoutMillis))
        .callTimeout(java.time.Duration.ofMillis(pingTimeoutMillis))
        .retryOnConnectionFailure(false)
        .build()
    private val startupPingClient = pingClient.newBuilder()
        .callTimeout(java.time.Duration.ofMillis(DEFAULT_STARTUP_PING_TIMEOUT_MS))
        .build()

    private val initialEndpoint = loadCachedEndpoint()
    private val _endpoint = MutableStateFlow(initialEndpoint)
    val endpoint: StateFlow<NsdDiscoveryHelper.Endpoint?> = _endpoint.asStateFlow()

    private val _state = MutableStateFlow<ConnectionState>(
        initialEndpoint?.let {
            ConnectionState.Reconnecting(it, 0, RuntimeI18n.get("connection.verifyingCache"))
        }
            ?: ConnectionState.Disconnected(null, RuntimeI18n.get("connection.waiting")),
    )
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _discovering = MutableStateFlow(false)
    val discovering: StateFlow<Boolean> = _discovering.asStateFlow()

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            discovery.resolved.collect { discovered ->
                onDiscovered(discovered)
            }
        }
        scope.launch {
            discovery.discovering.collect { value ->
                _discovering.value = value
            }
        }
        scope.launch {
            discovery.errors.collect { message ->
                if (!discovery.isDiscovering) {
                    _state.value = ConnectionState.Disconnected(
                        _endpoint.value,
                        message,
                    )
                }
            }
        }
        scope.launch {
            val cached = _endpoint.value
            if (cached == null) {
                startDiscovery()
            } else if (!ping(cached, startupPingClient)) {
                _state.value = ConnectionState.Reconnecting(
                    cached,
                    0,
                    RuntimeI18n.get("connection.cacheInvalid"),
                )
                startDiscovery()
            }
        }
        scope.launch { heartbeatLoop() }
    }

    fun beginBusinessRequest() {
        activeBusinessRequests.incrementAndGet()
    }

    /**
     * Any HTTP response below 500 proves the cached endpoint is reachable.
     * IOException/timeouts do not immediately change state; the idle heartbeat
     * performs the debounced three-strike check.
     */
    fun completeBusinessRequest(healthyResponse: Boolean) {
        val active = activeBusinessRequests.updateAndGet { current ->
            (current - 1).coerceAtLeast(0)
        }
        if (healthyResponse) {
            markConnected()
            if (active == 0) stopDiscovery()
        }
    }

    suspend fun connectManually(address: String): NsdDiscoveryHelper.Endpoint {
        val manual = NsdDiscoveryHelper.manualEndpoint(address)
        _state.value = ConnectionState.Reconnecting(
            manual,
            0,
            RuntimeI18n.get("connection.verifyingManual"),
        )
        if (!ping(manual)) {
            _state.value = ConnectionState.Disconnected(
                manual,
                RuntimeI18n.format("connection.cannotConnect", "url" to manual.baseUrl),
            )
            throw IOException(
                RuntimeI18n.format("connection.cannotConnect", "url" to manual.baseUrl)
            )
        }
        setEndpoint(manual, persist = true)
        markConnected()
        return manual
    }

    fun reconnectNow() {
        stopDiscovery()
        scope.launch {
            val current = _endpoint.value
            if (current == null) {
                startDiscovery()
                return@launch
            }
            _state.value = ConnectionState.Reconnecting(
                current,
                synchronized(failuresLock) { consecutiveFailures },
                RuntimeI18n.get("connection.reconnectingCache"),
            )
            if (ping(current)) {
                markConnected()
            } else {
                startDiscovery()
            }
        }
    }

    override fun close() {
        discovery.close()
        scope.cancel()
        pingClient.dispatcher.executorService.shutdown()
        pingClient.connectionPool.evictAll()
    }

    private suspend fun heartbeatLoop() {
        while (scope.isActive) {
            delay(heartbeatInterval)
            if (activeBusinessRequests.get() > 0) continue

            val current = _endpoint.value
            if (current == null) {
                startDiscovery()
                continue
            }
            if (ping(current)) {
                markConnected()
                continue
            }

            val failures = recordFailure()
            if (failures < failureThreshold) {
                continue
            }

            _state.value = ConnectionState.Reconnecting(
                current,
                failures,
                RuntimeI18n.get("connection.interrupted"),
            )
            if (ping(current)) {
                markConnected()
                continue
            }
            startDiscovery()
        }
    }

    private suspend fun onDiscovered(discovered: NsdDiscoveryHelper.Endpoint) {
        setEndpoint(discovered, persist = true)
        _state.value = ConnectionState.Reconnecting(
            discovered,
            0,
            RuntimeI18n.format(
                "connection.found",
                "name" to discovered.deviceName,
            ),
        )
        if (ping(discovered)) {
            markConnected()
        } else {
            recordFailureWithoutTransition()
            _state.value = ConnectionState.Reconnecting(
                discovered,
                synchronized(failuresLock) { consecutiveFailures },
                RuntimeI18n.get("connection.newAddressSaved"),
            )
        }
    }

    private fun startDiscovery() {
        if (rediscovering || discovery.isDiscovering) return
        rediscovering = true
        discovery.discoverOnce()
        _state.value = ConnectionState.Reconnecting(
            _endpoint.value,
            synchronized(failuresLock) { consecutiveFailures },
            RuntimeI18n.get("connection.rediscovering"),
        )
        scope.launch {
            delay(DISCOVERY_STATE_HOLD_MS)
            rediscovering = false
        }
    }

    private fun stopDiscovery() {
        if (discovery.isDiscovering || _discovering.value) {
            discovery.stop()
        }
        rediscovering = false
    }

    private fun markConnected() {
        synchronized(failuresLock) { consecutiveFailures = 0 }
        val current = _endpoint.value ?: return
        _state.value = ConnectionState.Connected(current)
    }

    private fun recordFailureWithoutTransition() {
        synchronized(failuresLock) {
            consecutiveFailures =
                (consecutiveFailures + 1).coerceAtMost(failureThreshold)
        }
    }

    private fun recordFailure(): Int = synchronized(failuresLock) {
        consecutiveFailures = (consecutiveFailures + 1).coerceAtMost(10_000)
        consecutiveFailures
    }

    private suspend fun ping(
        endpoint: NsdDiscoveryHelper.Endpoint,
        client: OkHttpClient = pingClient,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("${endpoint.baseUrl.trimEnd('/')}$PING_PATH")
                .get()
                .build()
            runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use false
                    val body = response.body?.string().orEmpty()
                    JSONObject(body).optString("status") == "pong"
                }
            }.getOrDefault(false)
        }

    private fun setEndpoint(
        endpoint: NsdDiscoveryHelper.Endpoint,
        persist: Boolean,
    ) {
        _endpoint.value = endpoint
        if (persist) persistEndpoint(endpoint)
    }

    private fun persistEndpoint(endpoint: NsdDiscoveryHelper.Endpoint) {
        preferences.edit()
            .putString(KEY_ID, endpoint.id)
            .putString(KEY_SERVICE_NAME, endpoint.serviceName)
            .putString(KEY_DEVICE_NAME, endpoint.deviceName)
            .putString(KEY_HOST, endpoint.hostAddress)
            .putInt(KEY_PORT, endpoint.port)
            .putString(KEY_BASE_URL, endpoint.baseUrl)
            .putString(KEY_LAST_CONNECTED_URL, endpoint.baseUrl)
            .putBoolean(KEY_MANUAL, endpoint.isManual)
            .putLong(KEY_LAST_SEEN, endpoint.lastSeenAtMillis)
            .apply()
    }

    private fun loadCachedEndpoint(): NsdDiscoveryHelper.Endpoint? {
        val storedBaseUrl = preferences.getString(KEY_LAST_CONNECTED_URL, null)
            ?: preferences.getString(KEY_BASE_URL, null)
        if (!storedBaseUrl.isNullOrBlank()) {
            val id = preferences.getString(KEY_ID, null).orEmpty()
            val serviceName = preferences.getString(KEY_SERVICE_NAME, null).orEmpty()
            val deviceName = preferences.getString(KEY_DEVICE_NAME, null).orEmpty()
            val host = preferences.getString(KEY_HOST, null).orEmpty()
            val port = preferences.getInt(KEY_PORT, -1)
            if (host.isBlank() || port !in 1..65535) return null
            return NsdDiscoveryHelper.Endpoint(
                id = id.ifBlank { serviceName.ifBlank { "cached" } },
                serviceName = serviceName.ifBlank { "cached" },
                deviceName = deviceName.ifBlank { "LanPhotoNAS" },
                hostAddress = host,
                port = port,
                baseUrl = storedBaseUrl,
                isManual = preferences.getBoolean(KEY_MANUAL, false),
                lastSeenAtMillis = preferences.getLong(
                    KEY_LAST_SEEN,
                    System.currentTimeMillis(),
                ),
            )
        }

        // Preserve the address saved by versions before ConnectionManager existed.
        val legacyAddress = legacyPreferences
            .getString(LEGACY_MANUAL_ADDRESS_KEY, null)
            ?.takeIf { it.isNotBlank() }
            ?: return null
        return runCatching {
            NsdDiscoveryHelper.manualEndpoint(legacyAddress).also {
                persistEndpoint(it)
            }
        }.getOrNull()
    }

    companion object {
        private const val PING_PATH = "/api/ping"
        private const val DEFAULT_HEARTBEAT_INTERVAL_MS = 15_000L
        private const val DEFAULT_PING_TIMEOUT_MS = 3_000L
        private const val DEFAULT_STARTUP_PING_TIMEOUT_MS = 2_000L
        private const val DEFAULT_FAILURE_THRESHOLD = 3
        private const val DISCOVERY_STATE_HOLD_MS = 1_000L
        private const val CONNECTION_PREFS = "lanphoto_connection"
        private const val LEGACY_SERVER_PREFS = "lanphoto_server"
        private const val LEGACY_MANUAL_ADDRESS_KEY = "manual_address"
        private const val KEY_ID = "endpoint_id"
        private const val KEY_SERVICE_NAME = "service_name"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_HOST = "host"
        private const val KEY_PORT = "port"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_LAST_CONNECTED_URL = "last_connected_url"
        private const val KEY_MANUAL = "manual"
        private const val KEY_LAST_SEEN = "last_seen"
    }
}

/**
 * Connectivity interceptor shared by uploads, media API calls and auth calls.
 * A successful response promptly clears the heartbeat failure streak.
 */
class ConnectionHealthInterceptor(
    private val connectionManager: ConnectionManager,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        connectionManager.beginBusinessRequest()
        return try {
            val response = chain.proceed(chain.request())
            connectionManager.completeBusinessRequest(response.code < 500)
            response
        } catch (error: IOException) {
            connectionManager.completeBusinessRequest(false)
            throw error
        } catch (error: Throwable) {
            connectionManager.completeBusinessRequest(false)
            throw error
        }
    }
}
