package com.podcontrol

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay

private val Background = Color(0xFF000000)
private val Panel = Color(0xFF1C1C1E)
private val Blue = Color(0xFF0A84FF)
private val Green = Color(0xFF30D158)
private val Gray = Color(0xFF98989D)

data class PodDevice(
    val name: String,
    val address: String,
    val connected: Boolean,
    val playing: Boolean,
    val airPods: Boolean
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Blue,
                    background = Background,
                    surface = Panel
                )
            ) {
                PodControlApp()
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
fun PodControlApp() {

    val context = LocalContext.current

    val manager = remember {
        context.getSystemService(
            Context.BLUETOOTH_SERVICE
        ) as BluetoothManager
    }

    val adapter = manager.adapter

    var devices by remember {
        mutableStateOf(emptyList<PodDevice>())
    }

    var status by remember {
        mutableStateOf("Проверка Bluetooth…")
    }

    var profile by remember {
        mutableStateOf<BluetoothA2dp?>(null)
    }

    var enabled by remember {
        mutableStateOf(false)
    }

    var active by remember {
        mutableStateOf(false)
    }

    var permissionGranted by remember {
        mutableStateOf(false)
    }

    var refresh by remember {
        mutableIntStateOf(0)
    }

    fun checkPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            permissionGranted = granted
            refresh++
        }

    LifecycleResumeEffect(Unit) {
        active = true
        permissionGranted = checkPermission()
        refresh++

        onPauseOrDispose {
            active = false
        }
    }

    DisposableEffect(
        adapter,
        permissionGranted,
        active,
        enabled
    ) {
        val currentAdapter = adapter

        var proxy: BluetoothProfile? = null
        var disposed = false

        val listener =
            object : BluetoothProfile.ServiceListener {

                override fun onServiceConnected(
                    profileId: Int,
                    service: BluetoothProfile
                ) {
                    if (disposed) {
                        runCatching {
                            currentAdapter?.closeProfileProxy(
                                profileId,
                                service
                            )
                        }
                        return
                    }

                    if (
                        profileId == BluetoothProfile.A2DP
                    ) {
                        proxy = service
                        profile = service as? BluetoothA2dp
                        refresh++
                    }
                }

                override fun onServiceDisconnected(
                    profileId: Int
                ) {
                    if (
                        profileId == BluetoothProfile.A2DP
                    ) {
                        profile = null
                        refresh++
                    }
                }
            }

        if (
            currentAdapter != null &&
            permissionGranted &&
            active &&
            enabled
        ) {
            runCatching {
                currentAdapter.getProfileProxy(
                    context,
                    listener,
                    BluetoothProfile.A2DP
                )
            }
        }

        onDispose {
            disposed = true

            proxy?.let {
                runCatching {
                    currentAdapter?.closeProfileProxy(
                        BluetoothProfile.A2DP,
                        it
                    )
                }
            }

            profile = null
        }
    }

    LaunchedEffect(
        active,
        permissionGranted,
        refresh
    ) {
        if (!active) return@LaunchedEffect

        while (true) {

            permissionGranted = checkPermission()

            if (!permissionGranted) {

                devices = emptyList()
                enabled = false
                status = "Разрешите доступ к устройствам поблизости"

            } else if (adapter == null) {

                devices = emptyList()
                enabled = false
                status = "Bluetooth не поддерживается"

            } else {

                try {

                    enabled = adapter.isEnabled

                    if (!enabled) {

                        devices = emptyList()
                        status = "Bluetooth выключен"

                    } else {

                        val audioProfile = profile

                        val connectedAddresses =
                            audioProfile
                                ?.connectedDevices
                                ?.map { it.address }
                                ?.toSet()
                                ?: emptySet()

                        val savedDevices =
                            adapter.bondedDevices

                        devices = savedDevices.map { device ->

                            val deviceName =
                                device.alias
                                    ?: device.name
                                    ?: "Без имени"

                            val connected =
                                device.address in
                                    connectedAddresses

                            val playing =
                                connected &&
                                runCatching {
                                    audioProfile
                                        ?.isA2dpPlaying(device)
                                        == true
                                }.getOrDefault(false)

                            PodDevice(
                                name = deviceName,
                                address = device.address,
                                connected = connected,
                                playing = playing,
                                airPods =
                                    deviceName.contains(
                                        "airpods",
                                        ignoreCase = true
                                    ) ||
                                    device.name?.contains(
                                        "airpods",
                                        ignoreCase = true
                                    ) == true
                            )

                        }.sortedWith(
                            compareByDescending<PodDevice> {
                                it.playing
                            }.thenByDescending {
                                it.connected
                            }.thenByDescending {
                                it.airPods
                            }.thenBy {
                                it.name
                            }
                        )

                        status = when {

                            devices.any { it.playing } ->
                                "Воспроизводится музыка"

                            devices.any { it.connected } ->
                                "Аудиоустройство подключено"

                            devices.isEmpty() ->
                                "Нет сопряжённых устройств"

                            audioProfile == null ->
                                "Проверка аудиоподключения"

                            else ->
                                "Bluetooth включён"
                        }
                    }

                } catch (_: SecurityException) {

                    devices = emptyList()
                    permissionGranted = checkPermission()
                    status = "Проверьте разрешения Bluetooth"

                } catch (e: Exception) {

                    status = "Ошибка: ${e.message}"
                }
            }

            delay(3000)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .safeDrawingPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {

        item {

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment =
                    Alignment.CenterVertically,
                horizontalArrangement =
                    Arrangement.SpaceBetween
            ) {

                Column {

                    Text(
                        text = "PodControl",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    Text(
                        text = "AirPods для Android",
                        fontSize = 15.sp,
                        color = Gray
                    )
                }

                IconButton(
                    onClick = {
                        refresh++
                    }
                ) {
                    Icon(
                        imageVector =
                            Icons.Default.Refresh,
                        contentDescription =
                            "Обновить",
                        tint = Blue,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        item {

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Panel
                )
            ) {

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment =
                        Alignment.CenterHorizontally
                ) {

                    Icon(
                        imageVector =
                            Icons.Default.Headphones,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(110.dp)
                    )

                    Spacer(Modifier.height(16.dp))

                    Text(
                        text = devices.firstOrNull {
                            it.connected
                        }?.name ?: "Мои наушники",
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        text = status,
                        color = if (
                            devices.any { it.connected }
                        ) Green else Gray,
                        fontSize = 15.sp
                    )
                }
            }
        }

        if (!permissionGranted) {

            item {

                Button(
                    onClick = {
                        permissionLauncher.launch(
                            Manifest.permission
                                .BLUETOOTH_CONNECT
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Blue
                    )
                ) {
                    Text(
                        "Разрешить Bluetooth",
                        color = Color.White
                    )
                }

                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(
                                Settings
                                    .ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse(
                                    "package:${context.packageName}"
                                )
                            )
                        )
                    }
                ) {
                    Text("Открыть разрешения приложения")
                }
            }
        }

        item {

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Panel
                )
            ) {

                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement =
                        Arrangement.spacedBy(14.dp)
                ) {

                    Text(
                        text = "Диагностика",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    StatusRow(
                        "Bluetooth",
                        if (!permissionGranted) {
                            "Нет доступа"
                        } else if (enabled) {
                            "Включён"
                        } else {
                            "Выключен"
                        },
                        enabled
                    )

                    StatusRow(
                        "Разрешения",
                        if (permissionGranted)
                            "Получены"
                        else
                            "Нет доступа",
                        permissionGranted
                    )

                    StatusRow(
                        "Сопряжено",
                        devices.size.toString(),
                        devices.isNotEmpty()
                    )

                    StatusRow(
                        "Аудиопрофиль",
                        if (profile != null)
                            "Доступен"
                        else
                            "Недоступен",
                        profile != null
                    )
                }
            }
        }

        item {

            Text(
                text = "Мои устройства",
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        items(
            items = devices,
            key = { it.address }
        ) { device ->

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Panel
                )
            ) {

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment =
                        Alignment.CenterVertically
                ) {

                    Icon(
                        imageVector =
                            if (
                                device.airPods ||
                                device.connected
                            ) {
                                Icons.Default.Headphones
                            } else {
                                Icons.Default.Bluetooth
                            },
                        contentDescription = null,
                        tint = if (device.connected)
                            Green else Blue,
                        modifier = Modifier.size(38.dp)
                    )

                    Spacer(Modifier.width(16.dp))

                    Column(
                        modifier = Modifier.weight(1f)
                    ) {

                        Text(
                            text = device.name,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )

                        Spacer(Modifier.height(5.dp))

                        Text(
                            text = when {
                                device.playing ->
                                    "Играет музыка"

                                device.connected ->
                                    "Подключено для аудио"

                                else ->
                                    "Сопряжено"
                            },
                            color = if (device.connected)
                                Green else Gray,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }

        item {

            Button(
                onClick = {
                    context.startActivity(
                        Intent(
                            Settings
                                .ACTION_BLUETOOTH_SETTINGS
                        )
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(17.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Blue
                )
            ) {

                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = null,
                    tint = Color.White
                )

                Spacer(Modifier.width(10.dp))

                Text(
                    text = "Настройки Bluetooth",
                    color = Color.White,
                    fontSize = 16.sp
                )
            }
        }

        item {

            Text(
                text = "PodControl • 1.1",
                color = Gray,
                fontSize = 13.sp
            )

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun StatusRow(
    title: String,
    value: String,
    good: Boolean
) {

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement =
            Arrangement.SpaceBetween,
        verticalAlignment =
            Alignment.CenterVertically
    ) {

        Text(
            text = title,
            color = Color.White,
            fontSize = 15.sp
        )

        Text(
            text = value,
            color = if (good) Green else Gray,
            fontSize = 15.sp
        )
    }
}
