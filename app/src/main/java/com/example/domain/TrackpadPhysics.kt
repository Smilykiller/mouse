package com.example.domain

import kotlin.math.abs

/**
 * Pure Kotlin trackpad motion & inertial scroll mathematics.
 * Kept framework-free for deterministic multi-level unit testing.
 */
class TrackpadPhysics {
    private var moveAccX = 0f
    private var moveAccY = 0f
    private var scrollAcc = 0f

    /** Accumulates fractional pointer motion and emits whole desktop pixel deltas. */
    fun accumulateMove(rawDx: Float, rawDy: Float, sensitivity: Float): Pair<Int, Int>? {
        val speedSq = rawDx * rawDx + rawDy * rawDy
        val factor = if (speedSq > 150f) sensitivity * 1.25f else sensitivity
        moveAccX += rawDx * factor
        moveAccY += rawDy * factor

        val intDx = moveAccX.toInt()
        val intDy = moveAccY.toInt()
        if (intDx == 0 && intDy == 0) return null

        moveAccX -= intDx
        moveAccY -= intDy
        return intDx to intDy
    }

    /** Accumulates vertical scroll delta into discrete wheel notches. */
    fun accumulateScroll(rawDy: Float, scrollSensitivity: Float, invertScroll: Boolean): Int {
        val sign = if (invertScroll) -1f else 1f
        scrollAcc += rawDy * scrollSensitivity * sign * 0.05f
        val steps = scrollAcc.toInt()
        if (steps != 0) {
            scrollAcc -= steps
        }
        return steps
    }

    /** Resets sub-pixel accumulators when a gesture ends or switches target. */
    fun reset() {
        moveAccX = 0f
        moveAccY = 0f
        scrollAcc = 0f
    }

    companion object {
        /**
         * Decays release velocity for smooth inertial momentum scrolling.
         * Returns `Pair(pixelStepDy, nextVelocityPxPerSec)`.
         */
        fun decayInertialStep(
            velocityPxPerSec: Float,
            frameSeconds: Float = 0.016f,
            dampingPerFrame: Float = 0.86f
        ): Pair<Float, Float> {
            if (abs(velocityPxPerSec) < 35f) return 0f to 0f
            val dy = velocityPxPerSec * frameSeconds
            val nextVelocity = velocityPxPerSec * dampingPerFrame
            return dy to nextVelocity
        }
    }
}
