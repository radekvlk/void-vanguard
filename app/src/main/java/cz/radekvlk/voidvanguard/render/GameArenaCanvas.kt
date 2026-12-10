package cz.radekvlk.voidvanguard.render

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.nativeCanvas
import cz.radekvlk.voidvanguard.engine.GameEngine
import cz.radekvlk.voidvanguard.engine.PlayerInput

/**
 * Pure Main-Thread input accumulator for CockpitGameScreen -> GameEngine.
 * Uses plain fields with zero CAS loops or boxing, consumed once per frame.
 */
class GameInputState {
    private var pendingDragNormX: Float = 0f
    private var moveAxis: Float = 0f
    private var manualFireHeld: Boolean = false
    private var dashRequested: Boolean = false
    private var dashDirHint: Float = 0f
    private var empRequested: Boolean = false

    fun addNormalizedDragDelta(deltaNormX: Float) {
        if (deltaNormX.isFinite()) {
            pendingDragNormX += deltaNormX
        }
    }

    fun setMoveAxis(axis: Float) {
        if (axis.isFinite()) {
            moveAxis = axis.coerceIn(-1f, 1f)
        }
    }

    fun setManualFireHeld(held: Boolean) {
        manualFireHeld = held
    }

    fun requestDash(directionHint: Float = 0f) {
        if (directionHint.isFinite()) {
            dashDirHint = directionHint
        }
        dashRequested = true
    }

    fun requestEmp() {
        empRequested = true
    }

    fun consumeForFrame(): PlayerInput {
        val drag = if (pendingDragNormX.isFinite()) pendingDragNormX else 0f
        pendingDragNormX = 0f
        val dash = dashRequested
        dashRequested = false
        val emp = empRequested
        empRequested = false
        return PlayerInput(
            dragDeltaNormalizedX = drag,
            moveAxis = moveAxis,
            manualFireHeld = manualFireHeld,
            dashRequested = dash,
            dashDirHint = dashDirHint,
            empRequested = emp
        )
    }

    fun reset() {
        pendingDragNormX = 0f
        moveAxis = 0f
        manualFireHeld = false
        dashRequested = false
        dashDirHint = 0f
        empRequested = false
    }
}

/**
 * Native Jetpack Compose Canvas driven exclusively by [frameTickProvider] in the draw phase,
 * eliminating AndroidView / ViewRootImpl invalidation interop stalls without triggering recompositions.
 */
@Composable
fun GameArenaCanvas(
    renderer: GameRenderer,
    engine: GameEngine,
    frameTickProvider: () -> Long,
    modifier: Modifier = Modifier,
    onRenderStage: ((String) -> Unit)? = null
) {
    Canvas(modifier = modifier.clipToBounds()) {
        frameTickProvider()
        val w = size.width.toInt()
        val h = size.height.toInt()
        if (w > 0 && h > 0) {
            onRenderStage?.invoke("RENDER_START")
            renderer.render(drawContext.canvas.nativeCanvas, w, h, engine)
            onRenderStage?.invoke("RENDER_END")
        }
    }
}
