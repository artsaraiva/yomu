package com.yomu.app.service

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build

/** [ExitReasons] from `ActivityManager.getHistoricalProcessExitReasons`, which Android keeps from API 30 on (#594). */
class ActivityManagerExitReasons(private val context: Context) : ExitReasons {
    override fun lowMemoryExitSince(sinceMs: Long): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val manager = context.getSystemService(ActivityManager::class.java) ?: return false
        // The newest record is the last process's end, since the crash net reads it once at every process start.
        return manager.getHistoricalProcessExitReasons(context.packageName, 0, 1)
            .any { it.reason == ApplicationExitInfo.REASON_LOW_MEMORY && it.timestamp >= sinceMs }
    }
}
