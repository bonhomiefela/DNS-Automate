package dev.bonhomiefela.dnsautomate.engine.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import dev.bonhomiefela.dnsautomate.DnsAutomateApp
import dev.bonhomiefela.dnsautomate.MainActivity
import dev.bonhomiefela.dnsautomate.R
import dev.bonhomiefela.dnsautomate.domain.EngineMode
import dev.bonhomiefela.dnsautomate.domain.LiveLogBus
import dev.bonhomiefela.dnsautomate.domain.LogEntryType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local DNS-only VPN tunnel (Mode B).
 *
 * Routes only virtual DNS addresses (`10.111.222.1/32` & optional `fd00:111:222::1/128`)
 * into the TUN so non-DNS app traffic continues unimpeded at native speed.
 */
class DnsAutomateVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isRunning = AtomicBoolean(false)
    private val writeLock = Any()

    private var vpnInterface: ParcelFileDescriptor? = null
    private var readerJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var underlyingDnsServers: List<InetAddress> = emptyList()

    private lateinit var uidLookup: UidLookup
    private lateinit var forwarder: UpstreamForwarder

    override fun onCreate() {
        super.onCreate()
        uidLookup = UidLookup(this)
        forwarder = UpstreamForwarder(this) { underlyingDnsServers }
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn(applyUniversalOnStop = true)
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                startForeground(NOTIFICATION_ID, buildNotification())
                startVpn()
            }
        }
        return START_STICKY
    }

    private fun startVpn() {
        if (!isRunning.compareAndSet(false, true)) return

        val app = application as DnsAutomateApp
        serviceScope.launch {
            val settings = app.settingsStore.getSettings()
            registerUnderlyingNetworkCallback()

            val builder = Builder()
                .setSession("DNS Automate")
                .setMtu(1500)
                .addAddress(VIRTUAL_IPV4_CLIENT, 32)
                .addDnsServer(VIRTUAL_IPV4_DNS)
                .addRoute(VIRTUAL_IPV4_DNS, 32)
                .setBlocking(true)

            if (settings.enableIpv6Vpn) {
                runCatching {
                    builder
                        .addAddress(VIRTUAL_IPV6_CLIENT, 128)
                        .addDnsServer(VIRTUAL_IPV6_DNS)
                        .addRoute(VIRTUAL_IPV6_DNS, 128)
                }
            }

            // Exclude our own package to guarantee zero recursive routing loops
            runCatching { builder.addDisallowedApplication(packageName) }

            val pfd = runCatching { builder.establish() }.getOrNull()
            if (pfd == null) {
                isRunning.set(false)
                LiveLogBus.setVpnRunning(false)
                LiveLogBus.emit(
                    type = LogEntryType.ERROR,
                    engineMode = EngineMode.LOCAL_VPN,
                    detail = "Failed to establish VPN interface. Please grant VPN consent first.",
                    success = false
                )
                stopSelf()
                return@launch
            }

            vpnInterface = pfd
            app.settingsStore.setAutomationEnabled(true)
            LiveLogBus.setVpnRunning(true)
            LiveLogBus.emit(
                type = LogEntryType.SYSTEM_EVENT,
                engineMode = EngineMode.LOCAL_VPN,
                detail = if (settings.perAppSwitchingEnabled) {
                    "Local VPN started (per-app DNS routing active)."
                } else {
                    "Local VPN started (locked to Universal DNS)."
                }
            )

            runPacketLoop(app, pfd)
        }
    }

    private fun runPacketLoop(app: DnsAutomateApp, pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val buffer = ByteArray(32767)

        readerJob = serviceScope.launch {
            try {
                while (isActive && isRunning.get()) {
                    val length = input.read(buffer)
                    if (length <= 0) continue

                    val packetCopy = buffer.copyOf(length)
                    val parsed = PacketParser.parse(packetCopy, length) ?: continue

                    // Reset Android's Automatic Private DNS probes to port 853 so it falls back to port 53
                    if (parsed.protocol == PacketParser.PROTO_TCP &&
                        parsed.dstPort == 853 &&
                        (parsed.tcpFlags and PacketParser.TCP_FLAG_SYN) != 0
                    ) {
                        val rst = PacketParser.buildTcpReset(parsed)
                        synchronized(writeLock) {
                            runCatching { output.write(rst) }
                        }
                        continue
                    }

                    if (parsed.protocol == PacketParser.PROTO_UDP && parsed.dstPort == 53) {
                        launch { handleDnsQuery(app, parsed, output) }
                    }
                }
            } catch (_: Throwable) {
                // Stream closed during normal shutdown
            }
        }
    }

    private suspend fun handleDnsQuery(
        app: DnsAutomateApp,
        request: ParsedPacket,
        output: FileOutputStream
    ) {
        val startedAt = System.currentTimeMillis()
        val question = DnsWireCodec.parseQuestion(request.payload)
        val pkgName = uidLookup.findPackageForPacket(request)
        val appLabel = pkgName?.let { app.installedAppsProvider.getAppLabel(it) }

        val decision = app.repository.resolveForPackage(
            packageName = pkgName,
            engineMode = EngineMode.LOCAL_VPN
        )

        val result = forwarder.forward(decision.profile, request.payload)
        val latency = System.currentTimeMillis() - startedAt

        result.onSuccess { responseBytes ->
            val ipPacket = PacketParser.buildUdpResponse(request, responseBytes)
            synchronized(writeLock) {
                runCatching { output.write(ipPacket) }
            }
            LiveLogBus.updateActiveContext(pkgName, decision.profile.name)
            LiveLogBus.emit(
                type = LogEntryType.VPN_DNS_QUERY,
                engineMode = EngineMode.LOCAL_VPN,
                packageName = pkgName,
                appLabel = appLabel ?: pkgName ?: "System",
                domain = question?.domain ?: "(unknown)",
                queryType = question?.queryTypeName ?: "DNS",
                profileName = decision.profile.name,
                detail = decision.profile.displaySubtitle(),
                latencyMs = latency,
                success = true
            )
        }.onFailure { err ->
            LiveLogBus.emit(
                type = LogEntryType.ERROR,
                engineMode = EngineMode.LOCAL_VPN,
                packageName = pkgName,
                appLabel = appLabel ?: pkgName ?: "System",
                domain = question?.domain ?: "(unknown)",
                queryType = question?.queryTypeName ?: "DNS",
                profileName = decision.profile.name,
                detail = err.message ?: "DNS forward failed",
                latencyMs = latency,
                success = false
            )
        }
    }

    private fun registerUnderlyingNetworkCallback() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        refreshUnderlyingDns(cm, cm.activeNetwork)

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                refreshUnderlyingDns(cm, network)
                uidLookup.clearCache()
            }

            override fun onLinkPropertiesChanged(
                network: Network,
                linkProperties: android.net.LinkProperties
            ) {
                underlyingDnsServers = linkProperties.dnsServers
            }
        }
        networkCallback = callback
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching { cm.registerNetworkCallback(req, callback) }
    }

    private fun refreshUnderlyingDns(cm: ConnectivityManager, network: Network?) {
        if (network != null) {
            underlyingDnsServers = cm.getLinkProperties(network)?.dnsServers.orEmpty()
        }
    }

    private fun stopVpn(applyUniversalOnStop: Boolean) {
        if (!isRunning.compareAndSet(true, false)) {
            stopSelf()
            return
        }

        val app = application as DnsAutomateApp
        readerJob?.cancel()
        runCatching { vpnInterface?.close() }
        vpnInterface = null

        networkCallback?.let { cb ->
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        networkCallback = null

        LiveLogBus.setVpnRunning(false)

        serviceScope.launch {
            app.settingsStore.setAutomationEnabled(false)
            if (applyUniversalOnStop) {
                val settings = app.settingsStore.getSettings()
                if (settings.applyUniversalOnStop) {
                    val universal = app.repository.getUniversalProfile()
                    val res = app.privateDnsController.applyProfile(universal)
                    LiveLogBus.emit(
                        type = LogEntryType.SYSTEM_EVENT,
                        engineMode = EngineMode.LOCAL_VPN,
                        profileName = universal.name,
                        detail = "VPN stopped. Universal DNS (${universal.name}): $res"
                    )
                } else {
                    LiveLogBus.emit(
                        type = LogEntryType.SYSTEM_EVENT,
                        engineMode = EngineMode.LOCAL_VPN,
                        detail = "Local VPN stopped."
                    )
                }
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onRevoke() {
        stopVpn(applyUniversalOnStop = true)
        super.onRevoke()
    }

    override fun onDestroy() {
        readerJob?.cancel()
        runCatching { vpnInterface?.close() }
        LiveLogBus.setVpnRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.vpn_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.vpn_notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DnsAutomateVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_dns)
            .setContentTitle(getString(R.string.vpn_notification_title))
            .setContentText("Routing DNS queries according to your rules")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.vpn_notification_stop), stopIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "dev.bonhomiefela.dnsautomate.action.VPN_START"
        const val ACTION_STOP = "dev.bonhomiefela.dnsautomate.action.VPN_STOP"
        private const val CHANNEL_ID = "dns_automate_vpn_channel"
        private const val NOTIFICATION_ID = 4201

        const val VIRTUAL_IPV4_CLIENT = "10.111.222.2"
        const val VIRTUAL_IPV4_DNS = "10.111.222.1"
        const val VIRTUAL_IPV6_CLIENT = "fd00:111:222::2"
        const val VIRTUAL_IPV6_DNS = "fd00:111:222::1"

        fun start(context: Context) {
            val intent = Intent(context, DnsAutomateVpnService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, DnsAutomateVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
