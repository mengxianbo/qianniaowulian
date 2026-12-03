package cn.mengxianbo.qianniaolocal

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

/** Encrypted local storage for paired cameras, detected channels and preview slots. */
class CameraStore(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context, "local_camera_store",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun load(): MutableList<CameraItem> {
        val result = mutableListOf<CameraItem>()
        val array = try { JSONArray(prefs.getString("cameras", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val savedChannels = o.optJSONArray("channels") ?: JSONArray()
            val channels = (0 until savedChannels.length()).mapNotNull { index ->
                val ch = savedChannels.optJSONObject(index) ?: return@mapNotNull null
                CameraChannel(
                    ch.optString("id", "channel-$index"),
                    ch.optString("name", "Channel ${index + 1}"),
                    ch.optString("rtsp"),
                    ch.optString("profileToken"),
                    ch.optString("sourceToken")
                )
            }
            result += CameraItem(
                o.optString("id"),
                o.optString("name"),
                o.optString("rtsp"),
                o.optString("host"),
                o.optString("deviceId"),
                channels
            )
        }
        return result
    }

    fun save(items: List<CameraItem>) {
        val array = JSONArray()
        items.forEach { item ->
            val channels = JSONArray()
            item.channels.forEach { channel ->
                channels.put(JSONObject()
                    .put("id", channel.id)
                    .put("name", channel.name)
                    .put("rtsp", channel.rtspUrl)
                    .put("profileToken", channel.profileToken)
                    .put("sourceToken", channel.sourceToken))
            }
            array.put(JSONObject()
                .put("id", item.id)
                .put("name", item.name)
                .put("rtsp", item.rtspUrl)
                .put("host", item.host)
                .put("deviceId", item.deviceId)
                .put("channels", channels))
        }
        prefs.edit().putString("cameras", array.toString()).apply()
    }

    fun loadPreviewSlots(): List<String?> {
        val array = try { JSONArray(prefs.getString("preview_slots", "[]")) } catch (_: Exception) { JSONArray() }
        return (0..2).map { index -> array.optString(index).takeIf { it.isNotBlank() && it != "null" } }
    }

    fun savePreviewSlots(slots: List<String?>) {
        val array = JSONArray()
        (0..2).forEach { index -> array.put(slots.getOrNull(index) ?: JSONObject.NULL) }
        prefs.edit().putString("preview_slots", array.toString()).apply()
    }
}
