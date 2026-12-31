package dev.bonhomiefela.dnsautomate.engine.vpn

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.ByteArrayOutputStream

class DnsWireCodecTest {

    @Test
    fun parsesStandardAQuery() {
        val packet = buildQuery(0x1A2B, "dns.adguard-dns.com", 1)
        val info = DnsWireCodec.parseQuestion(packet)

        assertThat(info).isNotNull()
        assertThat(info!!.transactionId).isEqualTo(0x1A2B)
        assertThat(info.domain).isEqualTo("dns.adguard-dns.com")
        assertThat(info.queryType).isEqualTo(1)
        assertThat(info.queryTypeName).isEqualTo("A")
    }

    @Test
    fun parsesAaaaQuery() {
        val packet = buildQuery(0x0042, "example.org", 28)
        val info = DnsWireCodec.parseQuestion(packet)

        assertThat(info).isNotNull()
        assertThat(info!!.domain).isEqualTo("example.org")
        assertThat(info.queryTypeName).isEqualTo("AAAA")
    }

    @Test
    fun guardsAgainstCompressionPointerLoop() {
        val header = byteArrayOf(
            0x00, 0x01, 0x01, 0x00,
            0x00, 0x01, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
            0xC0.toByte(), 0x0C, // Self-referencing pointer!
            0x00, 0x01, 0x00, 0x01
        )
        assertThat(DnsWireCodec.parseQuestion(header)).isNull()
    }

    private fun buildQuery(txId: Int, domain: String, qType: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write((txId ushr 8) and 0xFF)
        out.write(txId and 0xFF)
        out.write(byteArrayOf(0x01, 0x00)) // RD=1
        out.write(byteArrayOf(0x00, 0x01)) // QDCOUNT=1
        out.write(byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        domain.split(".").forEach { label ->
            val bytes = label.toByteArray(Charsets.US_ASCII)
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0x00)
        out.write((qType ushr 8) and 0xFF)
        out.write(qType and 0xFF)
        out.write(byteArrayOf(0x00, 0x01)) // QCLASS=IN
        return out.toByteArray()
    }
}
