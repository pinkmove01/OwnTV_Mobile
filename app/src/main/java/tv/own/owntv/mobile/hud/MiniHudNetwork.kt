package tv.own.owntv.mobile.hud

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.URL
import java.util.Locale

/**
 * Custom 버전26: the Android half of the mini HUD — finding the 공폰 hotspot's gateway address with
 * no typing, and the short-timeout GET that fetches the `/hud` document.
 */
object MiniHudNetwork {

    /** Custom 버전26: smoother timeouts (connect 1.8 s, read 2.2 s) so a slow hop is not a miss. */
    private const val CONNECT_TIMEOUT_MS = MiniHudContract.CONNECT_TIMEOUT_MS
    private const val READ_TIMEOUT_MS = MiniHudContract.READ_TIMEOUT_MS

    /**
     * The current Wi-Fi default gateway: LinkProperties routes first (IPv4 default route preferred,
     * see [MiniHudContract.pickGateway]), then the Wi-Fi DHCP info's gateway as an older fallback.
     * On the tablet joined to the 공폰's hotspot this is the 공폰 itself.
     */
    fun detectGateway(context: Context): String? {
        val app = context.applicationContext
        val candidates = ArrayList<GatewayCandidate>()
        runCatching {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val active = cm?.activeNetwork ?: return@runCatching
            val link = cm.getLinkProperties(active) ?: return@runCatching
            link.routes.forEach { route ->
                val gateway = route.gateway
                candidates.add(
                    GatewayCandidate(
                        address = gateway?.hostAddress,
                        defaultRoute = route.isDefaultRoute,
                        ipv4 = gateway is Inet4Address,
                    ),
                )
            }
        }
        val dhcpGateway = runCatching {
            @Suppress("DEPRECATION")
            val wifi = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            val info = wifi?.dhcpInfo ?: return@runCatching null
            ipv4FromInt(info.gateway)
        }.getOrNull()
        return MiniHudContract.pickGateway(candidates, dhcpGateway)
    }

    /** Android's DhcpInfo gateway is a little-endian int: 192.168.43.1 comes back as 0x0143A8C0. */
    private fun ipv4FromInt(value: Int): String? {
        if (value == 0) return null
        return String.format(
            Locale.US,
            "%d.%d.%d.%d",
            value and 0xFF,
            (value ushr 8) and 0xFF,
            (value ushr 16) and 0xFF,
            (value ushr 24) and 0xFF,
        )
    }

    /** One GET of [url]; null on any failure, non-200 response, or unreadable payload. */
    fun fetchSnapshot(url: String): HudSnapshot? {
        val connection = runCatching { URL(url).openConnection() as? HttpURLConnection }.getOrNull() ?: return null
        return try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.requestMethod = METHOD_GET
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader -> readLimited(reader) }
            MiniHudContract.parseHudJson(body)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { connection.disconnect() }
        }
    }

    private fun readLimited(reader: java.io.Reader): String {
        val sb = StringBuilder()
        val buffer = CharArray(512)
        while (sb.length < MiniHudContract.MAX_BODY_CHARS) {
            val read = reader.read(buffer)
            if (read < 0) break
            sb.append(buffer, 0, read)
        }
        return sb.toString()
    }

    private const val METHOD_GET = "GET"
}
