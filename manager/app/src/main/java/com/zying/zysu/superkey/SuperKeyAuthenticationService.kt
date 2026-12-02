package com.zying.zysu.superkey

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import com.zying.zysu.Natives
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** A non-restarting background action that authenticates a saved SuperKey once. */
class SuperKeyAuthenticationService : Service() {
    private val executor = Executors.newSingleThreadExecutor()
    private val authenticationStarted = AtomicBoolean(false)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_AUTHENTICATE_SAVED_SUPERKEY) {
            stopSelfResult(startId)
            return START_NOT_STICKY
        }

        if (authenticationStarted.compareAndSet(false, true)) {
            val trigger = intent.getStringExtra(EXTRA_TRIGGER) ?: "unknown"
            executor.execute {
                var success = false
                var attempts = 0
                try {
                    val superKey = SuperKeyHelper.getSavedSuperKey(this)
                    if (
                        SuperKeyHelper.isAutoAuthenticationEnabled(this) && superKey != null
                    ) {
                        // One logical authentication attempt. The key never leaves this process.
                        // Keep this secondary process read-only: SharedPreferences
                        // cannot merge concurrent writes from the main process.
                        //
                        // The kernel pins the manager package appid through an
                        // asynchronous scan, so the first attempt right after
                        // BOOT_COMPLETED can land before the mapping is ready.
                        // Retry with backoff instead of giving up once; a
                        // transient rejection must not lose auto-login for the
                        // whole boot.
                        while (attempts < MAX_AUTHENTICATION_ATTEMPTS) {
                            attempts++
                            success = Natives.authenticateSuperKey(superKey)
                            if (success || attempts >= MAX_AUTHENTICATION_ATTEMPTS) {
                                break
                            }
                            Thread.sleep(AUTHENTICATION_RETRY_DELAYS_MS[attempts - 1])
                        }
                    }
                    Log.i(TAG, "automatic SuperKey authentication success=$success " +
                        "trigger=$trigger attempts=$attempts")
                } catch (throwable: Throwable) {
                    Log.e(TAG, "automatic SuperKey authentication failed", throwable)
                } finally {
                    // START_NOT_STICKY + stopSelf means a failure is swallowed without retry.
                    stopSelf()
                }
            }
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ZySUSuperKey"
        const val ACTION_AUTHENTICATE_SAVED_SUPERKEY =
            "com.zying.zysu.superkey.AUTHENTICATE_SAVED_SUPERKEY"
        const val EXTRA_TRIGGER = "trigger"

        // Bounded by the kernel's per-UID quota (5 attempts per 30 s): keep the
        // whole retry sequence inside one quota window so a stale saved key
        // still leaves the manual dialog a slot.
        private const val MAX_AUTHENTICATION_ATTEMPTS = 4
        private val AUTHENTICATION_RETRY_DELAYS_MS = longArrayOf(1500, 3000, 6000)
    }
}