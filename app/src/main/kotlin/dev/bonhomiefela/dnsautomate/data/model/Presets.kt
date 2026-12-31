package dev.bonhomiefela.dnsautomate.data.model

import dev.bonhomiefela.dnsautomate.domain.DnsProfile
import dev.bonhomiefela.dnsautomate.domain.DnsProtocol

object Presets {
    const val SYSTEM_AUTO_ID = "preset_system_auto"
    const val OFF_ID = "preset_off"
    const val CLOUDFLARE_ID = "preset_cloudflare"
    const val ADGUARD_ID = "preset_adguard"
    const val NEXTDNS_ID = "preset_nextdns"
    const val QUAD9_ID = "preset_quad9"
    const val GOOGLE_ID = "preset_google"

    val defaultProfiles: List<DnsProfile> = listOf(
        DnsProfile(
            id = SYSTEM_AUTO_ID,
            name = "Automatic (System Default)",
            protocol = DnsProtocol.SYSTEM_DEFAULT,
            isBuiltIn = true
        ),
        DnsProfile(
            id = OFF_ID,
            name = "Off (No Private DNS)",
            protocol = DnsProtocol.OFF,
            isBuiltIn = true
        ),
        DnsProfile(
            id = ADGUARD_ID,
            name = "AdGuard DNS",
            protocol = DnsProtocol.DOT,
            hostname = "dns.adguard-dns.com",
            dohUrl = "https://dns.adguard-dns.com/dns-query",
            ipAddresses = listOf("94.140.14.14", "94.140.15.15"),
            port = 853,
            isBuiltIn = true
        ),
        DnsProfile(
            id = CLOUDFLARE_ID,
            name = "Cloudflare (1.1.1.1)",
            protocol = DnsProtocol.DOT,
            hostname = "1dot1dot1dot1.cloudflare-dns.com",
            dohUrl = "https://cloudflare-dns.com/dns-query",
            ipAddresses = listOf("1.1.1.1", "1.0.0.1"),
            port = 853,
            isBuiltIn = true
        ),
        DnsProfile(
            id = NEXTDNS_ID,
            name = "NextDNS (Custom ID)",
            protocol = DnsProtocol.DOT,
            hostname = "dns.nextdns.io",
            dohUrl = "https://dns.nextdns.io",
            ipAddresses = listOf("45.90.28.0", "45.90.30.0"),
            port = 853,
            isBuiltIn = false
        ),
        DnsProfile(
            id = QUAD9_ID,
            name = "Quad9 (Security)",
            protocol = DnsProtocol.DOT,
            hostname = "dns.quad9.net",
            dohUrl = "https://dns.quad9.net/dns-query",
            ipAddresses = listOf("9.9.9.9", "149.112.112.112"),
            port = 853,
            isBuiltIn = true
        ),
        DnsProfile(
            id = GOOGLE_ID,
            name = "Google Public DNS",
            protocol = DnsProtocol.DOT,
            hostname = "dns.google",
            dohUrl = "https://dns.google/dns-query",
            ipAddresses = listOf("8.8.8.8", "8.8.4.4"),
            port = 853,
            isBuiltIn = true
        )
    )
}
