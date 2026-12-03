package cn.mengxianbo.qianniaolocal

import android.graphics.Color
import android.graphics.Bitmap
import android.content.Intent
import android.net.Uri
import android.widget.ImageView
import android.widget.GridLayout
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import java.io.FileOutputStream
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.ui.PlayerView
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import org.json.JSONObject
import java.net.URI
import java.util.UUID

class MainActivity : AppCompatActivity() {
    private lateinit var store: CameraStore
    private lateinit var list: LinearLayout
    private lateinit var networkStatusView: TextView
    private val networkRouteMonitor by lazy { NetworkRouteMonitor(this) }
    private lateinit var previewGrid: GridLayout
    private val previewViews = mutableListOf<PlayerView>()
    private val previewPlayers = mutableListOf<ExoPlayer?>()
    private lateinit var qrLauncher: ActivityResultLauncher<ScanOptions>
    private lateinit var galleryLauncher: ActivityResultLauncher<String>
    private val cameras = mutableListOf<CameraItem>()
    private val previewCameraIds = mutableListOf<String?>(null, null, null)
    private val previewChannelIndexes = mutableListOf(0, 0, 0)
    private val ink = Color.rgb(24, 39, 54)
    private val muted = Color.rgb(111, 126, 140)
    private val blue = Color.rgb(28, 112, 210)
    private val page = Color.rgb(242, 246, 250)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        qrLauncher = registerForActivityResult(ScanContract()) { result ->
            val contents = result.contents
            if (contents.isNullOrBlank()) Toast.makeText(this, "已取消扫码", Toast.LENGTH_SHORT).show()
            else handleQrResult(contents)
        }
        galleryLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) decodeGalleryQr(uri)
        }
        store = CameraStore(this)
        cameras += store.load()
        previewCameraIds.clear()
        previewChannelIndexes.clear()
        store.loadPreviewSlots().forEach { saved ->
            val parts = saved?.split("::", limit = 2)
            previewCameraIds.add(parts?.getOrNull(0)?.takeIf { it.isNotBlank() })
            previewChannelIndexes.add(parts?.getOrNull(1)?.toIntOrNull() ?: 0)
        }
        buildUi()
        renderCameras()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun previewColumnCount(activeCount: Int): Int = when {
        activeCount <= 1 -> 1
        activeCount <= 4 -> 2
        activeCount <= 9 -> 3
        else -> 4
    }

    private fun ensurePreviewSlot(index: Int) {
        while (previewViews.size <= index) {
            val slot = previewViews.size
            val view = PlayerView(this).apply {
                useController = true
                setBackgroundColor(Color.BLACK)
                visibility = if (previewCameraIds.getOrNull(slot) != null) View.VISIBLE else View.GONE
            }
            previewViews += view
            previewPlayers += null
            previewGrid.addView(view)
        }
        updatePreviewGridLayout()
    }

    private fun updatePreviewGridLayout() {
        if (!::previewGrid.isInitialized) return
        val activeCount = previewCameraIds.count { it != null }
        previewGrid.visibility = if (activeCount == 0) View.GONE else View.VISIBLE
        val columns = previewColumnCount(activeCount)
        previewGrid.columnCount = columns
        previewGrid.rowCount = maxOf(1, (previewViews.size + columns - 1) / columns)
        previewViews.forEachIndexed { index, view ->
            view.layoutParams = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(if (activeCount == 1) 250 else 190)
                columnSpec = GridLayout.spec(index % columns, 1, 1f)
                rowSpec = GridLayout.spec(index / columns)
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
        }
    }

    private fun compactPreviewSlots() {
        val activeSlots = previewCameraIds.indices.filter { previewCameraIds[it] != null }
        val ids = activeSlots.map { previewCameraIds[it]!! }
        val channelIndexes = activeSlots.map { previewChannelIndexes[it] }
        val players = activeSlots.map { previewPlayers.getOrNull(it) }
        previewViews.forEach { it.player = null }
        previewGrid.removeAllViews()
        previewViews.clear()
        previewPlayers.clear()
        previewCameraIds.clear()
        previewCameraIds.addAll(ids)
        previewChannelIndexes.clear()
        previewChannelIndexes.addAll(channelIndexes)
        players.forEachIndexed { index, player ->
            ensurePreviewSlot(index)
            previewPlayers[index] = player
            previewViews[index].player = player
            previewViews[index].visibility = View.VISIBLE
        }
        updatePreviewGridLayout()
        savePreviewBindings()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(page) }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            setBackgroundColor(Color.rgb(15, 34, 52))
        }
        header.addView(TextView(this).apply {
            text = "监控系统"; textSize = 23f; setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        header.addView(TextView(this).apply {
            text = "P2P 优先 · 中继兜底 · Wi-Fi / 4G / 5G"; textSize = 13f
            setTextColor(Color.rgb(190, 207, 222)); setPadding(0, dp(5), 0, 0)
        })
        networkStatusView = TextView(this).apply {
            text = "当前网络：检测中  |  远程链路：等待 P2P 服务接入"
            textSize = 12f; setTextColor(Color.rgb(190, 207, 222)); setPadding(0, dp(7), 0, 0)
        }
        header.addView(networkStatusView)
        root.addView(header)

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(22))
        }
        scroll.addView(content)

        val quickCard = card()
        quickCard.addView(TextView(this).apply {
            text = "添加摄像头"; textSize = 18f; setTextColor(ink)
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        quickCard.addView(TextView(this).apply {
            text = "扫描设备二维码、搜索局域网 ONVIF，或手动添加 RTSP"
            textSize = 13f; setTextColor(muted); setPadding(0, dp(5), 0, dp(12))
        })
        quickCard.addView(primaryButton("▦  扫码添加摄像头") { startQrScan() },
            LinearLayout.LayoutParams(-1, dp(50)))
        quickCard.addView(secondaryButton("从相册选择二维码图片") { galleryLauncher.launch("image/*") },
            LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(7) })
        val secondary = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        secondary.addView(secondaryButton("搜索局域网") { discoverOnvif() },
            LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) })
        secondary.addView(secondaryButton("手动添加") { showAddDialog() },
            LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginStart = dp(6) })
        quickCard.addView(secondary)
        content.addView(quickCard)

        content.addView(sectionTitle("实时预览", "根据已分配的视频通道自动调整画面布局；支持多设备、多通道，数量较多时自动增加行列"))
        previewGrid = GridLayout(this).apply { columnCount = 1; rowCount = 1; setBackgroundColor(Color.BLACK) }
        previewCameraIds.indices.forEach { ensurePreviewSlot(it) }
        content.addView(previewGrid, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8); bottomMargin = dp(18)
        })

        val deviceHeader = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; orientation = LinearLayout.HORIZONTAL }
        deviceHeader.addView(TextView(this).apply {
            text = "我的设备"; textSize = 18f; setTextColor(ink); setTypeface(null, android.graphics.Typeface.BOLD)
        })
        deviceHeader.addView(TextView(this).apply {
            text = "  ${cameras.size} 台"; textSize = 12f; setTextColor(muted)
        })
        content.addView(deviceHeader)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        content.addView(TextView(this).apply {
            text = "远程观看目标：手机流量或异地 Wi-Fi 均可连接。当前构建仍需接入设备 P2P SDK 或边缘网关及信令/中继服务；仅有 UID 的 4G 摄像头不能直接远程播放。详见仓库 REMOTE-ARCHITECTURE.md。"
            textSize = 12f; setTextColor(muted); setPadding(dp(4), dp(14), dp(4), 0)
        })
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        setBackgroundColor(Color.WHITE)
        elevation = dp(2).toFloat()
    }

    private fun sectionTitle(title: String, subtitle: String): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(18), 0, 0) }
        box.addView(TextView(this).apply {
            text = title; textSize = 18f; setTextColor(ink); setTypeface(null, android.graphics.Typeface.BOLD)
        })
        box.addView(TextView(this).apply {
            text = subtitle; textSize = 12f; setTextColor(muted); setPadding(0, dp(3), 0, 0)
        })
        return box
    }

    private fun primaryButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 15f; setTextColor(Color.WHITE)
        setBackgroundTintList(android.content.res.ColorStateList.valueOf(blue))
        setOnClickListener { action() }
    }

    private fun secondaryButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 13f; setTextColor(ink)
        setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(231, 239, 247)))
        setOnClickListener { action() }
    }

    private fun startQrScan() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("请扫描摄像头机身二维码")
            setBeepEnabled(false)
            setOrientationLocked(true)
            setCaptureActivity(PortraitCaptureActivity::class.java)
        }
        qrLauncher.launch(options)
    }

    private fun handleQrResult(raw: String) {
        val value = raw.trim()
        var name = ""
        var host = ""
        var stream = ""
        var uid = ""
        var channels = emptyList<CameraChannel>()
        try {
            if (value.startsWith("{")) {
                val json = JSONObject(value)
                name = json.firstString("name", "deviceName", "devName", "cameraName", "title")
                host = json.firstString("ip", "host", "address", "ipAddress", "lanIp")
                stream = json.firstString("rtsp", "rtspUrl", "streamUrl", "videoUrl", "url")
                uid = json.firstString("deviceId", "uid", "sn", "serial", "serialNumber", "deviceCode")
                val array = json.optJSONArray("channels") ?: json.optJSONArray("streams")
                if (array != null) {
                    channels = (0 until array.length()).mapNotNull { index ->
                        val item = array.optJSONObject(index) ?: return@mapNotNull null
                        val uri = item.firstString("rtsp", "rtspUrl", "url", "streamUrl")
                        if (!uri.startsWith("rtsp://", true)) return@mapNotNull null
                        CameraChannel(
                            item.firstString("id", "channelId", "token").ifBlank { "qr-$index" },
                            item.firstString("name", "channelName", "title").ifBlank { "画面 ${index + 1}" },
                            uri,
                            item.firstString("profileToken"),
                            item.firstString("sourceToken")
                        )
                    }
                }
            }
        } catch (_: Exception) { }

        // Some manufacturers encode a plain RTSP URI inside a longer QR payload.
        if (stream.isBlank()) {
            stream = Regex("rtsp://[^\\s\\\"'<>]+", RegexOption.IGNORE_CASE)
                .find(value)?.value?.trimEnd(',', ';', ')', ']') ?: ""
        }
        if (stream.startsWith("rtsp://", true) && channels.isEmpty()) {
            saveCamera(name, stream, host, uid)
            return
        }
        if (channels.isNotEmpty()) {
            val resolvedHost = host.ifBlank {
                try { URI(channels.first().rtspUrl).host ?: "" } catch (_: Exception) { "" }
            }
            saveCameraChannels(name.ifBlank { "二维码摄像头" }, resolvedHost, channels)
            return
        }
        if (value.startsWith("rtsp://", true)) {
            saveCamera(name, value, "", uid)
            return
        }
        if (host.isBlank() && looksLikeHost(value)) host = value
        if (host.isNotBlank()) {
            connectQrHost(host, name, uid)
            return
        }

        val id = uid.ifBlank { value.take(160) }
        AlertDialog.Builder(this).setTitle("已识别设备二维码")
            .setMessage("设备信息：\\n${id}\\n\\n二维码没有提供可直接播放的 RTSP 地址或可访问的 ONVIF 服务地址。若这是厂商云/P2P 的 UID，需要对应品牌的公开 SDK 或 API 才能自动连接。")
            .setPositiveButton("知道了", null)
            .setNeutralButton("手动添加 RTSP") { _, _ -> showAddDialog(prefillName = name) }
            .show()
    }

    /** Try ONVIF discovery for the QR's IP; ask for credentials only if anonymous access fails. */
    private fun connectQrHost(host: String, name: String, uid: String) {
        Toast.makeText(this, "正在识别设备 $host 并尝试自动连接…", Toast.LENGTH_LONG).show()
        OnvifDiscovery.discover(this) { endpoints ->
            val matching = endpoints.firstOrNull { endpoint ->
                try { URI(endpoint).host.equals(host.substringBefore(':').removePrefix("[").removeSuffix("]"), true) }
                catch (_: Exception) { false }
            }
            runOnUiThread {
                if (matching == null) {
                    AlertDialog.Builder(this).setTitle("已识别设备 IP")
                        .setMessage("$host\\n没有发现可用的 ONVIF 服务。设备可能使用厂商私有协议，或手机当前不在摄像头局域网。")
                        .setPositiveButton("重试搜索") { _, _ -> connectQrHost(host, name, uid) }
                        .setNeutralButton("手动填写 RTSP") { _, _ -> showAddDialog(prefillName = name, prefillHost = host) }
                        .setNegativeButton("取消", null).show()
                } else {
                    tryQrOnvif(matching, host, name, uid)
                }
            }
        }
    }

    private fun tryQrOnvif(endpoint: String, host: String, name: String, uid: String) {
        Thread {
            try {
                val streams = OnvifClient.getStreamUris(endpoint, "", "")
                val channels = streams.mapIndexed { index, stream ->
                    CameraChannel(
                        stream.sourceToken.ifBlank { stream.profileToken },
                        "镜头 ${index + 1}",
                        stream.rtspUri,
                        stream.profileToken,
                        stream.sourceToken
                    )
                }
                runOnUiThread {
                    saveCameraChannels(name.ifBlank { "ONVIF 摄像头" }, host, channels)
                    Toast.makeText(this, "已自动连接并保存设备 ${uid.takeIf { it.isNotBlank() }?.let { "($it)" } ?: ""}", Toast.LENGTH_LONG).show()
                }
            } catch (_: Exception) {
                runOnUiThread { showOnvifCredentials(endpoint) }
            }
        }.start()
    }

    private fun JSONObject.firstString(vararg keys: String): String {
        for (key in keys) {
            val v = optString(key).trim()
            if (v.isNotBlank() && v != "null") return v
        }
        return ""
    }

    private fun looksLikeHost(value: String): Boolean {
        val v = value.removePrefix("http://").removePrefix("https://").substringBefore("/")
        return v.matches(Regex("^[0-9]{1,3}(\\.[0-9]{1,3}){3}(:[0-9]{1,5})?$")) ||
            v.matches(Regex("^[a-zA-Z0-9.-]+(:[0-9]{1,5})?$"))
    }

    private fun showAddDialog(prefillName: String = "", prefillHost: String = "", prefillUrl: String = "") {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0) }
        val name = EditText(this).apply { hint = "设备名称，例如：客厅摄像头"; setText(prefillName) }
        val host = EditText(this).apply { hint = "摄像头局域网 IP"; setText(prefillHost); setSingleLine(true) }
        val rtsp = EditText(this).apply {
            hint = "完整 RTSP 地址，例如 rtsp://192.168.1.10:554/stream1"
            setText(prefillUrl); setSingleLine(true)
        }
        panel.addView(name); panel.addView(host); panel.addView(rtsp)
        AlertDialog.Builder(this).setTitle("添加本地摄像头")
            .setMessage("请输入摄像头的 RTSP 视频流地址。二维码或 ONVIF 搜索得到的 IP/服务地址不一定是视频流地址，请勿猜测通道路径。")
            .setView(panel).setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val url = rtsp.text.toString().trim()
                if (!url.startsWith("rtsp://", true)) {
                    Toast.makeText(this, "请填写完整的 rtsp:// 视频流地址", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                saveCamera(name.text.toString(), url, host.text.toString().trim())
            }.show()
    }

    private fun saveCamera(name: String, url: String, suppliedHost: String, deviceId: String = "") {
        if (!url.startsWith("rtsp://", true)) {
            Toast.makeText(this, "不是有效的 RTSP 地址", Toast.LENGTH_LONG).show(); return
        }
        val host = suppliedHost.ifBlank { try { URI(url).host ?: "未知设备" } catch (_: Exception) { "未知设备" } }
        val existing = cameras.firstOrNull { it.rtspUrl == url }
        val camera = if (existing != null) {
            existing.copy(
                name = name.ifBlank { existing.name },
                host = host,
                deviceId = deviceId.ifBlank { existing.deviceId }
            ).also { cameras[cameras.indexOf(existing)] = it }
        } else {
            CameraItem(UUID.randomUUID().toString(), name.ifBlank { host }, url, host, deviceId)
                .also { cameras += it }
        }
        store.save(cameras)
        renderCameras()
        autoAssignCameraChannels(camera)
        Toast.makeText(this, "摄像头已保存，正在连接并打开预览", Toast.LENGTH_SHORT).show()
    }

    private fun renderCameras() {
        list.removeAllViews()
        if (cameras.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(dp(18), dp(22), dp(18), dp(22)); setBackgroundColor(Color.WHITE)
            }
            empty.addView(TextView(this).apply {
                text = "还没有添加摄像头"; textSize = 16f; setTextColor(ink)
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            empty.addView(TextView(this).apply {
                text = "扫码添加、搜索局域网设备，或手动填写 RTSP 地址"
                textSize = 12f; setTextColor(muted); setPadding(0, dp(6), 0, 0)
            })
            list.addView(empty); return
        }
        cameras.forEach { camera ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12))
                setBackgroundColor(Color.WHITE); elevation = dp(1).toFloat()
            }
            val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            titleRow.addView(TextView(this).apply {
                text = camera.name; textSize = 16f; setTextColor(ink); setTypeface(null, android.graphics.Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            titleRow.addView(TextView(this).apply {
                text = "本地设备"; textSize = 10f; setTextColor(Color.rgb(28, 130, 90))
                setPadding(dp(7), dp(4), dp(7), dp(4)); setBackgroundColor(Color.rgb(229, 246, 238))
            })
            row.addView(titleRow)
            row.addView(TextView(this).apply {
                text = if (camera.deviceId.isBlank()) camera.host else "${camera.host}  ·  ID: ${camera.deviceId}"
                textSize = 12f; setTextColor(muted); setPadding(0, dp(4), 0, dp(8))
            })
            val channels = camera.playableChannels()
            row.addView(TextView(this).apply {
                text = "已识别 ${channels.size} 路独立视频通道"
                textSize = 12f
                setTextColor(if (channels.size > 1) Color.rgb(28, 130, 90) else muted)
                setPadding(0, dp(2), 0, dp(6))
            })
            row.addView(primaryButton("自动分配全部 ${channels.size} 路画面") {
                autoAssignCameraChannels(camera)
            }, LinearLayout.LayoutParams(-1, dp(40)))
            val channelButtons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            channels.forEachIndexed { channelIndex, channel ->
                channelButtons.addView(secondaryButton(channel.name) {
                    val targetSlot = previewCameraIds.indexOfFirst { it == null }
                        .let { if (it >= 0) it else previewCameraIds.size }
                    playInSlot(camera, targetSlot, channelIndex)
                }, LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                    if (channelIndex > 0) marginStart = dp(4)
                })
            }
            row.addView(channelButtons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(secondaryButton("分享连接") { confirmShare(camera) },
                LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) })
            actions.addView(secondaryButton("删除") {
                cameras.removeAll { it.id == camera.id }
                previewCameraIds.indices.forEach { slot ->
                    if (previewCameraIds[slot] == camera.id) {
                        previewCameraIds[slot] = null
                        previewPlayers[slot]?.release()
                        previewPlayers[slot] = null
                        previewViews[slot].player = null
                        previewViews[slot].visibility = View.GONE
                        previewChannelIndexes[slot] = 0
                    }
                }
                compactPreviewSlots()
                store.save(cameras)
                renderCameras()
            }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(4) })
            row.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
    }

    private fun discoverOnvif() {
        Toast.makeText(this, "正在搜索局域网 ONVIF 设备…", Toast.LENGTH_SHORT).show()
        OnvifDiscovery.discover(this) { endpoints ->
            runOnUiThread {
                if (endpoints.isEmpty()) {
                    AlertDialog.Builder(this).setMessage("没有发现 ONVIF 设备。请确认手机和摄像头在同一局域网，并允许 Wi-Fi 组播。")
                        .setPositiveButton("知道了", null).show()
                } else {
                    val labels = endpoints.map { endpoint ->
                        val ip = try { URI(endpoint).host ?: "未知 IP" } catch (_: Exception) { "未知 IP" }
                        "$ip    ·    ONVIF"
                    }.toTypedArray()
                    AlertDialog.Builder(this).setTitle("发现 ${endpoints.size} 个 ONVIF 设备")
                        .setItems(labels) { _, which ->
                            showOnvifCredentials(endpoints[which])
                        }.setNegativeButton("关闭", null).show()
                }
            }
        }
    }

    private fun showOnvifCredentials(endpoint: String) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
        }
        val username = EditText(this).apply {
            hint = "摄像头 ONVIF 用户名（可留空尝试匿名）"
            setSingleLine(true)
        }
        val password = EditText(this).apply {
            hint = "摄像头密码"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        panel.addView(username)
        panel.addView(password)
        AlertDialog.Builder(this).setTitle("获取 ONVIF 视频流")
            .setMessage("$endpoint\n\n输入摄像头本地 ONVIF 账户。账号仅保存在本机加密存储中，不会发送到任何厂商云服务。")
            .setView(panel).setNegativeButton("取消", null)
            .setPositiveButton("连接并获取视频流") { _, _ ->
                val user = username.text.toString().trim()
                val pass = password.text.toString()
                Toast.makeText(this, "正在读取设备媒体配置…", Toast.LENGTH_SHORT).show()
                Thread {
                    try {
                        val streams = OnvifClient.getStreamUris(endpoint, user, pass)
                        val channels = streams.mapIndexed { index, stream ->
                            val playbackUri = if (user.isNotBlank() && URI(stream.rtspUri).userInfo == null) {
                                val encodedUser = java.net.URLEncoder.encode(user, "UTF-8")
                                val encodedPass = java.net.URLEncoder.encode(pass, "UTF-8")
                                stream.rtspUri.replace("://", "://$encodedUser:$encodedPass@")
                            } else stream.rtspUri
                            CameraChannel(
                                stream.sourceToken.ifBlank { stream.profileToken },
                                "镜头 ${index + 1}",
                                playbackUri,
                                stream.profileToken,
                                stream.sourceToken
                            )
                        }
                        runOnUiThread {
                            val host = try { URI(endpoint).host ?: "" } catch (_: Exception) { "" }
                            val addressList = channels.mapIndexed { index, channel ->
                                "${index + 1}. ${channel.name}\n${maskRtspCredentials(channel.rtspUrl)}"
                            }.joinToString("\n\n")
                            AlertDialog.Builder(this)
                                .setTitle("自动识别完成")
                                .setMessage("设备 IP：$host\n识别到 ${channels.size} 路视频流\n\n完整 RTSP 地址：\n$addressList\n\n地址已从摄像头 ONVIF 服务读取，不是猜测生成。")
                                .setNegativeButton("暂不保存", null)
                                .setPositiveButton("保存并连接") { _, _ ->
                                    saveCameraChannels("ONVIF 摄像头", host, channels)
                                    Toast.makeText(this, "设备 IP 和 ${channels.size} 路 RTSP 地址已加密保存", Toast.LENGTH_LONG).show()
                                }.show()
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            AlertDialog.Builder(this).setTitle("ONVIF 获取失败")
                                .setMessage(e.message ?: "未知错误")
                                .setPositiveButton("重试", null).show()
                        }
                    }
                }.start()
            }.show()
    }

    /** Hide embedded RTSP credentials in dialogs; the actual URI remains in encrypted local storage. */
    private fun maskRtspCredentials(uri: String): String =
        uri.replace(Regex("(?i)(rtsp://)[^/@]+@")) { match -> match.groupValues[1] + "***@" }

    private fun saveCameraChannels(name: String, host: String, channels: List<CameraChannel>) {
        if (channels.isEmpty()) {
            Toast.makeText(this, "设备没有提供可用视频通道", Toast.LENGTH_LONG).show()
            return
        }
        val existing = cameras.firstOrNull { it.host == host && host.isNotBlank() }
        val camera = if (existing != null) {
            existing.copy(
                name = name.ifBlank { existing.name },
                rtspUrl = channels.first().rtspUrl,
                channels = channels
            ).also { updated -> cameras[cameras.indexOf(existing)] = updated }
        } else {
            CameraItem(
                UUID.randomUUID().toString(),
                name.ifBlank { host },
                channels.first().rtspUrl,
                host,
                host,
                channels
            ).also { cameras += it }
        }
        store.save(cameras)
        renderCameras()
        autoAssignCameraChannels(camera)
    }

    private fun autoAssignCameraChannels(camera: CameraItem) {
        val channels = camera.playableChannels()
        // Keep this camera's existing slot positions; never evict another device.
        val alreadyAssigned = previewCameraIds.indices.filter { previewCameraIds[it] == camera.id }
        val assignedIndexes = alreadyAssigned.map { previewChannelIndexes[it] }.toMutableSet()
        val pending = channels.indices.filter { it !in assignedIndexes }.toMutableList()
        var added = 0

        // Refresh channels already shown for this camera in-place.
        alreadyAssigned.forEach { slot ->
            val channelIndex = previewChannelIndexes[slot]
            if (channelIndex in channels.indices) {
                playInSlot(camera, slot, channelIndex)
            } else {
                previewCameraIds[slot] = null
                previewChannelIndexes[slot] = 0
                previewPlayers[slot]?.release()
                previewPlayers[slot] = null
                previewViews[slot].player = null
                previewViews[slot].visibility = View.GONE
            }
        }

        // Add remaining channels to free slots, allowing mixed devices in the adaptive preview grid.
        for (channelIndex in pending) {
            val freeSlot = previewCameraIds.indexOfFirst { it == null }
                .let { if (it >= 0) it else previewCameraIds.size }
            playInSlot(camera, freeSlot, channelIndex)
            added++
        }
        savePreviewBindings()
        updatePreviewGridLayout()
        val visibleForCamera = previewCameraIds.count { it == camera.id }
        val message = if (pending.size > added) {
            "${camera.name}：已分配 $visibleForCamera 路，另外 ${pending.size - added} 路因预览窗口已满未分配"
        } else {
            "${camera.name}：已分配 $visibleForCamera 路画面"
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun savePreviewBindings() {
        store.savePreviewSlots(previewCameraIds.indices.map { slot ->
            previewCameraIds[slot]?.let { "${it}::${previewChannelIndexes[slot]}" }
        })
    }

    private fun playInSlot(camera: CameraItem, slot: Int, channelIndex: Int = 0) {
        while (previewCameraIds.size <= slot) previewCameraIds.add(null)
        while (previewChannelIndexes.size <= slot) previewChannelIndexes.add(0)
        ensurePreviewSlot(slot)
        val channels = camera.playableChannels()
        val safeIndex = channelIndex.coerceIn(0, channels.lastIndex)
        val channel = channels[safeIndex]
        previewCameraIds[slot] = camera.id
        previewChannelIndexes[slot] = safeIndex
        previewViews[slot].visibility = View.VISIBLE
        updatePreviewGridLayout()
        savePreviewBindings()
        previewPlayers[slot]?.release()

        val handler = Handler(Looper.getMainLooper())
        var tcpMode = false
        var firstFrameRendered = false
        var timeoutRunnable: Runnable? = null
        val exo = ExoPlayer.Builder(this).build()
        previewPlayers[slot] = exo
        previewViews[slot].player = exo

        fun armFirstFrameTimeout() {
            timeoutRunnable?.let(handler::removeCallbacks)
            timeoutRunnable = Runnable {
                if (!firstFrameRendered && previewPlayers.getOrNull(slot) === exo) {
                    if (!tcpMode) {
                        tcpMode = true
                        Toast.makeText(this, "${camera.name}：连接后未收到视频画面，正在切换 RTSP-TCP…", Toast.LENGTH_LONG).show()
                        exo.stop()
                        exo.setMediaSource(
                            RtspMediaSource.Factory().setForceUseRtpTcp(true)
                                .createMediaSource(MediaItem.fromUri(channel.rtspUrl))
                        )
                        exo.prepare()
                        exo.playWhenReady = true
                        armFirstFrameTimeout()
                    } else {
                        Toast.makeText(this,
                            "${camera.name}：已等待视频首帧但仍黑屏。请检查 RTSP 通道、账号密码及摄像头编码（建议 H.264）。",
                            Toast.LENGTH_LONG).show()
                    }
                }
            }.also { handler.postDelayed(it, 15000L) }
        }

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                val message = when (state) {
                    Player.STATE_BUFFERING -> "${camera.name}：正在连接视频流…"
                    Player.STATE_READY -> "${camera.name}：视频流已就绪，等待画面…"
                    Player.STATE_ENDED -> "${camera.name}：视频流已结束"
                    else -> null
                }
                if (message != null && !firstFrameRendered) {
                    // Keep status feedback concise; the first-frame timeout handles persistent black screens.
                }
            }

            override fun onRenderedFirstFrame() {
                firstFrameRendered = true
                timeoutRunnable?.let(handler::removeCallbacks)
                Toast.makeText(this@MainActivity, "${camera.name}：已收到视频画面", Toast.LENGTH_SHORT).show()
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    // A decoded video size is available; the first rendered frame callback confirms display.
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!tcpMode && previewPlayers.getOrNull(slot) === exo) {
                    tcpMode = true
                    Toast.makeText(this@MainActivity, "${camera.name}：RTSP 默认传输失败，切换 TCP 重试…", Toast.LENGTH_LONG).show()
                    exo.stop()
                    exo.setMediaSource(
                        RtspMediaSource.Factory().setForceUseRtpTcp(true)
                            .createMediaSource(MediaItem.fromUri(channel.rtspUrl))
                    )
                    exo.prepare()
                    exo.playWhenReady = true
                    armFirstFrameTimeout()
                } else {
                    timeoutRunnable?.let(handler::removeCallbacks)
                    val detail = error.cause?.message ?: error.message ?: error.errorCodeName
                    Toast.makeText(this@MainActivity,
                        "${camera.name} ${channel.name} 播放失败：${error.errorCodeName}；${detail.take(120)}",
                        Toast.LENGTH_LONG).show()
                }
            }
        })
        exo.setMediaItem(MediaItem.fromUri(channel.rtspUrl))
        exo.prepare()
        exo.playWhenReady = true
        armFirstFrameTimeout()
    }

    private fun restoreSavedPreviewSlots() {
        previewCameraIds.forEachIndexed { slot, cameraId ->
            if (previewPlayers[slot] == null && cameraId != null) {
                cameras.firstOrNull { it.id == cameraId }?.let { camera ->
                    playInSlot(camera, slot, previewChannelIndexes[slot])
                }
            }
        }
    }

    private fun releasePlayers() {
        previewViews.forEach { it.player = null }
        previewPlayers.forEachIndexed { index, exo -> exo?.release(); previewPlayers[index] = null }
    }

    private fun decodeGalleryQr(uri: Uri) {
        Toast.makeText(this, "正在识别相册二维码…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val decoded = GalleryQrScanner.decode(this, uri)
                runOnUiThread { handleQrResult(decoded) }
            } catch (e: Exception) {
                runOnUiThread {
                    AlertDialog.Builder(this).setTitle("没有识别到二维码")
                        .setMessage(e.message ?: "请换一张清晰、完整的二维码图片")
                        .setPositiveButton("知道了", null).show()
                }
            }
        }.start()
    }

    /**
     * Portable connection bundle for sharing between installations of this app.
     * Include every known stream so the receiver can restore multi-channel previews.
     */
    private fun sharePayload(camera: CameraItem): String {
        val streams = org.json.JSONArray()
        camera.playableChannels().forEachIndexed { index, channel ->
            streams.put(JSONObject()
                .put("id", channel.id.ifBlank { "channel-$index" })
                .put("name", channel.name.ifBlank { "画面 ${index + 1}" })
                .put("rtsp", channel.rtspUrl)
                .put("profileToken", channel.profileToken)
                .put("sourceToken", channel.sourceToken))
        }
        return JSONObject()
            .put("app", "monitoring-system")
            .put("format", "camera-connection")
            .put("version", 2)
            .put("name", camera.name)
            .put("host", camera.host)
            .put("deviceId", camera.deviceId)
            .put("rtsp", camera.rtspUrl)
            .put("channels", streams)
            .toString()
    }

    private fun confirmShare(camera: CameraItem) {
        AlertDialog.Builder(this).setTitle("分享摄像头连接")
            .setMessage("分享内容包含 RTSP 地址；如果地址内含用户名和密码，接收者也会获得这些凭据。请只分享给可信任的人。分享不经过千鸟物联云。")
            .setPositiveButton("继续") { _, _ ->
                AlertDialog.Builder(this).setTitle("选择分享方式")
                    .setItems(arrayOf("手机号短信分享", "微信二维码分享", "系统分享（微信、短信等应用）")) { _, which ->
                        when (which) {
                            0 -> shareToPhoneNumber(camera)
                            1 -> showConnectionQr(camera)
                            else -> shareConnectionText(camera)
                        }
                    }.show()
            }.setNegativeButton("取消", null).show()
    }

    private fun shareToPhoneNumber(camera: CameraItem) {
        val phone = EditText(this).apply {
            hint = "输入接收方手机号"
            inputType = android.text.InputType.TYPE_CLASS_PHONE
            setSingleLine(true)
        }
        AlertDialog.Builder(this).setTitle("通过手机号分享")
            .setMessage("将打开系统短信编辑界面，由你确认并发送。")
            .setView(phone)
            .setPositiveButton("打开短信") { _, _ ->
                val number = phone.text.toString().trim()
                if (number.isBlank()) {
                    Toast.makeText(this, "请填写手机号", Toast.LENGTH_SHORT).show()
                } else {
                    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
                        putExtra("sms_body", "监控系统 摄像头连接配置：\n" + sharePayload(camera))
                    }
                    try { startActivity(intent) }
                    catch (_: Exception) { Toast.makeText(this, "设备没有可用的短信应用", Toast.LENGTH_LONG).show() }
                }
            }.setNegativeButton("取消", null).show()
    }

    private fun shareConnectionText(camera: CameraItem) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "摄像头连接：${camera.name}")
            putExtra(Intent.EXTRA_TEXT, "监控系统 连接配置：\n" + sharePayload(camera))
        }
        startActivity(Intent.createChooser(intent, "分享摄像头连接"))
    }

    private fun showConnectionQr(camera: CameraItem) {
        try {
            val matrix = QRCodeWriter().encode(sharePayload(camera), BarcodeFormat.QR_CODE, 800, 800,
                mapOf(EncodeHintType.MARGIN to 2))
            val bitmap = Bitmap.createBitmap(800, 800, Bitmap.Config.ARGB_8888)
            for (x in 0 until 800) for (y in 0 until 800) {
                bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
            val image = ImageView(this).apply {
                setImageBitmap(bitmap); adjustViewBounds = true
                setPadding(dp(12), dp(12), dp(12), dp(12))
            }
            AlertDialog.Builder(this).setTitle("摄像头连接二维码")
                .setMessage("对方可用监控系统 扫码或从相册导入。二维码可能包含账号密码，请勿公开发布。")
                .setView(image)
                .setPositiveButton("分享二维码图片") { _, _ -> shareQrImage(bitmap, camera.name) }
                .setNeutralButton("分享文字") { _, _ -> shareConnectionText(camera) }
                .setNegativeButton("关闭", null).show()
        } catch (e: Exception) {
            Toast.makeText(this, "生成二维码失败：${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun shareQrImage(bitmap: Bitmap, name: String) {
        try {
            val directory = File(cacheDir, "camera-share").apply { mkdirs() }
            val file = File(directory, "camera-connection.png")
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"; putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "摄像头连接二维码：${name}（使用监控系统 扫描导入）")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "分享二维码到微信或其他应用"))
        } catch (e: Exception) {
            Toast.makeText(this, "分享二维码失败：${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onStart() {
        super.onStart()
        networkRouteMonitor.start { route ->
            if (::networkStatusView.isInitialized) {
                networkStatusView.text = "当前网络：$route  |  远程链路：P2P 优先（服务端尚未接入）"
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::store.isInitialized && previewViews.isNotEmpty()) restoreSavedPreviewSlots()
    }

    override fun onStop() {
        networkRouteMonitor.stop()
        super.onStop()
        releasePlayers()
    }
    override fun onDestroy() { releasePlayers(); super.onDestroy() }
}
