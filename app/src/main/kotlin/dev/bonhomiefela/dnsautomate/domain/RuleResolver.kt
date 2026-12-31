package dev.bonhomiefela.dnsautomate.domain

/**
 * Pure Kotlin rule resolver used by both Mode A (Private DNS) and Mode B (Local VPN).
 */
class RuleResolver {

    /**
     * Resolves the effective [DnsProfile] for [packageName].
     *
     * When [perAppSwitchingEnabled] is false, [universalProfile] is always returned
     * so one single DNS stays active across every application.
     */
    fun resolve(
        packageName: String?,
        rulesByPackage: Map<String, AppRule>,
        profilesById: Map<String, DnsProfile>,
        defaultProfile: DnsProfile,
        universalProfile: DnsProfile,
        perAppSwitchingEnabled: Boolean,
        engineMode: EngineMode
    ): ResolvedDecision {
        if (!perAppSwitchingEnabled) {
            return ensureCompatibility(
                candidate = universalProfile,
                fallback = defaultProfile,
                source = ResolutionSource.UNIVERSAL_LOCK,
                engineMode = engineMode
            )
        }

        val rule = packageName?.let { rulesByPackage[it] }
        if (rule != null && rule.enabled) {
            val matchedProfile = profilesById[rule.profileId]
            if (matchedProfile != null) {
                return ensureCompatibility(
                    candidate = matchedProfile,
                    fallback = defaultProfile,
                    source = ResolutionSource.APP_RULE,
                    engineMode = engineMode
                )
            }
        }

        return ensureCompatibility(
            candidate = defaultProfile,
            fallback = defaultProfile,
            source = ResolutionSource.DEFAULT_FALLBACK,
            engineMode = engineMode
        )
    }

    private fun ensureCompatibility(
        candidate: DnsProfile,
        fallback: DnsProfile,
        source: ResolutionSource,
        engineMode: EngineMode
    ): ResolvedDecision {
        if (engineMode != EngineMode.PRIVATE_DNS) {
            return ResolvedDecision(candidate, source)
        }

        return when (candidate.protocol) {
            DnsProtocol.SYSTEM_DEFAULT, DnsProtocol.OFF -> ResolvedDecision(candidate, source)
            DnsProtocol.DOT -> {
                if (!candidate.hostname.isNullOrBlank()) {
                    ResolvedDecision(candidate, source)
                } else {
                    ResolvedDecision(
                        profile = fallback.takeIf { it.supportsPrivateDns }
                            ?: DnsProfile("fallback_auto", "Automatic", DnsProtocol.SYSTEM_DEFAULT),
                        source = ResolutionSource.COMPATIBILITY_FALLBACK,
                        warning = "${candidate.name} has no DoT hostname configured; fell back to ${fallback.name}."
                    )
                }
            }
            DnsProtocol.DOH, DnsProtocol.PLAIN_UDP -> {
                if (!candidate.hostname.isNullOrBlank()) {
                    ResolvedDecision(
                        profile = candidate.copy(protocol = DnsProtocol.DOT),
                        source = source,
                        warning = "Private DNS uses DoT; applied hostname ${candidate.hostname} for ${candidate.name}."
                    )
                } else {
                    ResolvedDecision(
                        profile = fallback.takeIf { it.supportsPrivateDns }
                            ?: DnsProfile("fallback_auto", "Automatic", DnsProtocol.SYSTEM_DEFAULT),
                        source = ResolutionSource.COMPATIBILITY_FALLBACK,
                        warning = "${candidate.name} (${candidate.protocol}) requires Local VPN mode; fell back to ${fallback.name}."
                    )
                }
            }
        }
    }

    companion object {
        /**
         * Packages ignored by the foreground accessibility monitor so pulling down the
         * notification shade, opening the keyboard, or system dialogs doesn't flap DNS.
         */
        val DEFAULT_IGNORED_PACKAGES: Set<String> = setOf(
            "com.android.systemui",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
            "com.touchtype.swiftkey",
            "com.android.inputmethod.latin",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "android"
        )

        fun shouldIgnoreForegroundPackage(
            packageName: String,
            selfPackageName: String,
            extraIgnored: Set<String> = emptySet()
        ): Boolean {
            if (packageName.isBlank()) return true
            if (packageName == selfPackageName) return true
            if (packageName in DEFAULT_IGNORED_PACKAGES) return true
            if (packageName in extraIgnored) return true
            return false
        }
    }
}
