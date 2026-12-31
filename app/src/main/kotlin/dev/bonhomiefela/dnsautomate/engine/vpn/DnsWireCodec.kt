package dev.bonhomiefela.dnsautomate.engine.vpn

data class DnsQuestionInfo(
    val transactionId: Int,
    val domain: String,
    val queryType: Int,
    val queryTypeName: String
)

/**
 * Lightweight RFC 1035 DNS query header/question parser for logging and validation.
 * Safely guards against truncated packets and compression-pointer loops.
 */
object DnsWireCodec {

    fun parseQuestion(packet: ByteArray, offset: Int = 0, length: Int = packet.size - offset): DnsQuestionInfo? {
        if (length < 12 || offset < 0 || offset + length > packet.size) return null

        val txId = ((packet[offset].toInt() and 0xFF) shl 8) or (packet[offset + 1].toInt() and 0xFF)
        val qdCount = ((packet[offset + 4].toInt() and 0xFF) shl 8) or (packet[offset + 5].toInt() and 0xFF)
        if (qdCount < 1) return null

        val limit = offset + length
        val labels = ArrayList<String>(4)
        var cursor = offset + 12
        var nextPosAfterName = -1
        var jumps = 0

        while (cursor < limit) {
            val len = packet[cursor].toInt() and 0xFF
            when {
                len == 0 -> {
                    if (nextPosAfterName == -1) nextPosAfterName = cursor + 1
                    break
                }
                (len and 0xC0) == 0xC0 -> {
                    if (cursor + 1 >= limit) return null
                    if (++jumps > 16) return null
                    val ptr = ((len and 0x3F) shl 8) or (packet[cursor + 1].toInt() and 0xFF)
                    if (nextPosAfterName == -1) nextPosAfterName = cursor + 2
                    val target = offset + ptr
                    if (target >= limit || target < offset) return null
                    cursor = target
                }
                (len and 0xC0) != 0 -> return null
                else -> {
                    cursor++
                    if (cursor + len > limit) return null
                    labels.add(String(packet, cursor, len, Charsets.US_ASCII))
                    cursor += len
                }
            }
        }

        if (nextPosAfterName == -1 || nextPosAfterName + 4 > limit) return null
        val qType = ((packet[nextPosAfterName].toInt() and 0xFF) shl 8) or
            (packet[nextPosAfterName + 1].toInt() and 0xFF)

        val domain = if (labels.isEmpty()) "." else labels.joinToString(".")
        return DnsQuestionInfo(
            transactionId = txId,
            domain = domain,
            queryType = qType,
            queryTypeName = queryTypeToName(qType)
        )
    }

    fun queryTypeToName(type: Int): String = when (type) {
        1 -> "A"
        2 -> "NS"
        5 -> "CNAME"
        6 -> "SOA"
        12 -> "PTR"
        15 -> "MX"
        16 -> "TXT"
        28 -> "AAAA"
        33 -> "SRV"
        64 -> "SVCB"
        65 -> "HTTPS"
        255 -> "ANY"
        else -> "TYPE$type"
    }
}
