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

          permissionGranted = checkPermission ()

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

                            val playing = connected && runCatching {
    audioProfile?.isA2dpPlaying(device) == true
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
    PodControlPanel(
        connected = devices.any {
            it.name == "@" && it.connected
        },
        active = active
    )
}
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
@SuppressLint("MissingPermission")
@Composable
private fun PodControlPanel(
    connected: Boolean,
    active: Boolean
) {
    val context = LocalContext.current

    val audio = remember {
        context.getSystemService(
            Context.AUDIO_SERVICE
        ) as android.media.AudioManager
    }

    val manager = remember {
        context.getSystemService(
            Context.BLUETOOTH_SERVICE
        ) as BluetoothManager
    }

    var scanning by remember {
        mutableStateOf(false)
    }

    var batteryA by remember {
        mutableStateOf("--")
    }

    var batteryB by remember {
        mutableStateOf("--")
    }

    var batteryCase by remember {
        mutableStateOf("--")
    }

    var batteryStatus by remember {
        mutableStateOf("Откройте крышку кейса")
    }

    var volume by remember {
        mutableIntStateOf(
            audio.getStreamVolume(
                android.media.AudioManager.STREAM_MUSIC
            )
        )
    }

    val maxVolume = audio.getStreamMaxVolume(
        android.media.AudioManager.STREAM_MUSIC
    ).coerceAtLeast(1)

    fun mediaKey(code: Int) {
        runCatching {
            audio.dispatchMediaKeyEvent(
                android.view.KeyEvent(
                    android.view.KeyEvent.ACTION_DOWN,
                    code
                )
            )

            audio.dispatchMediaKeyEvent(
                android.view.KeyEvent(
                    android.view.KeyEvent.ACTION_UP,
                    code
                )
            )
        }
    }

    fun changeVolume(direction: Int) {
        runCatching {
            audio.adjustStreamVolume(
                android.media.AudioManager.STREAM_MUSIC,
                direction,
                android.media.AudioManager.FLAG_SHOW_UI
            )

            volume = audio.getStreamVolume(
                android.media.AudioManager.STREAM_MUSIC
            )
        }
    }

    LaunchedEffect(active) {
        if (active) {
            while (true) {
                volume = audio.getStreamVolume(
                    android.media.AudioManager.STREAM_MUSIC
                )
                delay(1000)
            }
        }
    }

    val scanPermission =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                scanning = true
            } else {
                batteryStatus =
                    "Нет разрешения на поиск Bluetooth"
            }
        }

    fun batteryValue(value: Int): String {
        return if (value in 0..10) {
            "${value * 10}%"
        } else {
            "--"
        }
    }

    LaunchedEffect(scanning, active, connected) {

        if (!active || !connected) {
            scanning = false
            return@LaunchedEffect
        }

        if (!scanning) return@LaunchedEffect

        batteryA = "--"
        batteryB = "--"
        batteryCase = "--"

        batteryStatus = "Поиск данных батареи…"

        val scanner = runCatching {
            manager.adapter?.bluetoothLeScanner
        }.getOrNull()

        if (scanner == null) {
            batteryStatus = "Сканер Bluetooth недоступен"
            scanning = false
            return@LaunchedEffect
        }

        var found = false
var totalBLE = 0
var totalApple = 0
var lastSize = 0
var lastType = -1
        var failed = false
        var bestSignal = -127
        var running = true

        val callback =
            object : android.bluetooth.le.ScanCallback() {

                override fun onScanResult(
                    callbackType: Int,
                    result: android.bluetooth.le.ScanResult
                ) {
                    if (!running) return

                    totalBLE++

val data = result.scanRecord
    ?.getManufacturerSpecificData(0x004C)
    ?: return

totalApple++
lastSize = data.size

if (data.isNotEmpty()) {
    lastType = data[0].toInt() and 255
}

if (!found) {
    batteryStatus =
        "BLE: $totalBLE | Apple: $totalApple\n" +
        "Размер: $lastSize | Тип: $lastType"
}

if (data.size < 27) return

                    val type = data[0].toInt() and 255
                    val length = data[1].toInt() and 255

                    if (type != 7 || length != 25) return

                    if (result.rssi < bestSignal) return

                    val buds = data[6].toInt() and 255
                    val caseData = data[7].toInt() and 255

                    val first = buds and 15
                    val second = (buds shr 4) and 15
                    val caseLevel = caseData and 15

                    if (
                        first !in 0..10 &&
                        second !in 0..10 &&
                        caseLevel !in 0..10
                    ) return

                    bestSignal = result.rssi

                    batteryA = batteryValue(first)
                    batteryB = batteryValue(second)
                    batteryCase = batteryValue(caseLevel)

                    found = true

                    batteryStatus =
                        "Возможные данные AirPods рядом"
                }

                override fun onScanFailed(errorCode: Int) {
                    if (!running) return

                    failed = true
                    batteryStatus =
                        "Ошибка Bluetooth: $errorCode"

                    scanning = false
                }
            }

        try {
            scanner.startScan(callback)

            delay(15000)

            if (!found && !failed) {
    batteryStatus =
        "Диагностика завершена\n" +
        "Сигналы BLE: $totalBLE\n" +
        "Пакеты Apple: $totalApple\n" +
        "Размер пакета: $lastSize\n" +
        "Тип пакета: $lastType"
            }

        } catch (_: SecurityException) {
            batteryStatus =
                "Проверьте разрешения Bluetooth"

        } catch (_: IllegalStateException) {
            batteryStatus =
                "Bluetooth недоступен"

        } finally {
            running = false

            runCatching {
                scanner.stopScan(callback)
            }

            scanning = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement =
            Arrangement.spacedBy(16.dp)
    ) {

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(
                containerColor = Panel
            )
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement =
                    Arrangement.spacedBy(15.dp)
            ) {

                Text(
                    text = "Мои AirPods 4",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp
                )

                Text(
                    text = if (connected)
                        "● @ подключены"
                    else
                        "○ @ не подключены",
                    color = if (connected) Green else Gray
                )

                HorizontalDivider(
                    color = Color(0xFF353538)
                )

                Text(
                    text = "Заряд • Экспериментально",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        Arrangement.SpaceEvenly
                ) {
                    BatteryTile("A", batteryA)
                    BatteryTile("B", batteryB)
                    BatteryTile("Кейс", batteryCase)
                }

                Text(
                    text = batteryStatus,
                    color = Gray,
                    fontSize = 14.sp
                )

                if (scanning) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = Green
                    )
                }

                Button(
                    onClick = {
                        if (scanning) {
                            scanning = false
                            batteryStatus = "Поиск остановлен"
                        } else {
                            val permission =
                                Manifest.permission.BLUETOOTH_SCAN

                            if (
                                ContextCompat.checkSelfPermission(
                                    context,
                                    permission
                                ) == PackageManager.PERMISSION_GRANTED
                            ) {
                                scanning = true
                            } else {
                                scanPermission.launch(permission)
                            }
                        }
                    },
                    enabled = connected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Blue
                    )
                ) {
                    Text(
                        text = if (scanning)
                            "Остановить поиск"
                        else
                            "Проверить заряд",
                        color = Color.White
                    )
                }

                Text(
                    text = "Данные приблизительные. Источник сигнала не подтверждён.",
                    color = Gray,
                    fontSize = 12.sp
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(
                containerColor = Panel
            )
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment =
                    Alignment.CenterHorizontally,
                verticalArrangement =
                    Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Управление музыкой",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        Arrangement.SpaceEvenly,
                    verticalAlignment =
                        Alignment.CenterVertically
                ) {

                    IconButton(
                        onClick = {
                            mediaKey(
                                android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
                            )
                        },
                        modifier = Modifier.size(62.dp)
                    ) {
                        Text(
                            "⏮",
                            color = Color.White,
                            fontSize = 32.sp
                        )
                    }

                    FilledIconButton(
                        onClick = {
                            mediaKey(
                                android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                            )
                        },
                        modifier = Modifier.size(74.dp),
                        colors = IconButtonDefaults
                            .filledIconButtonColors(
                                containerColor = Blue
                            )
                    ) {
                        Text(
                            "⏯",
                            color = Color.White,
                            fontSize = 34.sp
                        )
                    }

                    IconButton(
                        onClick = {
                            mediaKey(
                                android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                            )
                        },
                        modifier = Modifier.size(62.dp)
                    ) {
                        Text(
                            "⏭",
                            color = Color.White,
                            fontSize = 32.sp
                        )
                    }
                }

                HorizontalDivider(
                    color = Color(0xFF353538)
                )

                Text(
                    text = "Громкость: ${volume * 100 / maxVolume}%",
                    color = Color.White,
                    fontSize = 17.sp
                )

                Slider(
                    value = volume.toFloat(),
                    onValueChange = { value ->
                        runCatching {
                            audio.setStreamVolume(
                                android.media.AudioManager.STREAM_MUSIC,
                                value.toInt(),
                                0
                            )

                            volume = audio.getStreamVolume(
                                android.media.AudioManager.STREAM_MUSIC
                            )
                        }
                    },
                    valueRange = 0f..maxVolume.toFloat(),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        Arrangement.spacedBy(12.dp)
                ) {

                    Button(
                        onClick = {
                            changeVolume(
                                android.media.AudioManager.ADJUST_LOWER
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("−", fontSize = 25.sp)
                    }

                    Button(
                        onClick = {
                            changeVolume(
                                android.media.AudioManager.ADJUST_RAISE
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("+", fontSize = 25.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryTile(
    title: String,
    value: String
) {
    val percent = value
        .removeSuffix("%")
        .toIntOrNull()

    val batteryColor = when {
        percent == null -> Gray
        percent <= 20 -> Color(0xFFFF453A)
        percent <= 40 -> Color(0xFFFFD60A)
        else -> Green
    }

    Column(
        horizontalAlignment =
            Alignment.CenterHorizontally,
        verticalArrangement =
            Arrangement.spacedBy(8.dp)
    ) {

        Text(
            text = if (title == "Кейс") "🔋" else "🎧",
            fontSize = 32.sp
        )

        Text(
            text = title,
            color = Gray,
            fontSize = 14.sp
        )

        Text(
            text = value,
            color = batteryColor,
            fontWeight = FontWeight.Bold,
            fontSize = 23.sp
        )
    }
}
val hex = data.joinToString(" ") {
    "%02X".format(it.toInt() and 0xFF)
}

batteryStatus =
    "Тип: $lastType | Размер: $lastSize\n$hex"
lastSize = data.size
