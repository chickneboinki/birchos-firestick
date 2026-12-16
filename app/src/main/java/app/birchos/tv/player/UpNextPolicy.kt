package app.birchos.tv.player

/** Countdown follows playback position, so pauses/buffering cannot run it down. */
class UpNextPolicy {
    var dismissed = false
        private set
    fun dismiss() { dismissed = true }
    fun reset() { dismissed = false }
    fun visible(episode: Boolean, position: Long, duration: Long): Boolean =
        episode && !dismissed && duration >= 180_000L && position >= duration - 90_000L && position <= duration
    fun seconds(position: Long, duration: Long): Long = ((duration - position).coerceAtLeast(0) + 999L) / 1000L
    fun advance(hasNext: Boolean, enabled: Boolean, position: Long, duration: Long): Boolean =
        hasNext && enabled && visible(true, position, duration) && seconds(position, duration) == 0L
    companion object {
        fun usable(key: String?, expected: String, ageMs: Long): Boolean = key == expected && ageMs in 0..120_000L
        fun introVisible(episode: Boolean, skipped: Boolean, position: Long, duration: Long, target: Long): Boolean =
            episode && !skipped && target > 0 && position < minOf(target, 90_000L) && duration > target * 3
    }
}
