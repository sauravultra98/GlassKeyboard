package com.glasskeyboard.app.engine

/** Finds a one-time code in copied text, like Gboard: "Your OTP is 482913, valid for 10 minutes" -> 482913. */
object Otp {
    private val WORDS = Regex("(?i)(code|otp|pin\\b|passcode|password|verif|one[- ]?time|log ?in|sign[- ]?in|2fa|token|security|कोड|ओटीपी)")
    // 4 to 8 digits, or 123 456 / 123-456; not part of an amount (5,000 or 12.50), a date (12/05) a longer number, or a masked account (XX1234)
    private val CODE = Regex("(?<![\\d.,/:\\p{L}])(\\d{3}[ -]\\d{3}|\\d{4,8})(?![\\d]|[.,/:]\\d)")
    private val ALONE = Regex("\\d{3,4}[ -]?\\d{3,4}|\\d{4,8}")

    fun find(text: String): String? {
        val s = text.trim()
        if (s.length <= 9 && ALONE.matches(s)) return s.filter(Char::isDigit)
        if (s.length > 500) return null
        val words = WORDS.findAll(s).map { it.range.first }.toList()
        if (words.isEmpty()) return null
        // The number nearest to the word "code" (or the like): an amount elsewhere in the message is not taken
        return CODE.findAll(s).minByOrNull { m -> words.minOf { kotlin.math.abs(it - m.range.first) } }?.value?.filter(Char::isDigit)
    }
}
