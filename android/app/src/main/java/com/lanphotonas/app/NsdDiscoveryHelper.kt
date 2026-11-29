package com.lanphotonas.app

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import java.io.Closeable
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Performs one bounded mDNS discovery/resolve operation.
 *
 * The discovered endpoint is emitted once; discovery is stopped immediately
 * afterwards. Service-loss callbacks are intentionally ignored because packet
 * loss under Wi-Fi load is not evidence that the HTTP server is unavailable.
 */
class NsdDiscoveryHelper(
    context: Context,
    private val serviceType: String = SERVICE_TYPE,
    private val discoveryTimeoutMillis: Long = DEFAULT_DISCOVERY_TIMEOUT_MS,
) : Closeable {

    data class Endpoint(
        val id: String,
        val serviceName: String,
        val deviceName: String,
        val hostAddress: String,
        val port: Int,
        val baseUrl: String,
        val isManual: Boolean = false,
        val lastSeenAtMillis: Long = System.currentTimeMillis(),
    )

    private val appContext = context.applicationContext
    private val nsdManager =
        appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val stopping = AtomicBoolean(false)

    private val _resolved = MutableSharedFlow<Endpoint>(replay = 1)
    val resolved = _resolved.asSharedFlow()

    private val _discovering = MutableStateFlow(false)
    val discovering = _discovering.asStateFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errors = _errors.asSharedFlow()

    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var timeoutRunnable: Runnable? = null
    private var generation = 0

    val isDiscovering: Boolean
        get() = synchronized(lock) { discoveryListener != null }

    fun discoverOnce() {
        mainHandler.post { startOnMain() }
    }

    fun stop() {
        mainHandler.post { stopOnMain() }
    }

    override fun close() = stop()

    private fun startOnMain() {
        synchronized(lock) {
            if (discoveryListener != null) return
            generation += 1
        }
        val activeGeneration = generation
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                if (isCurrent(activeGeneration)) _discovering.value = true
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (
                    isCurrent(activeGeneration) &&
                    serviceInfo.serviceType.removeSuffix(".").equals(
                        serviceType.removeSuffix("."),
                        ignoreCase = true,
                    )
                ) {
                    resolveService(serviceInfo, activeGeneration)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                // Single-shot discovery deliberately ignores mDNS loss.
            }

            override fun onDiscoveryStopped(serviceType: String) {
                synchronized(lock) {
                    if (generation == activeGeneration) {
                        discoveryListener = null
                        timeoutRunnable?.let(mainHandler::removeCallbacks)
                        timeoutRunnable = null
                    }
                }
                if (generation == activeGeneration) _discovering.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                if (isCurrent(activeGeneration)) {
                    finishWithError(
                        activeGeneration,
                        "无法启动局域网服务发现（错误 $errorCode）",
                    )
                }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                // The connection manager will retry discovery after HTTP failures.
            }
        }

        synchronized(lock) {
            discoveryListener = listener
            timeoutRunnable = Runnable {
                if (isCurrent(activeGeneration)) {
                    finishWithError(
                        activeGeneration,
                        "局域网服务发现超时",
                    )
                }
            }.also {
                mainHandler.postDelayed(it, discoveryTimeoutMillis)
            }
        }
        _discovering.value = true
        try {
            @Suppress("DEPRECATION")
            nsdManager.discoverServices(
                serviceType,
                NsdManager.PROTOCOL_DNS_SD,
                listener,
            )
        } catch (error: RuntimeException) {
            finishWithError(
                activeGeneration,
                "NSD 启动失败：${error.message ?: error.javaClass.simpleName}",
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveService(
        serviceInfo: NsdServiceInfo,
        activeGeneration: Int,
    ) {
        try {
            nsdManager.resolveService(
                serviceInfo,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(
                        failedServiceInfo: NsdServiceInfo,
                        errorCode: Int,
                    ) {
                        if (isCurrent(activeGeneration)) {
                            _errors.tryEmit(
                                "无法解析 ${failedServiceInfo.serviceName}（错误 $errorCode）",
                            )
                        }
                    }

                    override fun onServiceResolved(resolvedInfo: NsdServiceInfo) {
                        if (!isCurrent(activeGeneration)) return
                        val endpoint = buildEndpoint(resolvedInfo)
                        if (endpoint == null) {
                            _errors.tryEmit(
                                "${resolvedInfo.serviceName} 未提供可用的局域网地址",
                            )
                            return
                        }
                        mainHandler.post {
                            if (isCurrent(activeGeneration)) {
                                finishResolved(activeGeneration, endpoint)
                            }
                        }
                    }
                },
            )
        } catch (error: RuntimeException) {
            if (isCurrent(activeGeneration)) {
                _errors.tryEmit("解析 NSD 服务失败：${error.message.orEmpty()}")
            }
        }
    }

    private fun finishResolved(
        activeGeneration: Int,
        endpoint: NsdDiscoveryHelper.Endpoint,
    ) {
        stopOnMain()
        _resolved.tryEmit(endpoint)
    }

    private fun finishWithError(activeGeneration: Int, message: String) {
        stopOnMain()
        _errors.tryEmit(message)
    }

    private fun stopOnMain() {
        if (!stopping.compareAndSet(false, true)) return
        try {
            val listener = synchronized(lock) {
                timeoutRunnable?.let(mainHandler::removeCallbacks)
                timeoutRunnable = null
                discoveryListener.also { discoveryListener = null }
            }
            _discovering.value = false
            if (listener != null) {
                try {
                    nsdManager.stopServiceDiscovery(listener)
                } catch (_: IllegalArgumentException) {
                    // Already stopped by the framework.
                } catch (error: RuntimeException) {
                    _errors.tryEmit("停止 NSD 失败：${error.message.orEmpty()}")
                }
            }
        } finally {
            stopping.set(false)
        }
    }

    private fun isCurrent(activeGeneration: Int): Boolean =
        synchronized(lock) {
            discoveryListener != null && generation == activeGeneration
        }

    @Suppress("DEPRECATION")
    private fun buildEndpoint(serviceInfo: NsdServiceInfo): Endpoint? {
        val address = selectAddress(listOfNotNull(serviceInfo.host)) ?: return null
        val port = serviceInfo.port
        if (port !in 1..65535) return null
        val host = address.hostAddress ?: return null
        val deviceName = serviceInfo.attributes[DISCOVERY_DEVICE_NAME_ATTRIBUTE]
            ?.toString(StandardCharsets.UTF_8)
            ?.takeIf { it.isNotBlank() }
            ?: serviceInfo.serviceName
        return Endpoint(
            id = serviceInfo.serviceName,
            serviceName = serviceInfo.serviceName,
            deviceName = deviceName,
            hostAddress = host,
            port = port,
            baseUrl = "http://${formatHostForUrl(host)}:$port",
        )
    }

    private fun selectAddress(addresses: List<InetAddress>): InetAddress? {
        val usable = addresses.filterNot {
            it.isAnyLocalAddress || it.isLoopbackAddress || it.isMulticastAddress
        }
        return usable.firstOrNull { it is Inet4Address }
            ?: usable.firstOrNull { it is Inet6Address }
            ?: addresses.firstOrNull()
    }

    companion object {
        const val SERVICE_TYPE = "_lanphoto._tcp."
        private const val DISCOVERY_DEVICE_NAME_ATTRIBUTE = "device_name"
        private const val DEFAULT_DISCOVERY_TIMEOUT_MS = 10_000L
        private val IPV4_LITERAL = Regex(
            "^(25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}$",
        )

        /**
         * Accepts host, host:port or a full HTTP URL. IPv6 hosts with a port must
         * be bracketed, for example [fe80::1]:8000.
         */
        fun manualEndpoint(
            hostOrUrl: String,
            defaultPort: Int = 8000,
        ): Endpoint {
            val raw = hostOrUrl.trim()
            require(raw.isNotEmpty()) { "服务器地址不能为空" }
            require(defaultPort in 1..65535) { "端口必须在 1..65535 范围内" }

            val normalized = when {
                raw.startsWith("http://", ignoreCase = true) ||
                    raw.startsWith("https://", ignoreCase = true) -> raw
                raw.count { it == ':' } > 1 && !raw.startsWith("[") -> "http://[$raw]"
                else -> "http://$raw"
            }
            val uri = Uri.parse(normalized)
            val scheme = uri.scheme?.lowercase() ?: "http"
            require(scheme == "http" || scheme == "https") {
                "只支持 HTTP/HTTPS 局域网地址"
            }
            val host = uri.host?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("服务器地址缺少主机")
            require(isLanHost(host)) {
                "手动服务器必须是局域网私有 IP 或 .local 主机名"
            }
            val port = if (uri.port == -1) defaultPort else uri.port
            require(port in 1..65535) { "端口必须在 1..65535 范围内" }

            val displayHost = formatHostForUrl(host)
            return Endpoint(
                id = "manual",
                serviceName = "manual",
                deviceName = "手动服务器",
                hostAddress = host,
                port = port,
                baseUrl = "$scheme://$displayHost:$port",
                isManual = true,
            )
        }

        private fun formatHostForUrl(host: String): String {
            val withoutScope = host.substringBefore('%')
            return if (withoutScope.contains(':')) "[$withoutScope]" else withoutScope
        }

        private fun isLanHost(host: String): Boolean {
            val normalized = host.lowercase()
            if (normalized == "localhost" || normalized.endsWith(".local")) {
                return true
            }
            if (!IPV4_LITERAL.matches(normalized) && !normalized.contains(':')) {
                return false
            }
            val address = runCatching { InetAddress.getByName(normalized) }
                .getOrNull()
                ?: return false
            if (
                address.isLoopbackAddress ||
                address.isSiteLocalAddress ||
                address.isLinkLocalAddress
            ) {
                return true
            }
            return address.address.firstOrNull()?.let { first ->
                (first.toInt() and 0xfe) == 0xfc
            } == true
        }
    }
}
