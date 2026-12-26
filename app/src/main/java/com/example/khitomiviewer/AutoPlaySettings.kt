package com.example.khitomiviewer

// Store whole tenths so repeated steps and playback delays are exact.
internal data class AutoPlaySettings(val tenths: Int = 100, val loop: Boolean = false) {
    init {
        require(tenths in range)
    }

    val delayMillis get() = tenths * 100L
    val secondsText get() = if (tenths % 10 == 0) (tenths / 10).toString()
        else "${tenths / 10}.${tenths % 10}"

    companion object {
        val range = 10..300
        private val secondsPattern = Regex("[0-9]{1,2}([.,][0-9]?)?")

        fun parseTenths(text: String): Int? {
            if (!secondsPattern.matches(text)) return null
            val seconds = text.replace(',', '.')
            val whole = seconds.substringBefore('.').toInt()
            val fraction = seconds.substringAfter('.', "").firstOrNull()?.digitToInt() ?: 0
            return (whole * 10 + fraction).takeIf { it in range }
        }

        fun fromStored(tenths: Int?, legacySeconds: Int?, loop: Boolean): AutoPlaySettings {
            val value = tenths ?: ((legacySeconds ?: 10).coerceIn(1, 30) * 10)
            return AutoPlaySettings(value.coerceIn(range), loop)
        }
    }
}
