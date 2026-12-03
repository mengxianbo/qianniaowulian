package cn.mengxianbo.qianniaolocal

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper

/**
 * Reports Android's current default route. This is deliberately only route
 * detection; it does not claim that a camera is reachable over that route.
 */
class NetworkRouteMonitor(context: Context) {
    private val connectivity = context.applicationContext
        .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var callback: ConnectivityManager.NetworkCallback? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var listener: ((String) -> Unit)? = null

    fun start(onChanged: (String) -> Unit) {
        stop()
        listener = onChanged
        onChanged(currentRoute())
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = publish()
            override fun onLost(network: Network) = publish()
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = publish()
        }
        callback = networkCallback
        try {
            connectivity.registerDefaultNetworkCallback(networkCallback)
        } catch (_: Exception) {
            onChanged("网络状态不可用")
        }
    }

    fun stop() {
        callback?.let {
            try { connectivity.unregisterNetworkCallback(it) } catch (_: Exception) { }
        }
        callback = null
        listener = null
    }

    private fun publish() {
        mainHandler.post { listener?.invoke(currentRoute()) }
    }

    private fun currentRoute(): String {
        val network = connectivity.activeNetwork ?: return "离线"
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return "网络状态未知"
        val route = when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "移动网络（SIM 4G/5G）"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "以太网"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "其他网络"
        }
        return if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            route
        } else {
            "$route（无互联网能力）"
        }
    }
}
