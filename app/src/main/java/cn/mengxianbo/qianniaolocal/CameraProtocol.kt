package cn.mengxianbo.qianniaolocal

/**
 * Vendor-neutral camera connection contracts.
 * A UID/SN is not a media URL and must never be treated as proof of ownership.
 */
enum class CameraProtocol { ONVIF, RTSP, HLS, HTTP_FLV, WEBRTC, GB28181, VENDOR_P2P, UNKNOWN }

enum class ConnectionTransport { LAN_DIRECT, P2P, RELAY, VENDOR_CLOUD, NOT_AVAILABLE }

data class CameraIdentity(
    val deviceId: String = "",
    val manufacturer: String = "",
    val model: String = "",
    val serialNumber: String = ""
)

data class CameraEndpoint(
    val protocol: CameraProtocol,
    val uri: String,
    val channelId: String = "",
    val isLocal: Boolean = false,
    val requiresVendorAuthorization: Boolean = false
)

data class CameraCapabilities(
    val liveView: Boolean = false,
    val audioTalk: Boolean = false,
    val ptz: Boolean = false,
    val playback: Boolean = false,
    val alarms: Boolean = false,
    val channelCount: Int = 0
)

data class CameraConnectionCandidate(
    val protocol: CameraProtocol,
    val transport: ConnectionTransport,
    val endpoint: CameraEndpoint?,
    val priority: Int,
    val explanation: String
)

/**
 * Implement one adapter per open standard or authorized vendor SDK.
 * A vendor adapter must not guess private endpoints or bypass device authentication.
 */
interface CameraProtocolAdapter {
    val protocol: CameraProtocol
    fun canHandle(identity: CameraIdentity, endpoints: List<CameraEndpoint>): Boolean
    fun discover(identity: CameraIdentity, endpoints: List<CameraEndpoint>): List<CameraConnectionCandidate>
}

/** Deterministic adapter registry; adapters are ordered by caller-supplied preference. */
class CameraAdapterRegistry(adapters: List<CameraProtocolAdapter>) {
    private val registeredAdapters = adapters.toList()

    fun candidates(
        identity: CameraIdentity,
        endpoints: List<CameraEndpoint>
    ): List<CameraConnectionCandidate> =
        registeredAdapters
            .filter { it.canHandle(identity, endpoints) }
            .flatMap { it.discover(identity, endpoints) }
            .sortedWith(
                compareBy<CameraConnectionCandidate> { it.priority }
                    .thenBy { transportRank(it.transport) }
            )

    private fun transportRank(transport: ConnectionTransport): Int = when (transport) {
        ConnectionTransport.LAN_DIRECT -> 0
        ConnectionTransport.P2P -> 1
        ConnectionTransport.RELAY -> 2
        ConnectionTransport.VENDOR_CLOUD -> 3
        ConnectionTransport.NOT_AVAILABLE -> 4
    }
}
