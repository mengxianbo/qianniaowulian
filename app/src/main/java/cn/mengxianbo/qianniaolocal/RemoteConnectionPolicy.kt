package cn.mengxianbo.qianniaolocal

/**
 * Connection decision model for the remote-capable client.
 *
 * This class deliberately does not claim to perform NAT traversal. A P2P or relay
 * transport must be supplied by a compatible camera SDK/edge agent and signaling
 * service before a remote session can be opened.
 */
enum class CameraNetworkKind { WIFI_OR_WIRED, CELLULAR_4G, UNKNOWN }
enum class ConnectionPath { LAN_DIRECT, P2P, RELAY, UNAVAILABLE }

data class RemoteCapabilities(
    val hasLanRtsp: Boolean,
    val hasP2pIdentity: Boolean,
    val hasP2pAdapter: Boolean,
    val hasRelayEndpoint: Boolean,
    val relayConfigured: Boolean
)

data class ConnectionDecision(
    val path: ConnectionPath,
    val explanation: String
)

object RemoteConnectionPolicy {
    fun choose(
        sameLan: Boolean,
        capabilities: RemoteCapabilities
    ): ConnectionDecision {
        if (sameLan && capabilities.hasLanRtsp) {
            return ConnectionDecision(
                ConnectionPath.LAN_DIRECT,
                "同一局域网，优先使用 RTSP/ONVIF 直连"
            )
        }
        if (capabilities.hasP2pIdentity && capabilities.hasP2pAdapter) {
            return ConnectionDecision(
                ConnectionPath.P2P,
                "具备设备身份和 P2P 适配器，可尝试信令协商与 NAT 穿透"
            )
        }
        if (capabilities.hasRelayEndpoint && capabilities.relayConfigured) {
            return ConnectionDecision(
                ConnectionPath.RELAY,
                "P2P 不可用时可通过已配置的安全中继连接"
            )
        }
        return ConnectionDecision(
            ConnectionPath.UNAVAILABLE,
            "缺少可用的远程传输能力：需要摄像头厂商授权 P2P SDK、设备端推流代理，或已部署的中继服务"
        )
    }
}
