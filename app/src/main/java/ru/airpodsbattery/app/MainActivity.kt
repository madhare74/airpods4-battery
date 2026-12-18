package ru.airpodsbattery.app

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import ru.airpodsbattery.app.scan.ScanController
import ru.airpodsbattery.app.scan.hasScanPermissions
import ru.airpodsbattery.app.ui.AirPodsScreen
import ru.airpodsbattery.app.ui.AirPodsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AirPodsTheme {
                MainScreen()
            }
        }
    }
}

@Composable
private fun MainScreen() {
    val context = LocalContext.current.applicationContext
    val controller = remember { ScanController(context) }
    DisposableEffect(Unit) {
        onDispose { controller.release() }
    }

    var hasPermissions by remember { mutableStateOf(hasScanPermissions(context)) }
    var bluetoothEnabled by remember { mutableStateOf(controller.isBluetoothEnabled()) }
    var autoStarted by remember { mutableStateOf(false) }

    val neededPermissions = arrayOf(
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT,
    )
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasPermissions = hasScanPermissions(context)
        bluetoothEnabled = controller.isBluetoothEnabled()
        if (hasPermissions && bluetoothEnabled) controller.scan()
    }
    val bluetoothLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        bluetoothEnabled = controller.isBluetoothEnabled()
        if (bluetoothEnabled && hasPermissions) controller.scan()
    }

    LaunchedEffect(Unit) {
        hasPermissions = hasScanPermissions(context)
        bluetoothEnabled = controller.isBluetoothEnabled()
        if (!hasPermissions) {
            permissionLauncher.launch(neededPermissions)
        } else if (!autoStarted) {
            autoStarted = true
            if (bluetoothEnabled) controller.scan()
        }
    }

    AirPodsScreen(
        state = controller.state,
        hasPermissions = hasPermissions,
        bluetoothEnabled = bluetoothEnabled,
        onScanClick = {
            hasPermissions = hasScanPermissions(context)
            bluetoothEnabled = controller.isBluetoothEnabled()
            when {
                !hasPermissions -> permissionLauncher.launch(neededPermissions)
                !bluetoothEnabled -> bluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                else -> controller.scan()
            }
        },
        onRequestPermissions = { permissionLauncher.launch(neededPermissions) },
        onEnableBluetooth = {
            if (hasScanPermissions(context)) {
                bluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } else {
                permissionLauncher.launch(neededPermissions)
            }
        },
        onDismissCrash = { controller.clearLastCrash() },
    )
}
