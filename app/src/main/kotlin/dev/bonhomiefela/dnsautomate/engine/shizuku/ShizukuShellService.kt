package dev.bonhomiefela.dnsautomate.engine.shizuku

import dev.bonhomiefela.dnsautomate.IShizukuShellService
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged process (shell UID 2000 or root UID 0).
 * Keeps zero reliance on hidden/private reflection APIs across Android 10–16.
 */
class ShizukuShellService : IShizukuShellService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun grantWriteSecureSettings(packageName: String): String {
        if (!isSafePackageName(packageName)) {
            return "ERROR: Invalid package name"
        }
        return execCommand(
            arrayOf("pm", "grant", packageName, "android.permission.WRITE_SECURE_SETTINGS")
        )
    }

    override fun runPrivateDnsCommand(mode: String, specifier: String): String {
        val allowedModes = setOf("off", "opportunistic", "hostname")
        if (mode !in allowedModes) return "ERROR: Invalid mode '$mode'"

        val modeResult = execCommand(arrayOf("settings", "put", "global", "private_dns_mode", mode))
        if (modeResult.startsWith("ERROR:")) return modeResult

        return if (mode == "hostname" && specifier.isNotBlank()) {
            if (!specifier.matches(Regex("^[A-Za-z0-9.-]+$"))) {
                "ERROR: Invalid hostname"
            } else {
                execCommand(arrayOf("settings", "put", "global", "private_dns_specifier", specifier))
            }
        } else {
            "OK"
        }
    }

    private fun execCommand(args: Array<String>): String = try {
        val process = Runtime.getRuntime().exec(args)
        val stdout = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText().trim() }
        val stderr = BufferedReader(InputStreamReader(process.errorStream)).use { it.readText().trim() }
        val exitCode = process.waitFor()
        if (exitCode == 0) {
            if (stdout.isNotEmpty()) "OK: $stdout" else "OK"
        } else {
            "ERROR ($exitCode): ${stderr.ifEmpty { stdout }}"
        }
    } catch (t: Throwable) {
        "ERROR: ${t.message ?: t.javaClass.simpleName}"
    }

    private fun isSafePackageName(pkg: String): Boolean =
        pkg.matches(Regex("^[A-Za-z0-9._]+$"))
}
