package cn.mengxianbo.qianniaolocal

data class CameraChannel(
    val id: String,
    val name: String,
    val rtspUrl: String,
    val profileToken: String = "",
    val sourceToken: String = ""
)

data class CameraItem(
    val id: String,
    val name: String,
    val rtspUrl: String,
    val host: String,
    val deviceId: String = "",
    val channels: List<CameraChannel> = emptyList()
) {
    fun playableChannels(): List<CameraChannel> =
        channels.ifEmpty { listOf(CameraChannel("main", "画面 1", rtspUrl)) }
}
