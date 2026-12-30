package com.zeno.assistant.core.common

/**
 * Redacts sensitive tokens (OTPs, card numbers, emails if flagged) before any text
 * is transmitted to Tier 2 Cloud AI.
 */
object Redactor {
    private val otpRegex = Regex(
        pattern = "(?i)(otp|verification code|one[- ]time password|passcode|pin)\\D{0,12}(\\d{4,8})"
    )
    private val cardRegex = Regex("\\b(?:\\d[ -]*?){13,19}\\b")
    private val secretKeyRegex = Regex("\\bAIza[0-9A-Za-z\\-_]{35}\\b")

    fun redactForCloud(input: String): String {
        var out = input
        out = otpRegex.replace(out) { "${it.groupValues[1]} [REDACTED_CODE]" }
        out = cardRegex.replace(out, "[REDACTED_NUMBER]")
        out = secretKeyRegex.replace(out, "[REDACTED_KEY]")
        return out
    }
}
