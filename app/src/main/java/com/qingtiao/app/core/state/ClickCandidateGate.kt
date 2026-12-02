package com.qingtiao.app.core.state

import kotlin.math.abs

internal data class ClickCandidate(
    val keyword: String,
    val x: Float,
    val y: Float,
    val firstSeenAt: Long,
)

/**
 * Prevents automation from tapping on the first frame where a skip label appears.
 * A candidate must remain at a stable position for a short interval before it
 * is considered ready. This avoids tapping during the splash-button entrance
 * animation, when the text is visible but the hit target is not interactive yet.
 *
 * The same gate is shared by accessibility-node and OCR detection so two
 * detection paths cannot bypass the stabilization window.
 */
internal class ClickCandidateGate(
    private val settleMs: Long,
    private val maxDistancePx: Float,
) {
    private var pending: ClickCandidate? = null

    fun onDetected(keyword: String, x: Float, y: Float, now: Long): Boolean {
        val previous = pending
        val sameCandidate = previous != null &&
            previous.keyword == keyword &&
            abs(previous.x - x) <= maxDistancePx &&
            abs(previous.y - y) <= maxDistancePx

        if (!sameCandidate) {
            pending = ClickCandidate(keyword, x, y, now)
            return false
        }

        if (now - previous.firstSeenAt < settleMs) return false

        pending = null
        return true
    }

    fun reset() {
        pending = null
    }
}
