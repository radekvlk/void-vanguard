package cz.radekvlk.voidvanguard.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import cz.radekvlk.voidvanguard.BuildConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight off-thread watchdog with 2-phase crash-proof capture (>= 2.0s stall)
 * plus Android 11+ ApplicationExitInfo history reader.
 * Zero allocations on the per-frame heartbeat / stage breadcrumb path.
 */
class FreezeWatchdog(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var released = false

    @Volatile
    private var armed = false

    @Volatile
    private var lastBeatUptimeMs = 0L

    @Volatile
    private var capturedForCurrentStall = false

    @Volatile
    private var lastStage = "INIT"

    @Volatile
    private var frameCount = 0L

    @Volatile
    private var lastMode = ""

    @Volatile
    private var lastSector = 1

    @Volatile
    private var lastWave = 1

    @Volatile
    private var lastScore = 0

    @Volatile
    private var lastEnemies = 0

    @Volatile
    private var lastProjectiles = 0

    private val thread = Thread({ runWatchdog() }, "VoidWatchdog").apply {
        isDaemon = true
        start()
    }

    fun setStage(stage: String) {
        lastStage = stage
    }

    fun beat(
        mode: String,
        sector: Int,
        wave: Int,
        score: Int,
        enemies: Int,
        projectiles: Int
    ) {
        lastMode = mode
        lastSector = sector
        lastWave = wave
        lastScore = score
        lastEnemies = enemies
        lastProjectiles = projectiles
        frameCount += 1L
        lastBeatUptimeMs = SystemClock.uptimeMillis()
        armed = true
        capturedForCurrentStall = false
    }

    fun disarm() {
        armed = false
        capturedForCurrentStall = false
    }

    fun release() {
        released = true
        armed = false
        runCatching { thread.interrupt() }
    }

    private fun runWatchdog() {
        while (!released) {
            try {
                Thread.sleep(POLL_INTERVAL_MS)
            } catch (_: InterruptedException) {
                if (released) return
            }
            if (released) return
            if (!armed || capturedForCurrentStall) continue

            val stallMs = SystemClock.uptimeMillis() - lastBeatUptimeMs
            if (stallMs >= STALL_THRESHOLD_MS && armed) {
                capturedForCurrentStall = true
                // Phase 1: Flush stage breadcrumbs and game state immediately WITHOUT pausing Main Thread
                val header = buildHeaderReport(stallMs, phase = "PRE_TRACE")
                runCatching {
                    prefs.edit()
                        .putString(KEY_LAST_REPORT, header)
                        .putBoolean(KEY_UNREAD, true)
                        .commit()
                }
                // Phase 2: Best-effort Main Thread stack trace (never calls Thread.getAllStackTraces)
                runCatching {
                    val full = appendMainThreadTrace(header)
                    prefs.edit()
                        .putString(KEY_LAST_REPORT, full)
                        .putBoolean(KEY_UNREAD, true)
                        .commit()
                }
            }
        }
    }

    private fun buildHeaderReport(stallMs: Long, phase: String): String {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return buildString(512) {
            append("VOID VANGUARD FREEZE DIAGNOSTIC (").append(phase).append(")\n")
            append("Time: ").append(ts).append('\n')
            append("App: v").append(BuildConfig.VERSION_NAME)
                .append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
            append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" | Android SDK ").append(Build.VERSION.SDK_INT).append('\n')
            append("Stall: ").append(stallMs).append(" ms | Frames: ").append(frameCount).append('\n')
            append("LastStage: ").append(lastStage).append('\n')
            append("State: mode=").append(lastMode)
                .append(" sector=").append(lastSector)
                .append(" wave=").append(lastWave)
                .append(" score=").append(lastScore)
                .append(" enemies=").append(lastEnemies)
                .append(" projectiles=").append(lastProjectiles)
                .append('\n')
        }
    }

    private fun appendMainThreadTrace(header: String): String {
        val sb = StringBuilder(header.length + 1536)
        sb.append(header.replace("(PRE_TRACE)", "(TRACE_OK)"))
        val mainThread = Looper.getMainLooper().thread
        sb.append("\n=== MAIN THREAD (").append(mainThread.state).append(") ===\n")
        val mainTrace = mainThread.stackTrace
        val mainLimit = minOf(mainTrace.size, MAX_MAIN_FRAMES)
        for (i in 0 until mainLimit) {
            sb.append("  at ").append(mainTrace[i]).append('\n')
        }
        if (mainTrace.size > mainLimit) {
            sb.append("  ... +").append(mainTrace.size - mainLimit).append(" more frames\n")
        }
        return sb.toString()
    }

    companion object {
        private const val PREFS_NAME = "void_vanguard_diag"
        private const val KEY_LAST_REPORT = "last_report"
        private const val KEY_UNREAD = "unread"
        private const val POLL_INTERVAL_MS = 500L
        private const val STALL_THRESHOLD_MS = 2000L
        private const val MAX_MAIN_FRAMES = 32
        private const val MAX_OS_TRACE_CHARS = 2500

        fun hasUnreadReport(context: Context): Boolean {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getBoolean(KEY_UNREAD, false) && !prefs.getString(KEY_LAST_REPORT, null).isNullOrBlank()
        }

        fun loadLastReport(context: Context): String? {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getString(KEY_LAST_REPORT, null)
        }

        fun markRead(context: Context) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putBoolean(KEY_UNREAD, false).apply()
        }

        fun buildCombinedDiagnosticReport(context: Context): String {
            val watchdogReport = loadLastReport(context)?.trim()
            val exitHistory = collectSystemExitHistory(context).trim()
            return buildString(3072) {
                append("VOID VANGUARD SYSTEM DIAGNOSTIC\n")
                append("App: v").append(BuildConfig.VERSION_NAME)
                    .append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
                append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                    .append(" | Android SDK ").append(Build.VERSION.SDK_INT).append("\n\n")

                append("=== LAST WATCHDOG REPORT ===\n")
                if (watchdogReport.isNullOrEmpty()) {
                    append("None captured yet.\n")
                } else {
                    append(watchdogReport).append('\n')
                }

                append("\n=== ANDROID SYSTEM EXIT HISTORY (LAST 5) ===\n")
                append(exitHistory).append('\n')
            }
        }

        fun collectSystemExitHistory(context: Context): String {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                return "System exit history requires Android 11+ (API 30)."
            }
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return "ActivityManager unavailable."
            val reasons = runCatching {
                am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
            }.getOrElse { err ->
                return "Failed to read exit reasons: ${err.javaClass.simpleName}: ${err.message}"
            }
            if (reasons.isEmpty()) {
                return "No historical process exits recorded by OS."
            }
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            return buildString(2048) {
                for ((idx, info) in reasons.withIndex()) {
                    append('#').append(idx + 1).append(' ')
                    append(fmt.format(Date(info.timestamp))).append(" | ")
                    append(exitReasonName(info.reason))
                    append(" status=").append(info.status)
                    append(" imp=").append(info.importance)
                    append(" pss=").append(info.pss / 1024L).append("MB")
                    append(" rss=").append(info.rss / 1024L).append("MB\n")
                    val desc = info.description
                    if (!desc.isNullOrBlank()) {
                        append("  desc: ").append(desc).append('\n')
                    }
                    val osTrace = runCatching {
                        info.traceInputStream?.bufferedReader()?.use { reader ->
                            val buf = CharArray(MAX_OS_TRACE_CHARS)
                            val n = reader.read(buf)
                            if (n > 0) String(buf, 0, n) else null
                        }
                    }.getOrNull()
                    if (!osTrace.isNullOrBlank()) {
                        append("  --- OS TRACE ---\n")
                        append(osTrace.trim()).append('\n')
                    }
                }
            }
        }

        fun exitReasonName(reason: Int): String = when (reason) {
            1 -> "EXIT_SELF"
            2 -> "SIGNALED"
            3 -> "LOW_MEMORY"
            4 -> "CRASH"
            5 -> "CRASH_NATIVE"
            6 -> "ANR"
            7 -> "INIT_FAILURE"
            8 -> "PERMISSION_CHANGE"
            9 -> "EXCESSIVE_RESOURCE_USAGE"
            10 -> "USER_REQUESTED"
            11 -> "USER_STOPPED"
            12 -> "DEPENDENCY_DIED"
            13 -> "OTHER"
            14 -> "FREEZER"
            15 -> "PACKAGE_STATE_CHANGE"
            16 -> "PACKAGE_UPDATED"
            else -> "REASON_$reason"
        }
    }
}
