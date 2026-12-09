package com.wangzan101.mika.cap.phone.shell

import android.content.Context
import android.os.Binder
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.Process
import androidx.annotation.Keep
import com.wangzan101.mika.BuildConfig
import com.wangzan101.mika.core.shell.HelperHandoff
import com.wangzan101.mika.shell.IMikaShell
import kotlin.system.exitProcess

/**
 * Shizuku's reflected entry point. Kotlin generates the complete AIDL forwarding surface;
 * normal IPC still passes through ShellService's caller gate and pipe cleanup.
 */
@Keep
class ShizukuShellUserService private constructor(
    private val delegate: ShellService,
    private val allowedUid: Int,
) : IMikaShell.Stub(), IMikaShell by delegate {
    private constructor(prepared: Pair<Int, ShellService>) : this(prepared.second, prepared.first)
    @Keep constructor(context: Context) : this(prepare(context))
    @Keep constructor() : this(prepare(null))

    // Delegation must not return the inner binder: Shizuku's destroy interception belongs to this wrapper.
    override fun asBinder(): IBinder = this
    override fun destroy() {
        runCatching { delegate.releaseAll() }
        exitProcess(0)
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == DESTROY_AIDL_TRANSACTION || code == DESTROY_RAW_TRANSACTION) {
            val caller = Binder.getCallingUid()
            if (caller != allowedUid && caller != Process.myUid() && caller != HelperHandoff.SHELL_UID && caller != 0) {
                throw SecurityException("caller $caller is not allowed")
            }
            runCatching { delegate.releaseAll() }
            reply?.writeNoException()
            exitProcess(0)
        }
        return delegate.onTransact(code, data, reply, flags)
    }

    private companion object {
        const val DESTROY_RAW_TRANSACTION = 16777114
        const val DESTROY_AIDL_TRANSACTION = FIRST_CALL_TRANSACTION + DESTROY_RAW_TRANSACTION

        fun prepare(context: Context?): Pair<Int, ShellService> {
            ensureMainLooper()
            val uid = resolveUid(context)
            return uid to ShellService(allowedUid = uid).apply { recoverMuted() }
        }

        fun ensureMainLooper() {
            if (Looper.getMainLooper() == null) {
                @Suppress("DEPRECATION")
                Looper.prepareMainLooper()
            }
        }

        fun resolveUid(context: Context?): Int {
            val fromContext = runCatching {
                context?.takeIf { it.packageName == BuildConfig.APPLICATION_ID }?.applicationInfo?.uid
            }.getOrNull()
            if (fromContext != null && fromContext > 0 && fromContext != HelperHandoff.SHELL_UID && fromContext != Process.SYSTEM_UID) {
                return fromContext
            }
            val pm = runCatching { context?.packageManager }.getOrNull() ?: ShellContext.create().packageManager
            return pm.getApplicationInfo(BuildConfig.APPLICATION_ID, 0).uid
        }
    }
}
