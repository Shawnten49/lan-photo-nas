package com.lanphotonas.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.lanphotonas.app.MainUiState
import com.lanphotonas.app.NsdDiscoveryHelper
import com.lanphotonas.app.i18n.AppLanguage
import com.lanphotonas.app.i18n.LocalAppStrings
import com.lanphotonas.app.i18n.RuntimeI18n
import com.lanphotonas.app.network.AuthUser
import com.lanphotonas.app.network.ConnectionState
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.launch
import org.json.JSONObject

enum class ServerConfigMode {
    HOME,
    SCAN,
    MANUAL,
}

@Composable
fun ServerConfigScreen(
    state: MainUiState,
    currentUser: AuthUser?,
    initialMode: ServerConfigMode,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onBack: () -> Unit,
    onConnect: suspend (String) -> Result<NsdDiscoveryHelper.Endpoint>,
    onConnected: () -> Unit,
    onRefreshLicense: () -> Unit,
    onSwitchAccount: () -> Unit,
) {
    val strings = LocalAppStrings.current
    var mode by remember(initialMode) { mutableStateOf(initialMode) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    suspend fun connect(address: String): Boolean {
        busy = true
        error = ""
        return onConnect(address).fold(
            onSuccess = {
                busy = false
                onConnected()
                true
            },
            onFailure = { cause ->
                busy = false
                error = cause.message ?: strings["server.testing"]
                false
            },
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFFF2F4EE),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        if (mode == ServerConfigMode.HOME) onBack() else {
                            mode = ServerConfigMode.HOME
                            error = ""
                        }
                    },
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings["viewer.back"],
                    )
                }
                Text(
                    when (mode) {
                        ServerConfigMode.HOME -> strings["server.title"]
                        ServerConfigMode.SCAN -> strings["server.scanTitle"]
                        ServerConfigMode.MANUAL -> strings["server.manualTitle"]
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }

            when (mode) {
                ServerConfigMode.HOME -> ServerConnectionHome(
                    state = state,
                    currentUser = currentUser,
                    language = language,
                    onLanguageChange = onLanguageChange,
                    onScan = { mode = ServerConfigMode.SCAN },
                    onManual = { mode = ServerConfigMode.MANUAL },
                    onRefreshLicense = onRefreshLicense,
                    onSwitchAccount = onSwitchAccount,
                )

                ServerConfigMode.SCAN -> {
                    if (busy) {
                        ConnectingPanel()
                    } else {
                        QrScanner(
                            onPayload = { payload ->
                                val address = runCatching {
                                    parseLanPhotoPayload(payload)
                                }.getOrElse { cause ->
                                    error = cause.message ?: strings["server.qrInvalid"]
                                    null
                                }
                                if (address != null) {
                                    scope.launch { connect(address) }
                                }
                            },
                        )
                    }
                }

                ServerConfigMode.MANUAL -> ManualConnectionForm(
                    busy = busy,
                    error = error,
                    onConnect = { address ->
                        scope.launch { connect(address) }
                    },
                )
            }

            if (mode == ServerConfigMode.SCAN && error.isNotBlank()) {
                Text(
                    error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ServerConnectionHome(
    state: MainUiState,
    currentUser: AuthUser?,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onScan: () -> Unit,
    onManual: () -> Unit,
    onRefreshLicense: () -> Unit,
    onSwitchAccount: () -> Unit,
) {
    val strings = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LicenseStatusCard(
            status = state.licenseStatus,
            loading = state.licenseLoading,
            error = state.licenseError,
            onRefresh = onRefreshLicense,
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(24.dp),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    strings["server.languageSection"],
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    strings["language.label"],
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LanguageSelector(
                    current = language,
                    onSelect = onLanguageChange,
                )
            }
        }

        if (currentUser != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(24.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column {
                        Text(
                            strings["server.accountSection"],
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            strings["server.currentAccount"],
                            modifier = Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "${currentUser.displayName} · @${currentUser.username}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedButton(
                        onClick = onSwitchAccount,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(strings["nav.switchAccount"])
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(24.dp),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(strings["server.current"], style = MaterialTheme.typography.labelMedium)
                Text(
                    when (val connection = state.connectionState) {
                        is ConnectionState.Connected ->
                            strings.format("server.connected", "name" to connection.endpoint.deviceName)
                        is ConnectionState.Reconnecting -> connection.reason
                        is ConnectionState.Disconnected -> connection.reason
                    },
                    modifier = Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    state.activeServerUrl.ifBlank { strings["server.noSavedAddress"] },
                    modifier = Modifier.padding(top = 4.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Text(
            strings["server.connectionMethod"],
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Button(
            onClick = onScan,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text(strings["server.scan"])
        }
        OutlinedButton(
            onClick = onManual,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text(strings["server.manual"])
        }
        Text(
            strings["server.priorityHint"],
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ManualConnectionForm(
    busy: Boolean,
    error: String,
    onConnect: (String) -> Unit,
) {
    val strings = LocalAppStrings.current
    var ip by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("8000") }
    var localError by remember { mutableStateOf("") }
    val validationError = localError.ifBlank { error }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            strings["server.manualHint"],
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = ip,
            onValueChange = {
                ip = it
                localError = ""
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(strings["server.ip"]) },
            placeholder = { Text("192.168.1.105") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
        )
        OutlinedTextField(
            value = port,
            onValueChange = {
                if (it.length <= 5 && it.all(Char::isDigit)) port = it
                localError = ""
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(strings["server.port"]) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
        )
        Button(
            onClick = {
                val portNumber = port.toIntOrNull()
                if (!IPV4_REGEX.matches(ip.trim())) {
                    localError = strings["server.invalidIp"]
                } else if (portNumber == null || portNumber !in 1..65535) {
                    localError = strings["server.invalidPort"]
                } else {
                    onConnect("${ip.trim()}:$portNumber")
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            enabled = !busy,
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Text(strings["server.test"])
            }
        }
        if (validationError.isNotBlank()) {
            Text(
                validationError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ConnectingPanel() {
    val strings = LocalAppStrings.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(14.dp))
            Text(strings["server.testing"])
        }
    }
}

@Composable
@SuppressLint("UnsafeOptInUsageError")
private fun ColumnScope.QrScanner(onPayload: (String) -> Unit) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA,
            ) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { allowed ->
        granted = allowed
    }
    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    if (!granted) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                Icons.Rounded.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
            Text(strings["camera.permission"])
            Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                Text(strings["camera.grant"])
            }
        }
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build(),
        )
    }
    val handled = remember { AtomicBoolean(false) }
    var cameraError by remember { mutableStateOf("") }

    DisposableEffect(lifecycleOwner, granted) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var disposed = false
        providerFuture.addListener(
            {
                if (disposed) return@addListener
                runCatching {
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { useCase ->
                            useCase.setAnalyzer(analysisExecutor) { imageProxy ->
                                analyzeQrImage(
                                    imageProxy = imageProxy,
                                    scanner = scanner,
                                    handled = handled,
                                    mainExecutor = mainExecutor,
                                    onPayload = onPayload,
                                )
                            }
                        }
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                }.onFailure { cause ->
                cameraError = cause.message ?: strings["camera.startFailed"]
                }
            },
            mainExecutor,
        )
        onDispose {
            disposed = true
            if (providerFuture.isDone) {
                runCatching { providerFuture.get().unbindAll() }
            }
            analysisExecutor.shutdown()
            scanner.close()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )
        if (cameraError.isNotBlank()) {
            Text(
                cameraError,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(18.dp))
                    .padding(16.dp),
                color = Color.White,
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.68f)
                .aspectRatio(1f)
                .background(Color.Transparent),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.05f)),
            )
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color.Transparent,
                border = BorderStroke(2.dp, Color.White),
                shape = RoundedCornerShape(24.dp),
            ) {}
        }
        Text(
            strings["camera.qrHint"],
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 9.dp),
            color = Color.White,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@SuppressLint("UnsafeOptInUsageError")
private fun analyzeQrImage(
    imageProxy: ImageProxy,
    scanner: com.google.mlkit.vision.barcode.BarcodeScanner,
    handled: AtomicBoolean,
    mainExecutor: java.util.concurrent.Executor,
    onPayload: (String) -> Unit,
) {
    val mediaImage = imageProxy.image
    if (mediaImage == null || handled.get()) {
        imageProxy.close()
        return
    }
    val input = runCatching {
        InputImage.fromMediaImage(
        mediaImage,
        imageProxy.imageInfo.rotationDegrees,
        )
    }.getOrElse {
        imageProxy.close()
        return
    }
    scanner.process(input)
        .addOnSuccessListener(mainExecutor) { barcodes ->
            val payload = barcodes.firstNotNullOfOrNull { it.rawValue }
            if (payload != null && handled.compareAndSet(false, true)) {
                onPayload(payload)
            }
        }
        .addOnCompleteListener { imageProxy.close() }
}

private fun parseLanPhotoPayload(raw: String): String {
    val json = runCatching { JSONObject(raw) }.getOrElse {
            throw IllegalArgumentException(RuntimeI18n.get("camera.invalidJson"))
    }
    require(json.optString("protocol") == "lanphoto") {
            RuntimeI18n.get("camera.invalidProtocol")
    }
    val ip = json.optString("ip").trim()
    val port = json.optInt("port", -1)
        require(IPV4_REGEX.matches(ip)) { RuntimeI18n.get("camera.invalidIp") }
        require(port in 1..65535) { RuntimeI18n.get("camera.invalidPort") }
    // Reuse the same LAN address validation as manual input.
    NsdDiscoveryHelper.manualEndpoint("$ip:$port")
    return "$ip:$port"
}

private val IPV4_REGEX = Regex(
    "^(25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}$",
)
