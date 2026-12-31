package dev.bonhomiefela.dnsautomate.domain

import com.google.common.truth.Truth.assertThat
import dev.bonhomiefela.dnsautomate.data.model.Presets
import org.junit.Test

class RuleResolverTest {

    private val resolver = RuleResolver()
    private val auto = Presets.defaultProfiles.first { it.id == Presets.SYSTEM_AUTO_ID }
    private val off = Presets.defaultProfiles.first { it.id == Presets.OFF_ID }
    private val adguard = Presets.defaultProfiles.first { it.id == Presets.ADGUARD_ID }
    private val cloudflare = Presets.defaultProfiles.first { it.id == Presets.CLOUDFLARE_ID }
    private val dohOnly = DnsProfile(
        id = "custom_doh",
        name = "Custom DoH",
        protocol = DnsProtocol.DOH,
        dohUrl = "https://example.com/dns-query"
    )

    private val profiles = listOf(auto, off, adguard, cloudflare, dohOnly).associateBy { it.id }

    @Test
    fun resolvesPerAppRulesCorrectly() {
        val rules = mapOf(
            "com.whatsapp" to AppRule("com.whatsapp", auto.id),
            "com.google.android.youtube" to AppRule("com.google.android.youtube", adguard.id),
            "com.android.chrome" to AppRule("com.android.chrome", cloudflare.id)
        )

        val whatsappDecision = resolver.resolve(
            "com.whatsapp", rules, profiles, cloudflare, off,
            perAppSwitchingEnabled = true, engineMode = EngineMode.PRIVATE_DNS
        )
        assertThat(whatsappDecision.profile.id).isEqualTo(auto.id)
        assertThat(whatsappDecision.source).isEqualTo(ResolutionSource.APP_RULE)

        val youtubeDecision = resolver.resolve(
            "com.google.android.youtube", rules, profiles, auto, off,
            perAppSwitchingEnabled = true, engineMode = EngineMode.PRIVATE_DNS
        )
        assertThat(youtubeDecision.profile.id).isEqualTo(adguard.id)
    }

    @Test
    fun locksToUniversalDnsWhenPerAppSwitchingDisabled() {
        val rules = mapOf(
            "com.google.android.youtube" to AppRule("com.google.android.youtube", adguard.id)
        )

        val decision = resolver.resolve(
            "com.google.android.youtube", rules, profiles, auto, cloudflare,
            perAppSwitchingEnabled = false, engineMode = EngineMode.PRIVATE_DNS
        )
        assertThat(decision.profile.id).isEqualTo(cloudflare.id)
        assertThat(decision.source).isEqualTo(ResolutionSource.UNIVERSAL_LOCK)
    }

    @Test
    fun fallsBackToDefaultWhenRuleDisabledOrMissing() {
        val rules = mapOf(
            "com.example.app" to AppRule("com.example.app", adguard.id, enabled = false)
        )

        val disabledDecision = resolver.resolve(
            "com.example.app", rules, profiles, cloudflare, off,
            perAppSwitchingEnabled = true, engineMode = EngineMode.LOCAL_VPN
        )
        assertThat(disabledDecision.profile.id).isEqualTo(cloudflare.id)
        assertThat(disabledDecision.source).isEqualTo(ResolutionSource.DEFAULT_FALLBACK)

        val nullPkgDecision = resolver.resolve(
            null, rules, profiles, cloudflare, off,
            perAppSwitchingEnabled = true, engineMode = EngineMode.LOCAL_VPN
        )
        assertThat(nullPkgDecision.profile.id).isEqualTo(cloudflare.id)
    }

    @Test
    fun fallsBackSafelyForDohOnlyProfileInPrivateDnsMode() {
        val rules = mapOf("com.browser" to AppRule("com.browser", dohOnly.id))

        val privateDnsDecision = resolver.resolve(
            "com.browser", rules, profiles, adguard, off,
            perAppSwitchingEnabled = true, engineMode = EngineMode.PRIVATE_DNS
        )
        assertThat(privateDnsDecision.profile.id).isEqualTo(adguard.id)
        assertThat(privateDnsDecision.source).isEqualTo(ResolutionSource.COMPATIBILITY_FALLBACK)
        assertThat(privateDnsDecision.warning).isNotNull()

        val vpnDecision = resolver.resolve(
            "com.browser", rules, profiles, adguard, off,
            perAppSwitchingEnabled = true, engineMode = EngineMode.LOCAL_VPN
        )
        assertThat(vpnDecision.profile.id).isEqualTo(dohOnly.id)
        assertThat(vpnDecision.source).isEqualTo(ResolutionSource.APP_RULE)
    }

    @Test
    fun ignoresSystemOverlaysAndSelfPackage() {
        assertThat(RuleResolver.shouldIgnoreForegroundPackage("com.android.systemui", "dev.bonhomiefela.dnsautomate")).isTrue()
        assertThat(RuleResolver.shouldIgnoreForegroundPackage("dev.bonhomiefela.dnsautomate", "dev.bonhomiefela.dnsautomate")).isTrue()
        assertThat(RuleResolver.shouldIgnoreForegroundPackage("com.google.android.youtube", "dev.bonhomiefela.dnsautomate")).isFalse()
    }
}
