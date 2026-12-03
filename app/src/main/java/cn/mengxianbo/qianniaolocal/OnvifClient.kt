package cn.mengxianbo.qianniaolocal

import android.util.Base64
import org.w3c.dom.Element
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.DocumentBuilderFactory

/** Standards-based ONVIF Media1 client using WS-Security UsernameToken PasswordDigest. */
object OnvifClient {
    data class StreamInfo(val rtspUri: String, val profileToken: String)

    fun getStreamUri(deviceServiceUrl: String, username: String, password: String): StreamInfo {
        val capabilities = soap(deviceServiceUrl, "http://www.onvif.org/ver10/device/wsdl/GetCapabilities",
            "device", "GetCapabilities", username, password, "<tds:Category>All</tds:Category>")
        val mediaUrl = firstText(capabilities, "XAddr", "Media") ?: deviceServiceUrl
        val profiles = soap(mediaUrl, "http://www.onvif.org/ver10/media/wsdl/GetProfiles",
            "media", "GetProfiles", username, password, "")
        val profile = elements(profiles, "Profiles").firstOrNull()
            ?: throw IllegalStateException("ONVIF 服务未返回 Media Profile")
        val token = profile.getAttribute("token").ifBlank {
            throw IllegalStateException("ONVIF Profile 缺少 token")
        }
        val body = "<trt:StreamSetup><trt:Stream>RTP-Unicast</trt:Stream><trt:Transport><trt:Protocol>RTSP</trt:Protocol></trt:Transport></trt:StreamSetup>" +
            "<trt:ProfileToken>${escape(token)}</trt:ProfileToken>"
        val uriResponse = soap(mediaUrl, "http://www.onvif.org/ver10/media/wsdl/GetStreamUri",
            "media", "GetStreamUri", username, password, body)
        val uri = firstText(uriResponse, "Uri")
            ?: throw IllegalStateException("摄像头没有返回 RTSP 地址")
        if (!uri.startsWith("rtsp://", true)) throw IllegalStateException("设备返回的地址不是 RTSP：$uri")
        return StreamInfo(uri, token)
    }

    private fun soap(endpoint: String, action: String, service: String, method: String,
        username: String, password: String, body: String): org.w3c.dom.Document {
        val security = if (username.isBlank()) "" else wsse(username, password)
        val prefix = if (service == "device") "tds" else "trt"
        val payload = """<?xml version="1.0" encoding="UTF-8"?>
<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
 xmlns:tds="http://www.onvif.org/ver10/device/wsdl"
 xmlns:trt="http://www.onvif.org/ver10/media/wsdl"
 xmlns:wsse="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd"
 xmlns:wsu="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd">
<s:Header>$security</s:Header><s:Body><$prefix:$method>$body</$prefix:$method></s:Body></s:Envelope>"""
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 5000; readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/soap+xml; charset=utf-8; action=\"$action\"")
            setRequestProperty("SOAPAction", action)
        }
        try {
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("ONVIF 请求失败 HTTP ${connection.responseCode}：${String(bytes, Charsets.UTF_8).take(500)}")
            }
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            }
            return factory.newDocumentBuilder().parse(bytes.inputStream())
        } finally { connection.disconnect() }
    }

    private fun wsse(username: String, password: String): String {
        val nonce = ByteArray(20).also { java.security.SecureRandom().nextBytes(it) }
        val created = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        val digest = MessageDigest.getInstance("SHA-1").digest(nonce + created.toByteArray(Charsets.UTF_8) + password.toByteArray(Charsets.UTF_8))
        val nonce64 = Base64.encodeToString(nonce, Base64.NO_WRAP)
        val digest64 = Base64.encodeToString(digest, Base64.NO_WRAP)
        return """<wsse:Security s:mustUnderstand="1"><wsse:UsernameToken>
<wsse:Username>${escape(username)}</wsse:Username>
<wsse:Password Type="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest">$digest64</wsse:Password>
<wsse:Nonce EncodingType="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary">$nonce64</wsse:Nonce>
<wsu:Created>$created</wsu:Created></wsse:UsernameToken></wsse:Security>"""
    }

    private fun elements(doc: org.w3c.dom.Document, localName: String): List<Element> {
        val nodes = doc.getElementsByTagNameNS("*", localName)
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
    }

    private fun firstText(doc: org.w3c.dom.Document, localName: String, parentLocalName: String? = null): String? {
        val candidates = elements(doc, localName)
        val chosen = if (parentLocalName == null) candidates.firstOrNull() else candidates.firstOrNull { node ->
            var p = node.parentNode
            var matched = false
            while (p != null) {
                if (p is Element && p.localName == parentLocalName) { matched = true; break }
                p = p.parentNode
            }
            matched
        }
        return chosen?.textContent?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun escape(value: String) = value.replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
}
