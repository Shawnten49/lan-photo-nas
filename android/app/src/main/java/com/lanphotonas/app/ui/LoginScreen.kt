package com.lanphotonas.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lanphotonas.app.MainUiState
import com.lanphotonas.app.network.AuthUser
import com.lanphotonas.app.network.ConnectionState
import com.lanphotonas.app.i18n.LocalAppStrings

@Composable
fun LoginScreen(
    state: MainUiState,
    onReloadUsers: () -> Unit,
    onLogin: (String, String) -> Unit,
    onOpenServerConfig: (ServerConfigMode) -> Unit,
) {
    val strings = LocalAppStrings.current
    var selectedUser by remember { mutableStateOf<AuthUser?>(null) }
    var pin by remember { mutableStateOf("") }

    LaunchedEffect(state.authUsers) {
        if (
            selectedUser == null ||
            state.authUsers.none { it.id == selectedUser?.id }
        ) {
            selectedUser = state.authUsers.firstOrNull()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF2F4EE))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val connectedDeviceName = (
                state.connectionState as? ConnectionState.Connected
                )?.endpoint?.deviceName?.ifBlank { null }
            Surface(
                color = Color(0xFF17201C),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Home,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Text(
                "LanPhotoNAS",
                modifier = Modifier.padding(top = 18.dp),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                strings["auth.subtitle"],
                modifier = Modifier.padding(top = 6.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 26.dp),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        connectedDeviceName?.let {
                            strings.format("auth.connectedWith", "name" to it)
                        } ?: strings["auth.computerService"],
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        state.activeServerUrl.ifBlank { strings["auth.serverWaiting"] },
                        modifier = Modifier.padding(top = 5.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when (val connection = state.connectionState) {
                            is ConnectionState.Connected -> strings["auth.httpOk"]
                            is ConnectionState.Reconnecting -> connection.reason
                            is ConnectionState.Disconnected -> connection.reason
                        },
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = when (state.connectionState) {
                            is ConnectionState.Connected -> Color(0xFF2E7D4F)
                            is ConnectionState.Reconnecting -> Color(0xFFB7791F)
                            is ConnectionState.Disconnected ->
                                MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    OutlinedButton(
                        onClick = { onOpenServerConfig(ServerConfigMode.HOME) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                    ) {
                        Text(strings["auth.scanOrManual"])
                    }
                    if (
                        state.showConnectionFallback ||
                        state.activeServerUrl.isBlank()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                strings["auth.serverNotFound"],
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = { onOpenServerConfig(ServerConfigMode.SCAN) },
                            ) {
                                Text(strings["auth.scan"])
                            }
                            TextButton(
                                onClick = { onOpenServerConfig(ServerConfigMode.MANUAL) },
                            ) {
                                Text(strings["auth.manual"])
                            }
                        }
                    }
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                    strings["auth.familyMembers"],
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        TextButton(
                            enabled = !state.authUsersLoading &&
                                state.activeServerUrl.isNotBlank(),
                            onClick = onReloadUsers,
                        ) {
                Text(strings["common.refresh"])
                        }
                    }

                    if (state.authUsersLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(Modifier.size(24.dp))
                        }
                    } else if (state.authUsers.isEmpty()) {
                        Text(
                    state.authError.ifBlank { strings["auth.noMembers"] },
                            modifier = Modifier.padding(vertical = 28.dp),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            state.authUsers.chunked(2).forEach { rowUsers ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    rowUsers.forEach { user ->
                                        val selected = selectedUser?.id == user.id
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { selectedUser = user },
                                            shape = RoundedCornerShape(18.dp),
                                            color = if (selected) {
                                                Color(0xFFE5EFE5)
                                            } else {
                                                Color(0xFFF5F6F1)
                                            },
                                            border = if (selected) {
                                                androidx.compose.foundation.BorderStroke(
                                                    1.dp,
                                                    Color(0xFF6E9877),
                                                )
                                            } else {
                                                null
                                            },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(13.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Surface(
                                                    color = Color(0xFF17201C),
                                                    shape = RoundedCornerShape(14.dp),
                                                    modifier = Modifier.size(42.dp),
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text(
                                                            user.displayName.take(1),
                                                            color = Color.White,
                                                            fontWeight = FontWeight.Bold,
                                                        )
                                                    }
                                                }
                                                Column(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .padding(start = 10.dp),
                                                ) {
                                                    Text(
                                                        user.displayName,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        "@${user.username}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (rowUsers.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = pin,
                        onValueChange = {
                            if (it.length <= 64 && it.all(Char::isDigit)) pin = it
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp),
                        enabled = selectedUser != null,
                        singleLine = true,
                label = {
                    Text(
                        selectedUser?.let {
                            strings.format("auth.enterPin", "name" to it.displayName)
                        } ?: strings["auth.selectMember"],
                    )
                },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    )
                    Button(
                        onClick = {
                            selectedUser?.let { onLogin(it.username, pin) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp)
                            .height(50.dp),
                        enabled = selectedUser != null &&
                            pin.length >= 4 &&
                            !state.loginBusy,
                    ) {
                        if (state.loginBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Rounded.Person, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                Text(strings["auth.loginEnter"])
                        }
                    }
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}
