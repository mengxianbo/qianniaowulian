package cn.mengxianbo.qianniaolocal

import android.content.Context
import android.net.wifi.WifiManager
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.MulticastSocket
import java.util.UUID
import java.util.concurrent.Executors

object OnvifDiscovery {
    private const val GROUP = "239.255.255.250"
    private const val PORT = 3702

    fun discover(context: Context, onResult: (List<String>) -> Unit) {
        Executors.newSingleThreadExecutor().execute {
            val found = linkedSetOf<String>()
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val lock = wifi.createMulticastLock("qn-onvif-discovery")
            var socket: MulticastSocket? = null
            try {
                lock.setReferenceCounted(false)
                lock.acquire()
                socket = MulticastSocket()
                socket.soTimeout = 700
                val probe = """<?xml version="1.0" encoding="UTF-8"?>
<e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope" xmlns:w="http://schemas.xmlsoap.org/ws/2004/08/addressing" xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery" xmlns:dn="http://www.onvif.org/ver10/network/wsdl">
<e:Header><w:MessageID>urn:uuid:${UUID.randomUUID()}</w:MessageID><w:To>urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To><w:Action>http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action></e:Header>
<e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body></e:Envelope>"""
                val bytes = probe.toByteArray(Charsets.UTF_8)
                socket.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(GROUP), PORT))
                val deadline = System.currentTimeMillis() + 5000
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val buffer = ByteArray(16 * 1024)
                        val packet = DatagramPacket(buffer, buffer.size)
                        socket.receive(packet)
                        val xml = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                        Regex("<(?:\\w+:)?XAddrs[^>]*>(.*?)</(?:\\w+:)?XAddrs>", RegexOption.DOT_MATCHES_ALL)
                            .find(xml)?.groupValues?.get(1)?.trim()?.split(Regex("\\s+"))
                            ?.filter { it.startsWith("http://") || it.startsWith("https://") }
                            ?.forEach { found += it }
                    } catch (_: java.net.SocketTimeoutException) { continue }
                }
            } catch (_: Exception) {
            } finally {
                socket?.close()
                if (lock.isHeld) lock.release()
                onResult(found.toList())
            }
        }
    }
}
