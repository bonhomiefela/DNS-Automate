package dev.bonhomiefela.dnsautomate.engine.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import dev.bonhomiefela.dnsautomate.BuildConfig
import dev.bonhomiefela.dnsautomate.IShizukuShellService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import kotlin.coroutines.resume

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_DENIED,
    READY
}

/**
 * Manages Shizuku binder lifecycle, authorization prompts, and one-tap
 * WRITE_SECURE_SETTINGS permission grant via [ShizukuShellService].
 */
class ShizukuManager(private val context: Context) {

    private val _status = MutableStateFlow(ShizukuStatus.NOT_INSTALLED)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        refreshStatus()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
                refreshStatus()
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    onPermissionGrantedCallback?.invoke()
                }
            }
        }

    var onPermissionGrantedCallback: (() -> Unit)? = null

    fun registerListeners() {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
        refreshStatus()
    }

    fun unregisterListeners() {
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        }
    }

    fun isShizukuInstalled(): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun refreshStatus(): ShizukuStatus {
        val next = when {
            !isShizukuInstalled() && !safePingBinder() -> ShizukuStatus.NOT_INSTALLED
            !safePingBinder() -> ShizukuStatus.NOT_RUNNING
            safeCheckPermission() != PackageManager.PERMISSION_GRANTED -> ShizukuStatus.PERMISSION_DENIED
            else -> ShizukuStatus.READY
        }
        _status.value = next
        return next
    }

    fun requestPermission() {
        if (!safePingBinder()) {
            refreshStatus()
            return
        }
        runCatching {
            if (!Shizuku.isPreV11()) {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            }
        }
    }

    suspend fun grantWriteSecureSettingsViaShizuku(): Result<String> {
        if (refreshStatus() != ShizukuStatus.READY) {
            return Result.failure(
                IllegalStateException("Shizuku is not ready (status: ${_status.value}).")
            )
        }

        return withUserService { service ->
            val output = service.grantWriteSecureSettings(context.packageName)
            if (output.startsWith("OK")) Result.success(output)
            else Result.failure(IllegalStateException(output))
        } ?: Result.failure(IllegalStateException("Timed out connecting to Shizuku UserService."))
    }

    suspend fun applyPrivateDnsViaShizuku(mode: String, specifier: String?): Result<String> {
        if (refreshStatus() != ShizukuStatus.READY) {
            return Result.failure(IllegalStateException("Shizuku is not ready."))
        }
        return withUserService { service ->
            val output = service.runPrivateDnsCommand(mode, specifier.orEmpty())
            if (output.startsWith("OK")) Result.success(output)
            else Result.failure(IllegalStateException(output))
        } ?: Result.failure(IllegalStateException("Timed out connecting to Shizuku UserService."))
    }

    private suspend fun <T> withUserService(block: (IShizukuShellService) -> T): T? {
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShizukuShellService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        return withTimeoutOrNull(8_000L) {
            suspendCancellableCoroutine { cont ->
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        val service = IShizukuShellService.Stub.asInterface(binder)
                        val result = try {
                            block(service)
                        } finally {
                            runCatching { Shizuku.unbindUserService(args, this, true) }
                        }
                        if (cont.isActive) cont.resume(result)
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
                cont.invokeOnCancellation {
                    runCatching { Shizuku.unbindUserService(args, connection, true) }
                }
                try {
                    Shizuku.bindUserService(args, connection)
                } catch (_: Throwable) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private fun safePingBinder(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    private fun safeCheckPermission(): Int = try {
        Shizuku.checkSelfPermission()
    } catch (_: Throwable) {
        PackageManager.PERMISSION_DENIED
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val SHIZUKU_PERMISSION_REQUEST_CODE = 1001
    }
}
