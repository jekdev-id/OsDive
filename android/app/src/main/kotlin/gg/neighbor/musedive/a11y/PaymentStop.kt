package gg.neighbor.musedive.a11y

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import gg.neighbor.musedive.R
import gg.neighbor.musedive.core.command.RiskGate
import gg.neighbor.musedive.cue.Notifications
import gg.neighbor.musedive.ui.SettingsLinks

/**
 * When a payment app's window appears, OsDive stops itself (see PilotAccessibilityService).
 * The package list lives in [RiskGate.paymentPackages] so the accessibility stop and the
 * command gate can never drift apart: PayPay plus the Indonesian payment/banking apps
 * (DANA, OVO, Gojek/GoPay, Shopee/ShopeePay, Tokopedia, BRImo, BCA mobile, Livin' Mandiri).
 */
internal object PaymentStop {
    const val ID = 4

    fun matches(type: Int, name: CharSequence?) =
        type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && RiskGate.isPaymentPackage(name?.toString())

    fun remind(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        val settings = PendingIntent.getActivity(context, ID, SettingsLinks.accessibility(), PendingIntent.FLAG_IMMUTABLE)
        val body = context.getString(R.string.payment_stop_body)
        manager.notify(ID, Notification.Builder(context, Notifications.CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_talk)
            .setContentTitle(context.getString(R.string.payment_stop_title))
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(settings)
            .setOnlyAlertOnce(true)
            .build())
    }

    fun dismiss(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID)
}
