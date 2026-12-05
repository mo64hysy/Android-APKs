package jp.mo64.wifisilentmode

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import jp.mo64.wifisilentmode.audio.HeadphoneState
import jp.mo64.wifisilentmode.data.AppPrefs
import jp.mo64.wifisilentmode.data.ModeAction
import jp.mo64.wifisilentmode.service.MonitorService
import jp.mo64.wifisilentmode.silent.SilentMode
import jp.mo64.wifisilentmode.wifi.WifiState

class MainActivity : ComponentActivity() {
    private var wifiPermissionGranted by mutableStateOf(false)
    private var notificationPolicyGranted by mutableStateOf(false)
    private fun updatePermissionState() { wifiPermissionGranted = WifiState.hasSsidPermission(this) }
    private fun updateNotificationPolicyState() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationPolicyGranted = manager.isNotificationPolicyAccessGranted
    }

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        updatePermissionState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updatePermissionState()
        updateNotificationPolicyState()
        setContent {
            WifiSilentScreen(
                context = this,
                permissionGranted = wifiPermissionGranted,
                notificationPolicyGranted = notificationPolicyGranted,
                onRequestPermission = { requestWifiPermissions() },
                onOpenSettings = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) },
                onOpenLocationSettings = { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                onOpenNotificationPolicySettings = { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
            )
        }
        requestWifiPermissions()
    }

    override fun onResume() {
        super.onResume()
        updatePermissionState()
        updateNotificationPolicyState()
    }

    private fun requestWifiPermissions() {
        val requested = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.distinct().filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (requested.isNotEmpty()) permissionRequest.launch(requested.toTypedArray())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WifiSilentScreen(
    context: Context,
    permissionGranted: Boolean,
    notificationPolicyGranted: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenNotificationPolicySettings: () -> Unit
) {
    var enabled by remember { mutableStateOf(AppPrefs.enabled(context)) }
    var saved by remember { mutableStateOf(AppPrefs.ssids(context).toList().sorted()) }
    var connected by remember { mutableStateOf(WifiState.connected(context)) }
    var currentSsid by remember { mutableStateOf<String?>(null) }
    var headphonesConnected by remember { mutableStateOf(HeadphoneState.isConnected(context)) }
    var actions by remember { mutableStateOf(AppPrefs.allActions(context)) }

    DisposableEffect(context, permissionGranted) {
        if (permissionGranted) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val callback = WifiState.createNetworkCallback { isWifi, ssid ->
                connected = isWifi
                currentSsid = ssid
            }
            try { cm.registerDefaultNetworkCallback(callback) } catch (_: Exception) { currentSsid = null }
            onDispose { try { cm.unregisterNetworkCallback(callback) } catch (_: Exception) { } }
        } else {
            currentSsid = null
            onDispose { }
        }
    }

    DisposableEffect(context) {
        val callback = HeadphoneState.register(context) { headphonesConnected = it }
        onDispose { HeadphoneState.unregister(context, callback) }
    }

    val isHome = currentSsid?.let { it in saved }
    val eventRows = listOf(
        AppPrefs.WIFI_CONNECTED to "登録Wi-Fiに接続",
        AppPrefs.WIFI_DISCONNECTED to "登録Wi-Fiから切断",
        AppPrefs.WIFI_HEADPHONE_CONNECTED to "Wi-Fiあり時：イヤホン接続",
        AppPrefs.WIFI_HEADPHONE_DISCONNECTED to "Wi-Fiあり時：イヤホン切断",
        AppPrefs.NO_WIFI_HEADPHONE_CONNECTED to "Wi-Fi無し時：イヤホン接続",
        AppPrefs.NO_WIFI_HEADPHONE_DISCONNECTED to "Wi-Fi無し時：イヤホン切断"
    )

    MaterialTheme {
        Scaffold(topBar = { TopAppBar(title = { Text("Wi-Fiマナーモード") }) }) { insets ->
            Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("現在の状態", style = MaterialTheme.typography.titleMedium)
                        Text("Wi-Fi：${currentSsid ?: if (connected) "SSID取得中／取得不可" else "未接続"}")
                        Text("登録Wi-Fi判定：${when { !connected -> "未接続"; isHome == true -> "あり"; isHome == false -> "なし"; else -> "判定保留" }}")
                        Text("イヤホン：${if (headphonesConnected) "接続中" else "未接続"}")
                        Text("モード：${SilentMode.label(context)}")
                    }
                }

                if (!permissionGranted) {
                    Text("バックグラウンドで登録Wi-Fiを判定するには、位置情報を「常に許可」にしてください。位置情報そのものは取得・保存しません。", Modifier.padding(top = 8.dp))
                    Button(onClick = onRequestPermission) { Text("必要な権限を許可") }
                    OutlinedButton(onClick = onOpenSettings) { Text("アプリの権限設定を開く") }
                } else if (connected && currentSsid == null) {
                    Text("SSIDを取得できません。位置情報の設定を確認してください。")
                    OutlinedButton(onClick = onOpenLocationSettings) { Text("位置情報の設定を開く") }
                }

                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("自動切り替え", style = MaterialTheme.typography.titleMedium)
                        Text("登録Wi-Fiとイヤホンの状態を監視", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = enabled, onCheckedChange = { value ->
                        enabled = value
                        AppPrefs.setEnabled(context, value)
                        val service = Intent(context, MonitorService::class.java)
                        if (value) ContextCompat.startForegroundService(context, service) else context.stopService(service)
                    })
                }

                if (!notificationPolicyGranted) {
                    Text("「ミュート」を使うには、通知へのアクセス許可が必要です。", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onOpenNotificationPolicySettings) { Text("通知ポリシーへのアクセスを許可") }
                }

                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("イベントごとの動作", style = MaterialTheme.typography.titleMedium)
                Text("「Wi-Fiあり／無し」は登録済みWi-Fiへの接続状態です。", style = MaterialTheme.typography.bodySmall)

                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(eventRows) { (key, label) ->
                        ActionSetting(
                            title = label,
                            action = actions[key] ?: ModeAction.NONE,
                            onActionChanged = { newAction ->
                                AppPrefs.setAction(context, key, newAction)
                                actions = actions + (key to newAction)
                            }
                        )
                        HorizontalDivider()
                    }
                    item {
                        Spacer(Modifier.height(8.dp))
                        Text("登録Wi-Fi", style = MaterialTheme.typography.titleMedium)
                        Button(
                            onClick = {
                                currentSsid?.let {
                                    AppPrefs.add(context, it)
                                    saved = AppPrefs.ssids(context).toList().sorted()
                                }
                            },
                            enabled = currentSsid != null
                        ) { Text("現在のWi-Fiを登録") }
                        if (saved.isEmpty()) Text("登録済みWi-Fiはありません")
                        saved.forEach { name ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(name, Modifier.weight(1f).padding(top = 12.dp))
                                TextButton(onClick = {
                                    AppPrefs.remove(context, name)
                                    saved = AppPrefs.ssids(context).toList().sorted()
                                }) { Text("削除") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionSetting(title: String, action: ModeAction, onActionChanged: (ModeAction) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, Modifier.weight(1f).padding(top = 10.dp))
        Box {
            OutlinedButton(onClick = { expanded = true }) { Text(action.label) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                ModeAction.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            onActionChanged(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}
