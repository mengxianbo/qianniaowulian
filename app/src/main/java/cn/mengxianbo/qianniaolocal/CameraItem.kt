package cn.mengxianbo.qianniaolocal

data class CameraItem(
    val id: String,
    val name: String,
    val rtspUrl: String,
    val host: String,
    val deviceId: String = ""
)
