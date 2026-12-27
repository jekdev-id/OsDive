package gg.neighbor.musedive.agent

import org.junit.Assert.assertEquals
import org.junit.Test

class WakePhraseTest {
    @Test fun divePlusCommandRunsCommand() {
        assertEquals(WakeParse.Command("buka WhatsApp"), WakePhrase.parse("Dive, buka WhatsApp"))
        assertEquals(WakeParse.Command("buka WhatsApp"), WakePhrase.parse("dive buka WhatsApp"))
        assertEquals(WakeParse.Command("nyalakan Wi-Fi"), WakePhrase.parse("Daif nyalakan Wi-Fi"))
        assertEquals(WakeParse.Command("cek baterai"), WakePhrase.parse("daiv, cek baterai"))
    }

    @Test fun diveAloneWaitsForNextUtterance() {
        assertEquals(WakeParse.WakeOnly, WakePhrase.parse("Dive"))
        assertEquals(WakeParse.WakeOnly, WakePhrase.parse("dive."))
        assertEquals(WakeParse.WakeOnly, WakePhrase.parse("  Daif  "))
    }

    @Test fun diveMidSentenceDoesNotTrigger() {
        assertEquals(WakeParse.NotWake, WakePhrase.parse("aku mau dive besok"))
        assertEquals(WakeParse.NotWake, WakePhrase.parse("hai osdive buka WhatsApp"))
        assertEquals(WakeParse.NotWake, WakePhrase.parse("diver itu hebat"))
        assertEquals(WakeParse.NotWake, WakePhrase.parse("buka WhatsApp"))
    }
}
