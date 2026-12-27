package gg.neighbor.musedive

import android.app.NotificationManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import gg.neighbor.musedive.a11y.PaymentStop
import gg.neighbor.musedive.cue.Notifications
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PaymentStopTest {
    private val payPay = "jp.ne.paypay.android.app"
    private val window = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED

    @Test fun onlyPayPayWindowTriggersStop() {
        assertTrue(PaymentStop.matches(window, StringBuilder(payPay)))
        assertFalse(PaymentStop.matches(window, null))
        assertFalse(PaymentStop.matches(window, "$payPay.other"))
        assertFalse(PaymentStop.matches(window, "com.android.settings"))
        assertFalse(PaymentStop.matches(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, payPay))
    }

    @Test fun indonesianPaymentAndBankingWindowsTriggerStop() {
        val packages = listOf(
            "id.dana", // DANA
            "ovo.id", // OVO
            "com.gojek.app", // Gojek / GoPay
            "com.shopee.id", // Shopee / ShopeePay
            "com.tokopedia.tkpd", // Tokopedia
            "id.co.bri.brimo", // BRImo
            "com.bca", // BCA mobile
            "id.bmri.livin", // Livin' by Mandiri
        )
        packages.forEach { assertTrue(PaymentStop.matches(window, it), it) }
        assertFalse(PaymentStop.matches(window, "id.dana.other"))
        assertFalse(PaymentStop.matches(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, "id.dana"))
    }

    @Test fun reminderOpensAccessibilitySettingsAndClearsOnReconnect() {
        val app = RuntimeEnvironment.getApplication()
        Notifications.createChannels(app)
        val manager = shadowOf(app.getSystemService(NotificationManager::class.java))
        PaymentStop.remind(app)
        val reminder = manager.getNotification(PaymentStop.ID)
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(reminder.contentIntent).savedIntent.action)
        PaymentStop.dismiss(app)
        assertNull(manager.getNotification(PaymentStop.ID))
    }
}
