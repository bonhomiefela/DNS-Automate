package dev.bonhomiefela.dnsautomate.engine.vpn

import java.net.InetAddress
import java.nio.ByteBuffer

data class ParsedPacket(
    val ipVersion: Int,
    val protocol: Int,
    val srcAddress: InetAddress,
    val dstAddress: InetAddress,
    val srcPort: Int,
    val dstPort: Int,
    val payload: ByteArray,
    val tcpSeqNum: Long = 0L,
    val tcpFlags: Int = 0
)

/**
 * Pure Kotlin IPv4/IPv6 + UDP/TCP packet parser and response builder for the DNS-only TUN.
 */
object PacketParser {
    const val PROTO_TCP = 6
    const val PROTO_UDP = 17
    const val TCP_FLAG_SYN = 0x02
    const val TCP_FLAG_RST = 0x04
    const val TCP_FLAG_ACK = 0x10

    fun parse(raw: ByteArray, length: Int = raw.size): ParsedPacket? {
        if (length < 20 || length > raw.size) return null
        val version = (raw[0].toInt() ushr 4) and 0x0F
        return when (version) {
            4 -> parseIpv4(raw, length)
            6 -> parseIpv6(raw, length)
            else -> null
        }
    }

    private fun parseIpv4(raw: ByteArray, length: Int): ParsedPacket? {
        val ihl = (raw[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return null

        val totalLength = readU16(raw, 2).coerceAtMost(length)
        if (totalLength < ihl + 8) return null

        val protocol = raw[9].toInt() and 0xFF
        val srcIp = InetAddress.getByAddress(raw.copyOfRange(12, 16))
        val dstIp = InetAddress.getByAddress(raw.copyOfRange(16, 20))

        return parseTransport(4, protocol, srcIp, dstIp, raw, ihl, totalLength)
    }

    private fun parseIpv6(raw: ByteArray, length: Int): ParsedPacket? {
        if (length < 48) return null
        val payloadLen = readU16(raw, 4)
        val totalLength = (40 + payloadLen).coerceAtMost(length)
        val nextHeader = raw[6].toInt() and 0xFF
        val srcIp = InetAddress.getByAddress(raw.copyOfRange(8, 24))
        val dstIp = InetAddress.getByAddress(raw.copyOfRange(24, 40))

        return parseTransport(6, nextHeader, srcIp, dstIp, raw, 40, totalLength)
    }

    private fun parseTransport(
        ipVersion: Int,
        protocol: Int,
        srcIp: InetAddress,
        dstIp: InetAddress,
        raw: ByteArray,
        offset: Int,
        totalLength: Int
    ): ParsedPacket? {
        return when (protocol) {
            PROTO_UDP -> {
                if (totalLength < offset + 8) return null
                val srcPort = readU16(raw, offset)
                val dstPort = readU16(raw, offset + 2)
                val udpLen = readU16(raw, offset + 4)
                val dataStart = offset + 8
                val dataEnd = (offset + udpLen).coerceAtMost(totalLength)
                if (dataEnd < dataStart) return null
                ParsedPacket(
                    ipVersion = ipVersion,
                    protocol = PROTO_UDP,
                    srcAddress = srcIp,
                    dstAddress = dstIp,
                    srcPort = srcPort,
                    dstPort = dstPort,
                    payload = raw.copyOfRange(dataStart, dataEnd)
                )
            }
            PROTO_TCP -> {
                if (totalLength < offset + 20) return null
                val srcPort = readU16(raw, offset)
                val dstPort = readU16(raw, offset + 2)
                val seq = readU32(raw, offset + 4)
                val dataOffset = ((raw[offset + 12].toInt() ushr 4) and 0x0F) * 4
                val flags = raw[offset + 13].toInt() and 0xFF
                val dataStart = (offset + dataOffset).coerceAtMost(totalLength)
                ParsedPacket(
                    ipVersion = ipVersion,
                    protocol = PROTO_TCP,
                    srcAddress = srcIp,
                    dstAddress = dstIp,
                    srcPort = srcPort,
                    dstPort = dstPort,
                    payload = raw.copyOfRange(dataStart, totalLength),
                    tcpSeqNum = seq,
                    tcpFlags = flags
                )
            }
            else -> null
        }
    }

    /** Builds a reply IPv4/IPv6 + UDP packet swapping src/dst from [request]. */
    fun buildUdpResponse(request: ParsedPacket, dnsResponse: ByteArray): ByteArray {
        val udpLen = 8 + dnsResponse.size
        val srcBytes = request.dstAddress.address
        val dstBytes = request.srcAddress.address

        return if (request.ipVersion == 4) {
            val totalLen = 20 + udpLen
            val buf = ByteBuffer.allocate(totalLen)
            buf.put(0x45.toByte())           // Version 4, IHL 5
            buf.put(0x00.toByte())           // DSCP/ECN
            buf.putShort(totalLen.toShort()) // Total length
            buf.putShort(0)                  // Identification
            buf.putShort(0x4000.toShort())   // Don't fragment
            buf.put(64.toByte())             // TTL
            buf.put(PROTO_UDP.toByte())      // Protocol
            buf.putShort(0)                  // Checksum placeholder
            buf.put(srcBytes)
            buf.put(dstBytes)

            val ipChecksum = internetChecksum(buf.array(), 0, 20)
            buf.putShort(10, ipChecksum.toShort())

            buf.putShort(request.dstPort.toShort())
            buf.putShort(request.srcPort.toShort())
            buf.putShort(udpLen.toShort())
            buf.putShort(0) // UDP checksum optional for IPv4, computed below anyway
            buf.put(dnsResponse)

            val udpChecksum = transportChecksum(srcBytes, dstBytes, PROTO_UDP, buf.array(), 20, udpLen)
            buf.putShort(26, if (udpChecksum == 0) 0xFFFF.toShort() else udpChecksum.toShort())
            buf.array()
        } else {
            val totalLen = 40 + udpLen
            val buf = ByteBuffer.allocate(totalLen)
            buf.putInt(0x60000000)         // Version 6
            buf.putShort(udpLen.toShort()) // Payload length
            buf.put(PROTO_UDP.toByte())    // Next header
            buf.put(64.toByte())           // Hop limit
            buf.put(srcBytes)
            buf.put(dstBytes)

            buf.putShort(request.dstPort.toShort())
            buf.putShort(request.srcPort.toShort())
            buf.putShort(udpLen.toShort())
            buf.putShort(0)
            buf.put(dnsResponse)

            val udpChecksum = transportChecksum(srcBytes, dstBytes, PROTO_UDP, buf.array(), 40, udpLen)
            buf.putShort(46, if (udpChecksum == 0) 0xFFFF.toShort() else udpChecksum.toShort())
            buf.array()
        }
    }

    /**
     * Builds a TCP RST+ACK packet in response to a SYN (e.g., port 853 DoT probes)
     * so Android's Automatic Private DNS falls back to plain DNS on port 53 inside the TUN.
     */
    fun buildTcpReset(request: ParsedPacket): ByteArray {
        val tcpLen = 20
        val srcBytes = request.dstAddress.address
        val dstBytes = request.srcAddress.address
        val ackNum = (request.tcpSeqNum + 1L) and 0xFFFFFFFFL

        return if (request.ipVersion == 4) {
            val totalLen = 20 + tcpLen
            val buf = ByteBuffer.allocate(totalLen)
            buf.put(0x45.toByte())
            buf.put(0x00.toByte())
            buf.putShort(totalLen.toShort())
            buf.putShort(0)
            buf.putShort(0x4000.toShort())
            buf.put(64.toByte())
            buf.put(PROTO_TCP.toByte())
            buf.putShort(0)
            buf.put(srcBytes)
            buf.put(dstBytes)
            buf.putShort(10, internetChecksum(buf.array(), 0, 20).toShort())

            buf.putShort(request.dstPort.toShort())
            buf.putShort(request.srcPort.toShort())
            buf.putInt(0)
            buf.putInt(ackNum.toInt())
            buf.put(0x50.toByte())
            buf.put((TCP_FLAG_RST or TCP_FLAG_ACK).toByte())
            buf.putShort(0)
            buf.putShort(0)
            buf.putShort(0)
            buf.putShort(36, transportChecksum(srcBytes, dstBytes, PROTO_TCP, buf.array(), 20, tcpLen).toShort())
            buf.array()
        } else {
            val totalLen = 40 + tcpLen
            val buf = ByteBuffer.allocate(totalLen)
            buf.putInt(0x60000000)
            buf.putShort(tcpLen.toShort())
            buf.put(PROTO_TCP.toByte())
            buf.put(64.toByte())
            buf.put(srcBytes)
            buf.put(dstBytes)

            buf.putShort(request.dstPort.toShort())
            buf.putShort(request.srcPort.toShort())
            buf.putInt(0)
            buf.putInt(ackNum.toInt())
            buf.put(0x50.toByte())
            buf.put((TCP_FLAG_RST or TCP_FLAG_ACK).toByte())
            buf.putShort(0)
            buf.putShort(0)
            buf.putShort(0)
            buf.putShort(56, transportChecksum(srcBytes, dstBytes, PROTO_TCP, buf.array(), 40, tcpLen).toShort())
            buf.array()
        }
    }

    internal fun internetChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return sum.inv().toInt() and 0xFFFF
    }

    private fun transportChecksum(
        src: ByteArray,
        dst: ByteArray,
        protocol: Int,
        data: ByteArray,
        offset: Int,
        length: Int
    ): Int {
        var sum = 0L
        var i = 0
        while (i + 1 < src.size) {
            sum += ((src[i].toInt() and 0xFF) shl 8) or (src[i + 1].toInt() and 0xFF)
            i += 2
        }
        i = 0
        while (i + 1 < dst.size) {
            sum += ((dst[i].toInt() and 0xFF) shl 8) or (dst[i + 1].toInt() and 0xFF)
            i += 2
        }
        sum += protocol.toLong()
        sum += length.toLong()

        var idx = offset
        val end = offset + length
        while (idx + 1 < end) {
            sum += ((data[idx].toInt() and 0xFF) shl 8) or (data[idx + 1].toInt() and 0xFF)
            idx += 2
        }
        if (idx < end) {
            sum += (data[idx].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return sum.inv().toInt() and 0xFFFF
    }

    private fun readU16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun readU32(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)
}
