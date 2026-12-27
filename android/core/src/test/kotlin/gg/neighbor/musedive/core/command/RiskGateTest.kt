// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.core.command

import gg.neighbor.musedive.core.command.RiskGate.Decision
import gg.neighbor.musedive.core.command.RiskGate.Risk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RiskGateTest {
    @Test
    fun paymentPackagesCoverPayPayAndIndonesia() {
        val expected = setOf(
            "jp.ne.paypay.android.app", "id.dana", "ovo.id", "com.gojek.app", "com.shopee.id",
            "com.tokopedia.tkpd", "id.co.bri.brimo", "com.bca", "id.bmri.livin",
        )
        assertEquals(expected, RiskGate.paymentPackages.keys)
        expected.forEach { assertTrue(RiskGate.isPaymentPackage(it), it) }
        assertFalse(RiskGate.isPaymentPackage("com.android.chrome"))
        assertFalse(RiskGate.isPaymentPackage("id.dana.other"))
        assertFalse(RiskGate.isPaymentPackage(null))
        assertEquals("id.dana", RiskGate.anyPaymentPackage(setOf("com.android.chrome", "id.dana")))
        assertEquals(null, RiskGate.anyPaymentPackage(setOf("com.android.chrome", null)))
    }

    @Test
    fun classifyTextFindsSecretDestructiveAndPayment() {
        assertEquals(Risk.SECRET, RiskGate.classifyText("Masukkan PIN"))
        assertEquals(Risk.SECRET, RiskGate.classifyText("Kode OTP"))
        assertEquals(Risk.SECRET, RiskGate.classifyText("Kata sandi"))
        assertEquals(Risk.SECRET, RiskGate.classifyText("Password"))
        assertEquals(Risk.SECRET, RiskGate.classifyText("Kode verifikasi"))
        assertEquals(Risk.DESTRUCTIVE, RiskGate.classifyText("Hapus akun"))
        assertEquals(Risk.DESTRUCTIVE, RiskGate.classifyText("Delete account"))
        assertEquals(Risk.PAYMENT, RiskGate.classifyText("Bayar sekarang"))
        assertEquals(Risk.PAYMENT, RiskGate.classifyText("Pembayaran"))
        assertEquals(Risk.PAYMENT, RiskGate.classifyText("Transfer"))
        assertEquals(Risk.PAYMENT, RiskGate.classifyText("Top up"))
        assertEquals(Risk.PAYMENT, RiskGate.classifyText("Checkout"))
        assertEquals(Risk.PAYMENT, RiskGate.classifyText("Pay"))
        assertEquals(Risk.PAYMENT, RiskGate.classifyText("Payment"))
        // Secret wins when a label carries both.
        assertEquals(Risk.SECRET, RiskGate.classifyText("Bayar pakai PIN"))
    }

    @Test
    fun classifyTextIgnoresOrdinaryLabels() {
        assertEquals(Risk.NONE, RiskGate.classifyText("Pindah ke halaman berikut"))
        assertEquals(Risk.NONE, RiskGate.classifyText("Simpan"))
        assertEquals(Risk.NONE, RiskGate.classifyText("Next"))
        assertEquals(Risk.NONE, RiskGate.classifyText(null))
        assertEquals(Risk.NONE, RiskGate.classifyText("  "))
    }

    @Test
    fun paymentAppAndSecretsBlock() {
        val app = RiskGate.assess(activePackage = "id.dana", targetText = "Beranda")
        assertEquals(Decision.BLOCK, app.decision)
        assertEquals(Risk.PAYMENT, app.risk)

        val target = RiskGate.assess(activePackage = "com.example.app", targetText = "Masukkan OTP")
        assertEquals(Decision.BLOCK, target.decision)
        assertEquals(Risk.SECRET, target.risk)

        val screen = RiskGate.assess(
            activePackage = "com.example.app", targetText = "Lanjut",
            screenTexts = listOf("Nama pengguna", "Kata sandi"),
        )
        assertEquals(Decision.BLOCK, screen.decision)

        val field = RiskGate.assess(activePackage = "com.example.app", passwordField = true)
        assertEquals(Decision.BLOCK, field.decision)
        assertEquals(Risk.SECRET, field.risk)
    }

    @Test
    fun paymentAndDestructiveTargetsInOrdinaryAppsNeedConfirmation() {
        val pay = RiskGate.assess(activePackage = "com.example.shop", targetText = "Bayar")
        assertEquals(Decision.CONFIRM, pay.decision)
        assertFalse(pay.allowed)

        val delete = RiskGate.assess(activePackage = "com.example.app", targetText = "Hapus akun")
        assertEquals(Decision.CONFIRM, delete.decision)
        assertFalse(delete.allowed)

        // A payment word elsewhere on screen does not stop an unrelated tap.
        val other = RiskGate.assess(
            activePackage = "com.example.shop", targetText = "Profil",
            screenTexts = listOf("Transfer", "Profil"),
        )
        assertEquals(Decision.ALLOW, other.decision)
        assertTrue(other.allowed)
    }
}
