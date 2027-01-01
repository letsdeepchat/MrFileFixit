package com.mrfilefixit.core.domain.image

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** Image Rotate's Mirror: how mirrors and turns fold into the one turn + one mirror the engine draws. */
class ImageMirrorTest {
    @Test
    fun `mirror after a turn keeps the turn and mirrors`() {
        val plan = requireNotNull(ImagePlan.from(listOf(ImageOp.Rotate(90), ImageOp.Mirror)))
        assertEquals(90, plan.rotation)
        assertTrue(plan.mirror)
    }

    @Test
    fun `two mirrors cancel out`() {
        val plan = requireNotNull(ImagePlan.from(listOf(ImageOp.Rotate(90), ImageOp.Mirror, ImageOp.Mirror)))
        assertEquals(90, plan.rotation)
        assertFalse(plan.mirror)
    }

    @Test
    fun `a plan without mirror is unchanged`() {
        val plan = requireNotNull(ImagePlan.from(listOf(ImageOp.Rotate(180))))
        assertEquals(ImagePlan(180, NormalizedRect.FULL, null, null), plan)
    }

    @Test
    fun `mirror after a crop is out of order`() {
        assertNull(ImagePlan.from(listOf(ImageOp.Crop(NormalizedRect.FULL), ImageOp.Mirror)))
    }

    /** Every sequence of ops must move a point exactly like its folded plan does. */
    @ParameterizedTest
    @ValueSource(ints = [0, 90, 180, 270])
    fun `folded plans move points like the ops they came from`(degrees: Int) {
        val sequences = listOf(
            listOf(ImageOp.Rotate(degrees), ImageOp.Mirror),
            listOf(ImageOp.Mirror, ImageOp.Rotate(degrees)),
            listOf(ImageOp.Rotate(degrees), ImageOp.Rotate(180), ImageOp.Mirror),
            listOf(ImageOp.Rotate(degrees), ImageOp.Rotate(180), ImageOp.Mirror, ImageOp.Mirror),
            listOf(ImageOp.Mirror, ImageOp.Rotate(degrees), ImageOp.Mirror, ImageOp.Rotate(90)),
        )
        val point = 3 to 1
        sequences.forEach { ops ->
            val plan = requireNotNull(ImagePlan.from(ops))
            val expected = ops.fold(point) { p, op -> apply(op, p) }
            val viaPlan = apply(ImageOp.Rotate(plan.rotation), point).let { if (plan.mirror) mirror(it) else it }
            assertEquals(expected, viaPlan, "ops $ops")
        }
    }

    @Test
    fun `flip upside down is a half turn and a mirror`() {
        val point = 3 to 1
        val flipped = mirror(apply(ImageOp.Rotate(180), point))
        assertEquals(3 to -1, flipped)
    }

    @Test
    fun `a crop drawn on the mirrored picture maps back to the other side`() {
        val left = NormalizedRect(0f, 0f, 0.25f, 1f)
        val raw = RectTransforms.displayToRaw(left, exifRotation = 0, flipped = false, userRotation = 0, mirror = true)
        assertEquals(NormalizedRect(0.75f, 0f, 1f, 1f), raw)
    }

    /** Clockwise quarter turn on screen coordinates (y down): (x, y) -> (-y, x). */
    private fun apply(op: ImageOp, p: Pair<Int, Int>): Pair<Int, Int> = when (op) {
        is ImageOp.Rotate -> {
            var q = p
            repeat(RectTransforms.quarterTurns(op.degrees)) { q = -q.second to q.first }
            q
        }
        ImageOp.Mirror -> mirror(p)
        else -> p
    }

    private fun mirror(p: Pair<Int, Int>) = -p.first to p.second
}
