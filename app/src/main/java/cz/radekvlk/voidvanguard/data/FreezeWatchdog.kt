package cz.radekvlk.voidvanguard.data

import android.content.Context
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import cz.radekvlk.voidvanguard.BuildConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight off-thread watchdog that detects main-thread UI/render stalls (>= 3.5s)
 * during active gameplay and persists the Main Thread stack trace for the next launch.
 * Zero allocations on the per-frame heartbeat path.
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
                runCatching {
                    val report = buildReport(stallMs)
                    prefs.edit()
                        .putString(KEY_LAST_REPORT, report)
                        .putBoolean(KEY_UNREAD, true)
                        .commit()
                }
            }
        }
    }

    private fun buildReport(stallMs: Long): String {
        val sb = StringBuilder(2048)
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        sb.append("VOID VANGUARD FREEZE DIAGNOSTIC\n")
        sb.append("Time: ").append(ts).append('\n')
        sb.append("App: v").append(BuildConfig.VERSION_NAME)
            .append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
        sb.append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            .append(" | Android SDK ").append(Build.VERSION.SDK_INT).append('\n')
        sb.append("Stall: ").append(stallMs).append(" ms\n")
        sb.append("State: mode=").append(lastMode)
            .append(" sector=").append(lastSector)
            .append(" wave=").append(lastWave)
            .append(" score=").append(lastScore)
            .append(" enemies=").append(lastEnemies)
            .append(" projectiles=").append(lastProjectiles)
            .append("\n\n")

        val mainThread = Looper.getMainLooper().thread
        sb.append("=== MAIN THREAD (").append(mainThread.state).append(") ===\n")
        val mainTrace = mainThread.stackTrace
        val mainLimit = minOf(mainTrace.size, MAX_MAIN_FRAMES)
        for (i in 0 until mainLimit) {
            sb.append("  at ").append(mainTrace[i]).append('\n')
        }
        if (mainTrace.size > mainLimit) {
            sb.append("  ... +").append(mainTrace.size - mainLimit).append(" more frames\n")
        }

        val interestedNames = setOf("VoidAudio", "VoidHaptics", "RenderThread")
        val allTraces = runCatching { Thread.getAllStackTraces() }.getOrNull()
        if (allTraces != null) {
            for ((t, trace) in allTraces) {
                val tName = t.name
                if (tName !in interestedNames && !tName.contains("RenderThread", ignoreCase = true)) continue
                sb.append("\n=== ").append(tName).append(" (").append(t.state).append(") ===\n")
                val limit = minOf(trace.size, MAX_WORKER_FRAMES)
                for (i in 0 until limit) {
                    sb.append("  at ").append(trace[i]).append('\n')
                }
            }
        }
        return sb.toString()
    }

    companion object {
        private const val PREFS_NAME = "void_vanguard_diag"
        private const val KEY_LAST_REPORT = "last_report"
        private const val KEY_UNREAD = "unread"
        private const val POLL_INTERVAL_MS = 1000L
        private const val STALL_THRESHOLD_MS = 3500L
        private const val MAX_MAIN_FRAMES = 32
        private const val MAX_WORKER_FRAMES = 14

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
    }
}
