package cz.radekvlk.voidvanguard.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameInputStateTest {

    @Test
    fun `drag deltas accumulate and reset per frame while ignoring non-finite inputs`() {
        val state = GameInputState()
        state.addNormalizedDragDelta(0.15f)
        state.addNormalizedDragDelta(-0.05f)
        state.addNormalizedDragDelta(Float.NaN)
        state.addNormalizedDragDelta(Float.POSITIVE_INFINITY)
        state.addNormalizedDragDelta(Float.NEGATIVE_INFINITY)

        val first = state.consumeForFrame()
        assertEquals(0.10f, first.dragDeltaNormalizedX, 0.0001f)

        val second = state.consumeForFrame()
        assertEquals(0f, second.dragDeltaNormalizedX, 0.0001f)
    }

    @Test
    fun `dash and emp requests are one-shot and cleared by consume and reset`() {
        val state = GameInputState()
        state.requestDash(-1f)
        state.requestEmp()
        state.setManualFireHeld(true)
        state.setMoveAxis(2.5f)

        val frame1 = state.consumeForFrame()
        assertTrue(frame1.dashRequested)
        assertEquals(-1f, frame1.dashDirHint, 0.0001f)
        assertTrue(frame1.empRequested)
        assertTrue(frame1.manualFireHeld)
        assertEquals(1f, frame1.moveAxis, 0.0001f)

        val frame2 = state.consumeForFrame()
        assertFalse(frame2.dashRequested)
        assertFalse(frame2.empRequested)
        assertTrue(frame2.manualFireHeld)

        state.requestDash(1f)
        state.requestEmp()
        state.addNormalizedDragDelta(0.25f)
        state.reset()
        val afterReset = state.consumeForFrame()
        assertFalse(afterReset.dashRequested)
        assertFalse(afterReset.empRequested)
        assertFalse(afterReset.manualFireHeld)
        assertEquals(0f, afterReset.dragDeltaNormalizedX, 0.0001f)
        assertEquals(0f, afterReset.moveAxis, 0.0001f)
    }
}
