package com.wdtt.client.ui

/**
 * A jump over several tabs, as the screens show it: only the screen left ([from]) and the
 * screen chosen ([to]) slide, side by side as neighbours would, the screens in between are
 * not shown. The strip is held on [from] and the two are shifted, by how far the droplet
 * has travelled from where it was at the start of the jump ([start]) to [to].
 */
internal data class TabJump(val from: Int, val to: Int, val start: Float) {
    private val dir = if (to > from) 1f else -1f

    /** 0 at the start, 1 when the droplet lands on [to]. */
    fun progress(droplet: Float): Float {
        val span = to - start
        if (kotlin.math.abs(span) < 1e-3f) return 1f
        return ((droplet - start) / span).coerceIn(0f, 1f)
    }

    /**
     * How far [page] is moved from its place in the strip, in screen widths; 0 for the
     * pages that are not part of the jump (they stay out of view where they are).
     */
    fun shift(page: Int, droplet: Float): Float {
        val f = progress(droplet)
        return when (page) {
            from -> -dir * f
            // From its own place, [to] − [from] screens away, to right beside [from].
            to -> dir * (1f - f) - (to - from)
            else -> 0f
        }
    }

    companion object {
        /**
         * The jump to [target] the screens make when the droplet, at [droplet], is sent
         * there. [held] is the jump under way, if any: a new target is reached from the
         * screen that shows most now. Null: the screens go to [target] at once (it is the
         * same screen, or not made yet: only [kept] screens each side of the one shown are).
         */
        fun toward(target: Int, droplet: Float, held: TabJump?, kept: Int): TabJump? {
            val from = when {
                held == null -> kotlin.math.round(droplet).toInt()
                held.progress(droplet) < 0.5f -> held.from
                else -> held.to
            }
            if (from == target || kotlin.math.abs(target - from) > kept) return null
            return TabJump(from, target, droplet)
        }
    }
}
