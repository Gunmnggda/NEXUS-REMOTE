package com.nexusremote.controller.live

import com.nexusremote.controller.data.model.ConnectionPathMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

data class LanProbeResult(
    val verified: Boolean,
    val matchedEndpoint: String? = null
)

object ConnectionManager {
    fun collectLocalPrivateIpv4s(): List<String> {
        val ips = mutableListOf<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addresses = iface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address && addr.isSiteLocalAddress) {
                        addr.hostAddress?.let { ips.add(it) }
                    }
                }
            }
        }
        return ips.distinct()
    }

    /**
     * Never trusts SSID alone: performs an actual TCP probe against Agent's LAN endpoint
     * to verify direct Layer-3 reachability before preferring Direct LAN.
     */
    suspend fun verifyLanCandidates(sessionId: String, candidatesJson: JSONArray): LanProbeResult =
        withContext(Dispatchers.IO) {
            val localPrivateIps = collectLocalPrivateIpv4s()
            if (localPrivateIps.isEmpty() || sessionId.isBlank()) {
                return@withContext LanProbeResult(verified = false)
            }
            for (i in 0 until candidatesJson.length()) {
                val item = candidatesJson.optJSONObject(i) ?: continue
                val ip = item.optString("ip").trim()
                val port = item.optInt("port", -1)
                if (ip.isBlank() || port !in 1024..65535) continue

                val reached = runCatching {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(ip, port), 650)
                        socket.soTimeout = 700
                        socket.getOutputStream().write("NEXUS-LAN-PROBE:$sessionId\n".toByteArray(Charsets.UTF_8))
                        socket.getOutputStream().flush()
                        val reply = BufferedReader(InputStreamReader(socket.getInputStream())).readLine().orEmpty()
                        reply == "NEXUS-LAN-OK:$sessionId"
                    }
                }.getOrDefault(false)

                if (reached) {
                    return@withContext LanProbeResult(verified = true, matchedEndpoint = "$ip:$port")
                }
            }
            LanProbeResult(verified = false)
        }

    fun classifyCandidatePair(
        localType: String?,
        remoteType: String?,
        lanProbeVerified: Boolean
    ): ConnectionPathMode {
        val local = localType.orEmpty().lowercase()
        val remote = remoteType.orEmpty().lowercase()
        return when {
            local == "relay" || remote == "relay" -> ConnectionPathMode.TURN_RELAY
            local == "host" && remote == "host" -> ConnectionPathMode.DIRECT_LAN
            lanProbeVerified && (local == "host" || remote == "host") -> ConnectionPathMode.DIRECT_LAN
            local.isNotBlank() || remote.isNotBlank() -> ConnectionPathMode.DIRECT_P2P
            else -> ConnectionPathMode.DETECTING
        }
    }
}
