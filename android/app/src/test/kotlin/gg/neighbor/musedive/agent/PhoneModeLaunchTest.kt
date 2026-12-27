package gg.neighbor.musedive.agent

import gg.neighbor.musedive.agent.PhoneModeLaunch.Inputs
import gg.neighbor.musedive.agent.PhoneModeLaunch.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneModeLaunchTest {

    @Test fun allGrantedStartsCursorPanelAndWakeWithoutAsking() {
        val inputs = Inputs(
            overlayGranted = true, micGranted = true,
            notificationsGranted = true, providerReady = true,
        )
        assertEquals(
            listOf(Step.START_CURSOR_WITH_PANEL, Step.START_WAKE),
            PhoneModeLaunch.plan(inputs),
        )
        assertTrue(PhoneModeLaunch.statusLines(inputs).isEmpty())
        assertTrue(PhoneModeLaunch.readyLine(inputs)!!.contains("Dive"))
    }

    @Test fun missingPermissionsAskedInOrderOverlayThenMic() {
        val inputs = Inputs(
            overlayGranted = false, micGranted = false,
            notificationsGranted = false, providerReady = true,
        )
        assertEquals(
            listOf(Step.ASK_OVERLAY, Step.ASK_MIC_AND_NOTIFICATIONS),
            PhoneModeLaunch.plan(inputs),
        )
    }

    @Test fun overlayRefusedStillStartsWake() {
        val inputs = Inputs(
            overlayGranted = false, micGranted = true,
            notificationsGranted = true, providerReady = true,
        )
        assertEquals(listOf(Step.ASK_OVERLAY, Step.START_WAKE), PhoneModeLaunch.plan(inputs))
        assertTrue(PhoneModeLaunch.statusLines(inputs).any { it.contains("kursor dan panel") })
        assertNull(PhoneModeLaunch.readyLine(inputs))
    }

    @Test fun micRefusedStillStartsCursorPanel() {
        val inputs = Inputs(
            overlayGranted = true, micGranted = false,
            notificationsGranted = true, providerReady = true,
        )
        assertEquals(
            listOf(Step.ASK_MIC_AND_NOTIFICATIONS, Step.START_CURSOR_WITH_PANEL),
            PhoneModeLaunch.plan(inputs),
        )
        assertTrue(PhoneModeLaunch.statusLines(inputs).any { it.contains("Kursor dan panel tetap tampil") })
    }

    @Test fun providerNotReadyWarnsButDoesNotBlockLaunch() {
        val inputs = Inputs(
            overlayGranted = true, micGranted = true,
            notificationsGranted = true, providerReady = false,
        )
        assertEquals(
            listOf(Step.START_CURSOR_WITH_PANEL, Step.START_WAKE),
            PhoneModeLaunch.plan(inputs),
        )
        assertTrue(PhoneModeLaunch.statusLines(inputs).any { it.contains("API key provider belum diisi") })
    }
}
