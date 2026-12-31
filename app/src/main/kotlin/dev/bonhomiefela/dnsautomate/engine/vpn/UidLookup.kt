package dev.bonhomiefela.dnsautomate.engine.vpn

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Process
import android.system.OsConstants
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves the owning app package name for a TUN packet using API 29+
 * [ConnectivityManager.getConnectionOwnerUid].
 */
class UidLookup(context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val packageManager: PackageManager = context.packageManager
    private val uidPackageCache = ConcurrentHashMap<Int, String>()

    fun findPackageForPacket(packet: ParsedPacket): String? {
        val osProto = when (packet.protocol) {
            PacketParser.PROTO_UDP -> OsConstants.IPPROTO_UDP
            PacketParser.PROTO_TCP -> OsConstants.IPPROTO_TCP
            else -> return null
        }

        val uid = runCatching {
            connectivityManager.getConnectionOwnerUid(
                osProto,
                InetSocketAddress(packet.srcAddress, packet.srcPort),
                InetSocketAddress(packet.dstAddress, packet.dstPort)
            )
        }.getOrDefault(Process.INVALID_UID)

        if (uid == Process.INVALID_UID || uid < 0) return null

        return uidPackageCache.getOrPut(uid) {
            val packages = runCatching { packageManager.getPackagesForUid(uid) }.getOrNull()
            packages?.firstOrNull().orEmpty()
        }.takeIf { it.isNotEmpty() }
    }

    fun clearCache() {
        uidPackageCache.clear()
    }
}
