package cn.mengxianbo.qianniaolocal

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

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
            result += CameraItem(o.optString("id"), o.optString("name"), o.optString("rtsp"), o.optString("host"))
        }
        return result
    }
    fun save(items: List<CameraItem>) {
        val array = JSONArray()
        items.forEach { array.put(JSONObject().put("id", it.id).put("name", it.name).put("rtsp", it.rtspUrl).put("host", it.host)) }
        prefs.edit().putString("cameras", array.toString()).apply()
    }
}
