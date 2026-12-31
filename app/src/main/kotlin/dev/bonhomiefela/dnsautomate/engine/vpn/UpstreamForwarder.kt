package dev.bonhomiefela.dnsautomate.engine.vpn

import android.net.VpnService
import dev.bonhomiefela.dnsautomate.domain.DnsProfile
import dev.bonhomiefela.dnsautomate.domain.DnsProtocol
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Forwards raw RFC 1035 DNS wire queries to the upstream resolver for a [DnsProfile].
 * Every outbound socket is protected with [VpnService.protect] to prevent routing loops.
 */
class UpstreamForwarder(
    private val vpnService: VpnService,
    private val systemDnsProvider: () -> List<InetAddress>
) {
    private val dohMediaType = "application/dns-message".toMediaType()
    private val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory

    private val protectedSocketFactory = object : SocketFactory() {
        override fun createSocket(): Socket = Socket().also { vpnService.protect(it) }
        override fun createSocket(host: String?, port: Int): Socket =
            Socket().also {
                vpnService.protect(it)
                it.connect(InetSocketAddress(host, port), TIMEOUT_MS)
            }
        override fun createSocket(
            host: String?,
            port: Int,
            localHost: InetAddress?,
            localPort: Int
        ): Socket = Socket().also {
            vpnService.protect(it)
            it.bind(InetSocketAddress(localHost, localPort))
            it.connect(InetSocketAddress(host, port), TIMEOUT_MS)
        }
        override fun createSocket(host: InetAddress?, port: Int): Socket =
            Socket().also {
                vpnService.protect(it)
                it.connect(InetSocketAddress(host, port), TIMEOUT_MS)
            }
        override fun createSocket(
            address: InetAddress?,
            port: Int,
            localAddress: InetAddress?,
            localPort: Int
        ): Socket = Socket().also {
            vpnService.protect(it)
            it.bind(InetSocketAddress(localAddress, localPort))
            it.connect(InetSocketAddress(address, port), TIMEOUT_MS)
        }
    }

    private fun buildHttpClient(bootstrapIps: List<String>): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .socketFactory(protectedSocketFactory)
            .connectTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .writeTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)

        if (bootstrapIps.isNotEmpty()) {
            val parsed = bootstrapIps.mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }
            if (parsed.isNotEmpty()) {
                builder.dns(object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> = parsed
                })
            }
        }
        return builder.build()
    }

    fun forward(profile: DnsProfile, query: ByteArray): Result<ByteArray> = runCatching {
        when (profile.protocol) {
            DnsProtocol.SYSTEM_DEFAULT, DnsProtocol.OFF -> {
                val servers = systemDnsProvider()
                    .ifEmpty { listOf(InetAddress.getByName("1.1.1.1"), InetAddress.getByName("8.8.8.8")) }
                forwardPlainUdp(servers, 53, query)
            }
            DnsProtocol.PLAIN_UDP -> {
                val servers = profile.ipAddresses
                    .mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }
                    .ifEmpty { systemDnsProvider() }
                forwardPlainUdp(servers, profile.port ?: 53, query)
            }
            DnsProtocol.DOT -> {
                val hostname = profile.hostname?.trim().orEmpty()
                if (hostname.isEmpty()) error("DoT profile missing hostname")
                val targetIps = profile.ipAddresses
                    .mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }
                forwardDoT(hostname, targetIps, profile.port ?: 853, query)
            }
            DnsProtocol.DOH -> {
                val url = profile.dohUrl?.trim().orEmpty()
                if (url.isEmpty()) error("DoH profile missing URL")
                forwardDoH(url, profile.ipAddresses, query)
            }
        }
    }

    private fun forwardPlainUdp(servers: List<InetAddress>, port: Int, query: ByteArray): ByteArray {
        var lastError: Throwable? = null
        for (server in servers) {
            try {
                DatagramSocket().use { socket ->
                    vpnService.protect(socket)
                    socket.soTimeout = TIMEOUT_MS
                    val out = DatagramPacket(query, query.size, server, port)
                    socket.send(out)
                    val buffer = ByteArray(4096)
                    val reply = DatagramPacket(buffer, buffer.size)
                    socket.receive(reply)
                    return buffer.copyOf(reply.length)
                }
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw lastError ?: IllegalStateException("No upstream DNS servers available")
    }

    private fun forwardDoT(
        hostname: String,
        bootstrapIps: List<InetAddress>,
        port: Int,
        query: ByteArray
    ): ByteArray {
        var lastError: Throwable? = null
        val targets: List<InetSocketAddress> = if (bootstrapIps.isNotEmpty()) {
            bootstrapIps.map { InetSocketAddress(it, port) }
        } else {
            listOf(InetSocketAddress(hostname, port))
        }

        for (target in targets) {
            try {
                val tcpSocket = Socket()
                vpnService.protect(tcpSocket)
                tcpSocket.soTimeout = TIMEOUT_MS
                tcpSocket.connect(target, TIMEOUT_MS)
                tcpSocket.use { raw ->
                    val tls = sslFactory.createSocket(raw, hostname, port, true) as SSLSocket
                    tls.sslParameters = tls.sslParameters.apply {
                        serverNames = listOf(SNIHostName(hostname))
                        endpointIdentificationAlgorithm = "HTTPS"
                    }
                    tls.soTimeout = TIMEOUT_MS
                    tls.startHandshake()
                    tls.use { ssl ->
                        val out = DataOutputStream(ssl.outputStream)
                        out.writeShort(query.size)
                        out.write(query)
                        out.flush()

                        val input = DataInputStream(ssl.inputStream)
                        val respLen = input.readUnsignedShort()
                        val resp = ByteArray(respLen)
                        input.readFully(resp)
                        return resp
                    }
                }
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw lastError ?: IllegalStateException("DoT connection to $hostname failed")
    }

    private fun forwardDoH(url: String, bootstrapIps: List<String>, query: ByteArray): ByteArray {
        val client = buildHttpClient(bootstrapIps)
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/dns-message")
            .post(query.toRequestBody(dohMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("DoH HTTP ${response.code} from $url")
            }
            return response.body?.bytes() ?: error("Empty DoH response body")
        }
    }

    companion object {
        private const val TIMEOUT_MS = 3_000
    }
}
