package dev.bonhomiefela.dnsautomate.data.repository

import com.google.common.truth.Truth.assertThat
import dev.bonhomiefela.dnsautomate.data.model.Presets
import dev.bonhomiefela.dnsautomate.domain.AppRule
import dev.bonhomiefela.dnsautomate.domain.AppSettings
import dev.bonhomiefela.dnsautomate.domain.DnsProfile
import dev.bonhomiefela.dnsautomate.domain.DnsProtocol
import org.junit.Test

class ConfigBackupSerializerTest {

    private val serializer = ConfigBackupSerializer()

    @Test
    fun roundTripsProfilesRulesAndSettings() {
        val profiles = Presets.defaultProfiles + DnsProfile(
            id = "custom_next",
            name = "My NextDNS",
            protocol = DnsProtocol.DOT,
            hostname = "abc123.dns.nextdns.io"
        )
        val rules = listOf(
            AppRule("com.whatsapp", Presets.SYSTEM_AUTO_ID),
            AppRule("com.google.android.youtube", Presets.ADGUARD_ID),
            AppRule("com.android.chrome", "custom_next")
        )
        val settings = AppSettings(
            defaultProfileId = Presets.CLOUDFLARE_ID,
            universalProfileId = Presets.QUAD9_ID,
            perAppSwitchingEnabled = false,
            applyUniversalOnStop = true,
            switchDebounceMs = 400L,
            enableIpv6Vpn = false
        )

        val json = serializer.encode(profiles, rules, settings)
        val decoded = serializer.decode(json).getOrThrow()

        assertThat(decoded.profiles).hasSize(profiles.size)
        assertThat(decoded.rules).hasSize(3)
        assertThat(decoded.defaultProfileId).isEqualTo(Presets.CLOUDFLARE_ID)
        assertThat(decoded.universalProfileId).isEqualTo(Presets.QUAD9_ID)
        assertThat(decoded.perAppSwitchingEnabled).isFalse()
        assertThat(decoded.switchDebounceMs).isEqualTo(400L)
        assertThat(decoded.enableIpv6Vpn).isFalse()
    }

    @Test
    fun rejectsInvalidProfileOnImport() {
        val badJson = """
            {
              "version": 1,
              "profiles": [
                { "id": "bad", "name": "Bad DoT", "protocol": "DOT", "hostname": "https://not-a-host/" }
              ],
              "rules": []
            }
        """.trimIndent()
        val result = serializer.decode(badJson)
        assertThat(result.isFailure).isTrue()
    }
}
