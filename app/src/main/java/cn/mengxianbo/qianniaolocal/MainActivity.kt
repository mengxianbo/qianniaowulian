package cn.mengxianbo.qianniaolocal

import android.graphics.Color
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.net.URI
import java.util.UUID

class MainActivity : AppCompatActivity() {
    private lateinit var store: CameraStore
    private lateinit var list: LinearLayout
    private lateinit var playerView: PlayerView
    private var player: ExoPlayer? = null
    private val cameras = mutableListOf<CameraItem>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = CameraStore(this)
        cameras += store.load()
        buildUi()
        renderCameras()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(244, 246, 248)) }
        root.addView(TextView(this).apply {
            text = "千鸟物联 Lite\n本地摄像头监控 · 无需云账号"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(20, 22, 20, 20)
            setBackgroundColor(Color.rgb(16, 32, 44))
        }, LinearLayout.LayoutParams(-1, -2))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(12, 10, 12, 4) }
        actions.addView(actionButton("添加摄像头") { showAddDialog() }, LinearLayout.LayoutParams(0, 48, 1f))
        actions.addView(actionButton("搜索 ONVIF") { discoverOnvif() }, LinearLayout.LayoutParams(0, 48, 1f))
        root.addView(actions)
        playerView = PlayerView(this).apply { useController = true; setBackgroundColor(Color.BLACK) }
        root.addView(playerView, LinearLayout.LayoutParams(-1, 230))
        root.addView(TextView(this).apply {
            text = "我的设备"; textSize = 17f; setTextColor(Color.rgb(30, 42, 52)); setPadding(16, 14, 16, 8)
        })
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(12, 0, 12, 16) }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; setOnClickListener { action() }
    }

    private fun renderCameras() {
        list.removeAllViews()
        if (cameras.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "还没有摄像头。点击“添加摄像头”填写 RTSP 地址，或搜索局域网 ONVIF 设备。"
                textSize = 14f; setTextColor(Color.DKGRAY); setPadding(12, 20, 12, 20)
            })
            return
        }
        cameras.forEach { camera ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(14, 12, 14, 12); setBackgroundColor(Color.WHITE) }
            row.addView(TextView(this).apply { text = camera.name; textSize = 16f; setTextColor(Color.BLACK) })
            row.addView(TextView(this).apply { text = camera.host; textSize = 12f; setTextColor(Color.GRAY) })
            val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            buttons.addView(actionButton("播放") { play(camera) }, LinearLayout.LayoutParams(0, 44, 1f))
            buttons.addView(actionButton("删除") {
                cameras.removeAll { it.id == camera.id }; store.save(cameras); renderCameras()
            }, LinearLayout.LayoutParams(0, 44, 1f))
            row.addView(buttons)
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 10 })
        }
    }

    private fun showAddDialog() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(22, 8, 22, 0) }
        val name = EditText(this).apply { hint = "设备名称，例如：客厅摄像头" }
        val rtsp = EditText(this).apply {
            hint = "RTSP 地址，例如 rtsp://192.168.1.10:554/stream1"; setSingleLine(true)
        }
        panel.addView(name); panel.addView(rtsp)
        AlertDialog.Builder(this).setTitle("添加本地摄像头")
            .setMessage("请输入摄像头的 RTSP 视频流地址。ONVIF 搜索结果是设备服务地址，不是 RTSP 地址。设备账号密码仍由摄像头验证。")
            .setView(panel).setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val url = rtsp.text.toString().trim()
                if (!url.startsWith("rtsp://")) {
                    Toast.makeText(this, "请输入有效的 rtsp:// 地址", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val host = try { URI(url).host ?: "未知设备" } catch (_: Exception) { "未知设备" }
                cameras += CameraItem(UUID.randomUUID().toString(), name.text.toString().ifBlank { host }, url, host)
                store.save(cameras); renderCameras()
            }.show()
    }

    private fun discoverOnvif() {
        Toast.makeText(this, "正在搜索局域网 ONVIF 设备…", Toast.LENGTH_SHORT).show()
        OnvifDiscovery.discover(this) { endpoints ->
            runOnUiThread {
                if (endpoints.isEmpty()) {
                    AlertDialog.Builder(this).setMessage("没有发现 ONVIF 设备。请确认手机和摄像头在同一局域网，并允许 Wi-Fi 组播。也可以手动填写 RTSP 地址。")
                        .setPositiveButton("知道了", null).show()
                } else {
                    AlertDialog.Builder(this).setTitle("发现 ${endpoints.size} 个 ONVIF 服务")
                        .setItems(endpoints.toTypedArray()) { _, which ->
                            AlertDialog.Builder(this)
                                .setTitle("ONVIF 服务地址")
                                .setMessage(endpoints[which] + "\n\n这是 ONVIF 管理服务地址，不是视频流地址。下一阶段会实现 GetStreamUri 自动获取 RTSP。当前请从摄像头设置中获取 RTSP 地址。")
                                .setPositiveButton("手动添加 RTSP") { _, _ -> showAddDialog() }
                                .setNegativeButton("关闭", null).show()
                        }
                        .setNegativeButton("关闭", null).show()
                }
            }
        }
    }

    private fun play(camera: CameraItem) {
        releasePlayer()
        player = ExoPlayer.Builder(this).build().also { exo ->
            playerView.player = exo
            exo.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    Toast.makeText(this@MainActivity, "播放失败：${error.errorCodeName}", Toast.LENGTH_LONG).show()
                }
            })
            exo.setMediaItem(MediaItem.fromUri(camera.rtspUrl))
            exo.prepare()
            exo.playWhenReady = true
        }
    }

    private fun releasePlayer() { playerView.player = null; player?.release(); player = null }
    override fun onStop() { super.onStop(); releasePlayer() }
    override fun onDestroy() { releasePlayer(); super.onDestroy() }
}
