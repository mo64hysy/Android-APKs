package jp.mo64.wifisilentmode.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.net.ConnectivityManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import jp.mo64.wifisilentmode.audio.HeadphoneState
import jp.mo64.wifisilentmode.data.AppPrefs
import jp.mo64.wifisilentmode.data.ModeAction
import jp.mo64.wifisilentmode.silent.SilentMode
import jp.mo64.wifisilentmode.wifi.WifiState

class MonitorService : Service() {
    private lateinit var cm: ConnectivityManager
    private lateinit var networkCallback: ConnectivityManager.NetworkCallback
    private var audioCallback: AudioDeviceCallback? = null
    private var lastHome: Boolean? = null
    private var lastHeadphones: Boolean = false
    private var ssidUnavailableNoticeShown = false

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("wifi_auto", "Wi-Fi自動切り替え", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = notice("Wi-Fi・イヤホン状態を監視中")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(7, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(7, notification)
        }

        lastHeadphones = HeadphoneState.isConnected(this)
        audioCallback = HeadphoneState.register(this) { connected ->
            if (connected == lastHeadphones) return@register
            lastHeadphones = connected
            val home = lastHome ?: return@register
            val key = when {
                home && connected -> AppPrefs.WIFI_HEADPHONE_CONNECTED
                home && !connected -> AppPrefs.WIFI_HEADPHONE_DISCONNECTED
                !home && connected -> AppPrefs.NO_WIFI_HEADPHONE_CONNECTED
                else -> AppPrefs.NO_WIFI_HEADPHONE_DISCONNECTED
            }
            execute(key, if (connected) "イヤホン接続" else "イヤホン切断")
        }

        cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        networkCallback = WifiState.createNetworkCallback { connected, ssid -> applyNetworkState(connected, ssid) }
        try {
            cm.registerDefaultNetworkCallback(networkCallback)
        } catch (_: Exception) {
            nm.notify(7, notice("Wi-Fi監視を開始できませんでした"))
        }
    }

    private fun applyNetworkState(connected: Boolean, ssid: String?) {
        if (!AppPrefs.enabled(this)) return
        if (connected && ssid == null) {
            if (!ssidUnavailableNoticeShown) {
                getSystemService(NotificationManager::class.java).notify(7, notice("SSID取得不可：位置情報の権限と設定を確認してください"))
                ssidUnavailableNoticeShown = true
            }
            return
        }

        ssidUnavailableNoticeShown = false
        val home = connected && ssid in AppPrefs.ssids(this)
        if (lastHome == home) return
        lastHome = home
        execute(
            if (home) AppPrefs.WIFI_CONNECTED else AppPrefs.WIFI_DISCONNECTED,
            if (home) "登録Wi-Fi接続" else "登録Wi-Fi切断"
        )
    }

    private fun execute(key: String, eventLabel: String) {
        if (!AppPrefs.enabled(this)) return
        val action = AppPrefs.action(this, key)
        if (action == ModeAction.NONE) {
            getSystemService(NotificationManager::class.java).notify(7, notice("$eventLabel：切り替え無し"))
            return
        }
        val applied = SilentMode.apply(this, action)
        val message = if (applied) {
            "$eventLabel：${action.label}"
        } else if (action == ModeAction.SILENT) {
            "$eventLabel：ミュート不可（通知ポリシーへのアクセスを許可してください）"
        } else {
            "$eventLabel：切り替えに失敗しました"
        }
        getSystemService(NotificationManager::class.java).notify(7, notice(message))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        try { cm.unregisterNetworkCallback(networkCallback) } catch (_: Exception) { }
        audioCallback?.let { try { HeadphoneState.unregister(this, it) } catch (_: Exception) { } }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notice(s: String) = NotificationCompat.Builder(this, "wifi_auto")
        .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
        .setContentTitle("Wi-Fiマナーモード")
        .setContentText(s)
        .setOngoing(true)
        .build()
}
