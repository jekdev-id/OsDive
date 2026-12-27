// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.core.command

/**
 * OsDive's safety gate in front of every phone action (MVP A of the Marley review).
 *
 * Pure logic, no Android imports, so it unit-tests on the JVM. The rules:
 * - A payment app on screen, or a secret (PIN/OTP/password/verification code) as the target or
 *   anywhere on the screen, is [Decision.BLOCK]: the action never runs, the owner does it by hand.
 * - A payment or destructive target in an ordinary app is [Decision.CONFIRM]: the action does not
 *   run either; it waits for the owner to confirm manually. There is deliberately no
 *   agent-supplied "confirmed" flag to bypass this.
 * - Everything else is [Decision.ALLOW].
 */
object RiskGate {
    enum class Risk { NONE, PAYMENT, SECRET, DESTRUCTIVE }

    enum class Decision { ALLOW, CONFIRM, BLOCK }

    data class Verdict(val risk: Risk, val decision: Decision, val reason: String) {
        val allowed: Boolean get() = decision == Decision.ALLOW
    }

    /**
     * Apps OsDive must never act inside. Opening one, or any action while one is visible, is
     * blocked; leaving (Back/Home/opening another app) stays allowed.
     */
    val paymentPackages: Map<String, String> = mapOf(
        "jp.ne.paypay.android.app" to "PayPay",
        "id.dana" to "DANA",
        "ovo.id" to "OVO",
        "com.gojek.app" to "Gojek / GoPay",
        "com.shopee.id" to "Shopee / ShopeePay",
        "com.tokopedia.tkpd" to "Tokopedia",
        "id.co.bri.brimo" to "BRImo (BRI)",
        "com.bca" to "BCA mobile",
        "id.bmri.livin" to "Livin' by Mandiri",
    )

    fun isPaymentPackage(packageName: String?): Boolean = packageName != null && packageName in paymentPackages

    fun anyPaymentPackage(packages: Collection<String?>): String? =
        packages.firstOrNull { isPaymentPackage(it) }

    // Word boundaries keep "pin" out of "pindah" and "pay" out of "PayPay"-style labels;
    // "payment"/"pembayaran" are listed on their own.
    private val secretWords = Regex(
        """\b(pin|otp|password|kata sandi|kode verifikasi|verification code)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val destructiveWords = Regex(
        """\b(hapus akun|delete account)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val paymentWords = Regex(
        """\b(bayar|pembayaran|transfer|top[ -]?up|checkout|pay|payment)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** Classifies one piece of target/screen text. Secret wins over destructive wins over payment. */
    fun classifyText(text: String?): Risk = when {
        text.isNullOrBlank() -> Risk.NONE
        secretWords.containsMatchIn(text) -> Risk.SECRET
        destructiveWords.containsMatchIn(text) -> Risk.DESTRUCTIVE
        paymentWords.containsMatchIn(text) -> Risk.PAYMENT
        else -> Risk.NONE
    }

    /**
     * The verdict for one action. [activePackage] is the app in front (or any visible package the
     * caller checked), [targetText] the label being tapped/typed into when known, [screenTexts]
     * the other texts on screen, [passwordField] whether the focused field is a password field.
     */
    fun assess(
        activePackage: String? = null,
        targetText: String? = null,
        screenTexts: Collection<String> = emptyList(),
        passwordField: Boolean = false,
    ): Verdict {
        if (isPaymentPackage(activePackage)) {
            return Verdict(
                Risk.PAYMENT, Decision.BLOCK,
                "blocked by RiskGate: ${paymentPackages[activePackage]} is a payment app; " +
                    "OsDive does not act inside payment apps, do this manually",
            )
        }
        if (passwordField || classifyText(targetText) == Risk.SECRET ||
            screenTexts.any { classifyText(it) == Risk.SECRET }
        ) {
            return Verdict(
                Risk.SECRET, Decision.BLOCK,
                "blocked by RiskGate: PIN/OTP/password/verification code on screen; " +
                    "OsDive never enters secrets, do this manually",
            )
        }
        return when (classifyText(targetText)) {
            Risk.DESTRUCTIVE -> Verdict(
                Risk.DESTRUCTIVE, Decision.CONFIRM,
                "confirmation required by RiskGate: destructive action (${targetText?.trim()}); " +
                    "not executed, ask the owner to confirm or do it manually",
            )
            Risk.PAYMENT -> Verdict(
                Risk.PAYMENT, Decision.CONFIRM,
                "confirmation required by RiskGate: payment action (${targetText?.trim()}); " +
                    "not executed, ask the owner to confirm or do it manually",
            )
            else -> Verdict(Risk.NONE, Decision.ALLOW, "ok")
        }
    }
}
