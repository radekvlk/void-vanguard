package cz.radekvlk.voidvanguard.render

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import cz.radekvlk.voidvanguard.engine.GameEngine
import cz.radekvlk.voidvanguard.engine.HapticEvent
import cz.radekvlk.voidvanguard.engine.PlayerInput
import cz.radekvlk.voidvanguard.engine.SoundEvent
import cz.radekvlk.voidvanguard.model.GamePhase
import cz.radekvlk.voidvanguard.model.HudSnapshot
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Hardware-accelerated 120 Hz Canvas view driven by Choreographer.FrameCallback.
 * Thread-safe bridge for external Compose cockpit controls.
 */
@SuppressLint("ViewConstructor")
class GameCanvasView(
    context: Context,
    private val engine: GameEngine,
    private val onHudSnapshot: (HudSnapshot) -> Unit,
    private val onSoundEvents: (List<SoundEvent>) -> Unit,
    private val onHapticEvents: (List<HapticEvent>) -> Unit
) : View(context), Choreographer.FrameCallback {

    private val renderer = GameRenderer()
    private val pendingDragNormX = AtomicReference(0f)
    private val pendingMoveAxis = AtomicReference(0f)
    private val manualFireHeld = AtomicBoolean(false)
    private val dashRequested = AtomicBoolean(false)
    private val dashDirHint = AtomicReference(0f)
    private val empRequested = AtomicBoolean(false)

    @Volatile
    var directTouchDragEnabled: Boolean = false

    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var lastTouchX = 0f

    private var runningLoop = false
    private var lastFrameNanos = 0L
    private var lastHudPublishNanos = 0L
    private var lastPublishedPhase: GamePhase? = null
    private var lastPublishedLives: Int = -1

    init {
        isFocusable = false
    }

    fun addNormalizedDragDelta(deltaNormX: Float) {
        while (true) {
            val prev = pendingDragNormX.get()
            if (pendingDragNormX.compareAndSet(prev, prev + deltaNormX)) break
        }
    }

    fun setMoveAxis(axis: Float) {
        pendingMoveAxis.set(axis.coerceIn(-1f, 1f))
    }

    fun setManualFireHeld(held: Boolean) {
        manualFireHeld.set(held)
    }

    fun requestDash(directionHint: Float = 0f) {
        dashDirHint.set(directionHint)
        dashRequested.set(true)
    }

    fun requestEmp() {
        empRequested.set(true)
    }

    fun startLoop() {
        if (runningLoop) return
        runningLoop = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stopLoop() {
        runningLoop = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startLoop()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE && isAttachedToWindow) {
            startLoop()
        } else {
            stopLoop()
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!runningLoop || !isAttachedToWindow || windowVisibility != View.VISIBLE) {
            stopLoop()
            return
        }

        val dt = if (lastFrameNanos == 0L) {
            1f / 120f
        } else {
            ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
        }
        lastFrameNanos = frameTimeNanos

        val dragDelta = pendingDragNormX.getAndSet(0f)
        val input = PlayerInput(
            dragDeltaNormalizedX = dragDelta,
            moveAxis = pendingMoveAxis.get(),
            manualFireHeld = manualFireHeld.get(),
            dashRequested = dashRequested.getAndSet(false),
            dashDirHint = dashDirHint.get(),
            empRequested = empRequested.getAndSet(false)
        )

        engine.step(dt, input)

        val sounds = engine.drainSoundEvents()
        if (sounds.isNotEmpty()) {
            runCatching { onSoundEvents(sounds) }
        }

        val haptics = engine.drainHapticEvents()
        if (haptics.isNotEmpty()) {
            runCatching { onHapticEvents(haptics) }
        }

        val phaseChanged = engine.phase != lastPublishedPhase
        val livesChanged = engine.player.lives != lastPublishedLives
        if (phaseChanged || livesChanged || (frameTimeNanos - lastHudPublishNanos) >= HUD_PUBLISH_INTERVAL_NS) {
            lastHudPublishNanos = frameTimeNanos
            lastPublishedPhase = engine.phase
            lastPublishedLives = engine.player.lives
            onHudSnapshot(engine.snapshotHud())
        }

        invalidate()
        if (runningLoop) {
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        renderer.render(canvas, width, height, engine)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!directTouchDragEnabled) return false
        val arenaW = width.coerceAtLeast(1).toFloat()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                lastTouchX = event.x
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val idx = event.findPointerIndex(activePointerId)
                if (idx >= 0) {
                    val x = event.getX(idx)
                    val dx = x - lastTouchX
                    lastTouchX = x
                    addNormalizedDragDelta(dx / arenaW)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activePointerId = MotionEvent.INVALID_POINTER_ID
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    companion object {
        private const val HUD_PUBLISH_INTERVAL_NS = 33_000_000L // ~30 Hz HUD updates
    }
}
