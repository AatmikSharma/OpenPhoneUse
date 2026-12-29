package com.phoneuse.agent

import java.util.Locale

/**
 * Blocks passwords, OTPs, CVVs, PINs, API keys, and payment card numbers from ever being
 * persisted in Long-Term Memory (F4) or recorded in Teach Mode (F2).
 */
object SensitiveDataFilter {
    private val SECRET_KEYWORDS = listOf(
        "password", "passwd", "passcode", "pin code", "upi pin", "atm pin", "mpin",
        "otp", "one time password", "verification code", "2fa code", "cvv", "cvc",
        "card number", "credit card", "debit card", "expiry", "secret key", "api key",
        "private key", "seed phrase", "recovery phrase",
    )

    private val API_KEY_REGEX = Regex("\\b(sk-[A-Za-z0-9_\\-]{16,}|AIza[0-9A-Za-z\\-_]{25,}|ghp_[A-Za-z0-9]{20,}|gho_[A-Za-z0-9]{20,})\\b")
    private val OTP_REGEX = Regex("\\b(?:otp|code|pin)\\s*(?:is|:|=|-)?\\s*\\d{4,8}\\b", RegexOption.IGNORE_CASE)
    private val CARD_CANDIDATE_REGEX = Regex("(?:\\d[\\s\\-]?){13,19}")

    private val RISKY_ACTION_KEYWORDS = listOf(
        "pay", "payment", "checkout", "place order", "buy now", "transfer", "upi",
        "send", "submit message", "post", "publish", "tweet", "email",
        "delete", "remove", "erase", "uninstall", "factory reset", "wipe",
        "password", "permission", "security", "lock screen", "biometric", "admin",
    )

    /** Returns a human-readable rejection reason if [text] contains sensitive secrets, or null if safe. */
    fun rejectionReason(text: String): String? {
        val clean = text.trim()
        if (clean.isEmpty()) return null
        val lower = clean.lowercase(Locale.US)
        if (API_KEY_REGEX.containsMatchIn(clean)) return "Blocked: looks like an API key or access token."
        if (OTP_REGEX.containsMatchIn(clean)) return "Blocked: looks like an OTP or PIN."
        if (containsLuhnCardNumber(clean)) return "Blocked: looks like a payment card number."
        for (kw in SECRET_KEYWORDS) {
            if (kw in lower) return "Blocked: sensitive field ($kw) is never stored or recorded."
        }
        return null
    }

    fun isSafeToStore(text: String): Boolean = rejectionReason(text) == null

    /** True if a UI element label/hint represents a password, OTP, or payment field (F2 exclusion). */
    fun isSensitiveUiField(labelOrHint: String?): Boolean {
        if (labelOrHint.isNullOrBlank()) return false
        val l = labelOrHint.lowercase(Locale.US)
        return SECRET_KEYWORDS.any { it in l } ||
            l.contains("card") && (l.contains("num") || l.contains("cvv") || l.contains("exp")) ||
            l.contains("pin") && (l.contains("upi") || l.contains("enter") || l.contains("bank"))
    }

    /** True if a replayed/taught step target implies payments, sending, deleting, or security (Hard Rule 4). */
    fun isRiskyActionText(text: String): Boolean {
        val l = text.lowercase(Locale.US)
        return RISKY_ACTION_KEYWORDS.any { it in l }
    }

    internal fun containsLuhnCardNumber(text: String): Boolean {
        for (m in CARD_CANDIDATE_REGEX.findAll(text)) {
            val digits = m.value.filter(Char::isDigit)
            if (digits.length in 13..19 && passesLuhn(digits)) return true
        }
        return false
    }

    internal fun passesLuhn(digits: String): Boolean {
        var sum = 0
        var dbl = false
        for (i in digits.length - 1 downTo 0) {
            var d = digits[i] - '0'
            if (dbl) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            dbl = !dbl
        }
        return sum % 10 == 0
    }
}
