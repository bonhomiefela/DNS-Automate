package dev.bonhomiefela.dnsautomate.engine.vpn

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.net.InetAddress
import java.nio.ByteBuffer

class PacketParserTest {

    @Test
    fun roundTripsIpv4UdpPacket() {
        val dnsPayload = byteArrayOf(0x12, 0x34, 0x01, 0x00, 0x00, 0x01)
        val request = ParsedPacket(
            ipVersion = 4,
            protocol = PacketParser.PROTO_UDP,
            srcAddress = InetAddress.getByName("10.111.222.2"),
            dstAddress = InetAddress.getByName("10.111.222.1"),
            srcPort = 54321,
            dstPort = 53,
            payload = dnsPayload
        )
        val responseBytes = PacketParser.buildUdpResponse(request, dnsPayload)
        val parsed = PacketParser.parse(responseBytes)

        assertThat(parsed).isNotNull()
        assertThat(parsed!!.ipVersion).isEqualTo(4)
        assertThat(parsed.protocol).isEqualTo(PacketParser.PROTO_UDP)
        assertThat(parsed.srcAddress.hostAddress).isEqualTo("10.111.222.1")
        assertThat(parsed.dstAddress.hostAddress).isEqualTo("10.111.222.2")
        assertThat(parsed.srcPort).isEqualTo(53)
        assertThat(parsed.dstPort).isEqualTo(54321)
        assertThat(parsed.payload).isEqualTo(dnsPayload)
    }

    @Test
    fun roundTripsIpv6UdpPacket() {
        val dnsPayload = byteArrayOf(0xAB.toByte(), 0xCD.toByte(), 0x01, 0x00)
        val request = ParsedPacket(
            ipVersion = 6,
            protocol = PacketParser.PROTO_UDP,
            srcAddress = InetAddress.getByName("fd00:111:222::2"),
            dstAddress = InetAddress.getByName("fd00:111:222::1"),
            srcPort = 40000,
            dstPort = 53,
            payload = dnsPayload
        )
        val responseBytes = PacketParser.buildUdpResponse(request, dnsPayload)
        val parsed = PacketParser.parse(responseBytes)

        assertThat(parsed).isNotNull()
        assertThat(parsed!!.ipVersion).isEqualTo(6)
        assertThat(parsed.srcPort).isEqualTo(53)
        assertThat(parsed.dstPort).isEqualTo(40000)
        assertThat(parsed.payload).isEqualTo(dnsPayload)
    }

    @Test
    fun buildsTcpResetForPort853Probe() {
        val request = ParsedPacket(
            ipVersion = 4,
            protocol = PacketParser.PROTO_TCP,
            srcAddress = InetAddress.getByName("10.111.222.2"),
            dstAddress = InetAddress.getByName("10.111.222.1"),
            srcPort = 44556,
            dstPort = 853,
            payload = ByteArray(0),
            tcpSeqNum = 100L,
            tcpFlags = PacketParser.TCP_FLAG_SYN
        )
        val rstBytes = PacketParser.buildTcpReset(request)
        val parsed = PacketParser.parse(rstBytes)

        assertThat(parsed).isNotNull()
        assertThat(parsed!!.protocol).isEqualTo(PacketParser.PROTO_TCP)
        assertThat(parsed.srcPort).isEqualTo(853)
        assertThat(parsed.dstPort).isEqualTo(44556)
        assertThat(parsed.tcpFlags and PacketParser.TCP_FLAG_RST).isNotEqualTo(0)
        assertThat(parsed.tcpFlags and PacketParser.TCP_FLAG_ACK).isNotEqualTo(0)
    }

    @Test
    fun rejectsTruncatedPacket() {
        assertThat(PacketParser.parse(ByteArray(8))).isNull()
        val junk = ByteBuffer.allocate(24).put(0x45.toByte()).array()
        assertThat(PacketParser.parse(junk, 12)).isNull()
    }
}
