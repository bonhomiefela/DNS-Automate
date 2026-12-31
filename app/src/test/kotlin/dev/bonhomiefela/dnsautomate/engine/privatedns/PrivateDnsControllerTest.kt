package dev.bonhomiefela.dnsautomate.engine.privatedns

import com.google.common.truth.Truth.assertThat
import dev.bonhomiefela.dnsautomate.data.model.Presets
import dev.bonhomiefela.dnsautomate.domain.DnsProfile
import dev.bonhomiefela.dnsautomate.domain.DnsProtocol
import org.junit.Test

class PrivateDnsControllerTest {

    @Test
    fun appliesSettingsAndIsIdempotentOnDuplicateWrite() {
        val store = mutableMapOf<String, String?>()
        var writeCount = 0
        val controller = PrivateDnsController(
            settingsReader = { store[it] },
            settingsWriter = { k, v ->
                writeCount++
                store[k] = v
            }
        )

        val adguard = Presets.defaultProfiles.first { it.id == Presets.ADGUARD_ID }
        val first = controller.applyProfile(adguard)
        assertThat(first).isInstanceOf(ApplyResult.Applied::class.java)
        assertThat(store[PrivateDnsController.KEY_PRIVATE_DNS_MODE]).isEqualTo("hostname")
        assertThat(store[PrivateDnsController.KEY_PRIVATE_DNS_SPECIFIER]).isEqualTo("dns.adguard-dns.com")
        assertThat(writeCount).isEqualTo(2)

        val second = controller.applyProfile(adguard)
        assertThat(second).isInstanceOf(ApplyResult.Unchanged::class.java)
        assertThat(writeCount).isEqualTo(2)
    }

    @Test
    fun mapsAutomaticAndOffModesAndRestoresSnapshot() {
        val store = mutableMapOf<String, String?>(
            PrivateDnsController.KEY_PRIVATE_DNS_MODE to "hostname",
            PrivateDnsController.KEY_PRIVATE_DNS_SPECIFIER to "dns.quad9.net"
        )
        val controller = PrivateDnsController(
            settingsReader = { store[it] },
            settingsWriter = { k, v -> store[k] = v }
        )
        val snapshot = controller.readSnapshot()

        val auto = Presets.defaultProfiles.first { it.id == Presets.SYSTEM_AUTO_ID }
        controller.applyProfile(auto)
        assertThat(store[PrivateDnsController.KEY_PRIVATE_DNS_MODE]).isEqualTo("opportunistic")

        val off = Presets.defaultProfiles.first { it.id == Presets.OFF_ID }
        controller.applyProfile(off)
        assertThat(store[PrivateDnsController.KEY_PRIVATE_DNS_MODE]).isEqualTo("off")

        controller.restoreSnapshot(snapshot)
        assertThat(store[PrivateDnsController.KEY_PRIVATE_DNS_MODE]).isEqualTo("hostname")
        assertThat(store[PrivateDnsController.KEY_PRIVATE_DNS_SPECIFIER]).isEqualTo("dns.quad9.net")
    }

    @Test
    fun handlesSecurityExceptionGracefully() {
        val controller = PrivateDnsController(
            settingsReader = { "opportunistic" },
            settingsWriter = { _, _ -> throw SecurityException("denied") }
        )
        val profile = DnsProfile("test", "Test", DnsProtocol.DOT, hostname = "dns.example.com")
        val result = controller.applyProfile(profile)
        assertThat(result).isInstanceOf(ApplyResult.Failed::class.java)
        assertThat((result as ApplyResult.Failed).isPermissionError).isTrue()
    }
}
