package cn.mengxianbo.qianniaolocal

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stores paired camera records and three preview-slot bindings locally.
 * RTSP credentials/URLs and identifiers are encrypted at rest.
 */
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
            result += CameraItem(
                o.optString("id"),
                o.optString("name"),
                o.optString("rtsp"),
                o.optString("host"),
                o.optString("deviceId")
            )
        }
        return result
    }

    fun save(items: List<CameraItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject()
                .put("id", item.id)
                .put("name", item.name)
                .put("rtsp", item.rtspUrl)
                .put("host", item.host)
                .put("deviceId", item.deviceId))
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
