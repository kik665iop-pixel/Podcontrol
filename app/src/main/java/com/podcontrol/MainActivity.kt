package com.podcontrol

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

data class AirDevice(
    val device: BluetoothDevice,
    val name: String,
    val address: String,
    val rssi: Int,
    val paired: Boolean
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme {
                PodControlApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PodControlApp() {
    val context = LocalContext.current
    val bluetoothManager = remember {
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    }
    val adapter = bluetoothManager.adapter

    var devices by remember { mutableStateOf(emptyList<AirDevice>()) }
    var scanning by remember { mutableStateOf(false) }
    var message by remember {
        mutableStateOf("Разрешите Bluetooth и начните поиск.")
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.values.all { it }
        if (granted) {
            message = "Разрешения получены. Нажмите «Начать поиск»."
        } else {
            message = "Для поиска нужны разрешения Bluetooth."
        }
    }

    val scanner = remember(adapter) {
        adapter?.bluetoothLeScanner
    }

    val callback = remember {
        object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device
                val name = try {
                    device.name ?: result.scanRecord?.deviceName ?: "Без имени"
                } catch (_: SecurityException) {
                    "Без имени"
                }

                val isAirPods = name.contains("airpods", ignoreCase = true) ||
                    name.contains("airpods pro", ignoreCase = true) ||
                    name.contains("airpods max", ignoreCase = true)

                if (!isAirPods) return

                val item = AirDevice(
                    device = device,
                    name = name,
                    address = device.address,
                    rssi = result.rssi,
                    paired = try {
                        device.bondState == BluetoothDevice.BOND_BONDED
                    } catch (_: SecurityException) {
                        false
                    }
                )

                devices = (devices.filterNot { it.address == item.address } + item)
                    .sortedBy { it.name.lowercase() }
            }

            override fun onScanFailed(errorCode: Int) {
                scanning = false
                message = "Ошибка поиска Bluetooth: код $errorCode"
            }
        }
    }

    fun hasBluetoothPermissions(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_SCAN
        ) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
    }

    fun startScan() {
        if (!hasBluetoothPermissions()) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
                )
            )
            return
        }

        if (adapter == null) {
            message = "Устройство не поддерживает Bluetooth."
            return
        }

        if (!adapter.isEnabled) {
            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            message = "Включите Bluetooth в системных настройках."
            return
        }

        devices = emptyList()
        scanning = true
        message = "Поиск AirPods продолжается 15 секунд..."

        try {
            scanner?.startScan(callback)
        } catch (_: SecurityException) {
            scanning = false
            message = "Нет разрешения на сканирование Bluetooth."
        }
    }

    fun stopScan() {
        try {
            scanner?.stopScan(callback)
        } catch (_: SecurityException) {
            // Permission may have been revoked while scanning.
        }
        scanning = false
        message = "Поиск остановлен."
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                scanner?.stopScan(callback)
            } catch (_: SecurityException) {
                // Nothing to clean up.
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "PodControl",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "AirPods для Android",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                },
                actions = {
                    Icon(
                        imageVector = if (adapter?.isEnabled == true) {
                            Icons.Default.Bluetooth
                        } else {
                            Icons.Default.BluetoothDisabled
                        },
                        contentDescription = null,
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Статус",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (scanning) stopScan() else startScan()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(if (scanning) "Остановить" else "Начать поиск")
                        }

                        OutlinedButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                )
                            }
                        ) {
                            Text("Настройки")
                        }
                    }
                }
            }

            Text(
                text = "Найденные AirPods",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (devices.isEmpty()) {
                Text(
                    text = "Пока ничего не найдено. Откройте крышку кейса или включите AirPods Max и нажмите поиск.",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = devices,
                        key = { it.address }
                    ) { item ->
                        DeviceCard(
                            item = item,
                            onPair = {
                                try {
                                    if (item.device.bondState != BluetoothDevice.BOND_BONDED) {
                                        item.device.createBond()
                                        message = "Запущено сопряжение с ${item.name}."
                                    } else {
                                        context.startActivity(
                                            Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                        )
                                    }
                                } catch (_: SecurityException) {
                                    message = "Нет разрешения на управление Bluetooth."
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(
    item: AirDevice,
    onPair: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Сигнал: ${item.rssi} dBm",
                style = MaterialTheme.typography.bodyMedium
            )

            Text(
                text = if (item.paired) {
                    "Статус: сопряжено"
                } else {
                    "Статус: не сопряжено"
                },
                style = MaterialTheme.typography.bodyMedium
            )

            Text(
                text = item.address,
                style = MaterialTheme.typography.labelSmall
            )

            Spacer(modifier = Modifier.height(10.dp))

            Button(onClick = onPair) {
                Text(if (item.paired) "Открыть настройки" else "Сопрячь устройство")
            }
        }
    }
}
