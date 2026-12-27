package gg.neighbor.musedive.agent

import gg.neighbor.musedive.core.command.ScreenItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Pure logic, no Android framework needed.
class TapPickTest {
    private fun item(
        text: String,
        top: Double,
        clickable: Boolean = false,
        checkable: Boolean = false,
        checked: Boolean = false,
        editable: Boolean = false,
    ) = ScreenItem(
        text = text, left = 0.0, top = top, right = 100.0, bottom = top + 40.0,
        clickable = clickable, checkable = checkable, checked = checked, editable = editable,
    )

    @Test fun switchBeatsSameTextTitle() {
        val title = item("Wi-Fi", top = 0.0)
        val switch = item("Wi-Fi", top = 100.0, clickable = true, checkable = true)
        assertEquals(switch, TapPick.pick(listOf(title, switch), "Wi-Fi"))
        assertEquals(title, TapPick.pick(listOf(title), "Wi-Fi"))
    }

    @Test fun containsActionableBeatsExactPlain() {
        // Exact plain text still beats a longer actionable row containing it:
        // exact tiers come before contains tiers.
        val plain = item("Baterai", top = 0.0)
        val row = item("Baterai dan performa", top = 100.0, clickable = true)
        assertEquals(plain, TapPick.pick(listOf(row, plain), "Baterai"))
        assertEquals(row, TapPick.pick(listOf(row), "Baterai"))
        assertNull(TapPick.pick(listOf(plain), "Bluetooth"))
    }

    @Test fun promptLinesKeepSwitchAndMarkKinds() {
        val lines = TapPick.promptLines(
            listOf(
                item("Wi-Fi", top = 0.0),
                item("Wi-Fi", top = 100.0, clickable = true, checkable = true, checked = false),
                item("Cari", top = 200.0, editable = true),
                item("Kirim", top = 300.0, clickable = true),
                item("Judul", top = 400.0),
            ),
            max = 120,
        )
        assertEquals(
            listOf("Wi-Fi [saklar: mati]", "Cari [kolom]", "Kirim [tombol]", "Judul"),
            lines,
        )
    }

    @Test fun repeatGuardStopsSecondIdenticalTapOnUnchangedScreen() {
        val guard = RepeatTapGuard()
        guard.recordTap("Wi-Fi", signatureBefore = 42)
        val note = guard.observe(42)
        assertTrue(note!!.contains("tidak berubah"))
        assertTrue(guard.shouldStop("wi-fi"))
        assertTrue(!guard.shouldStop("Bluetooth"))
        // Note is reported once, not every step.
        assertNull(guard.observe(42))
    }

    @Test fun repeatGuardClearsWhenScreenChanges() {
        val guard = RepeatTapGuard()
        guard.recordTap("Wi-Fi", signatureBefore = 42)
        assertNull(guard.observe(43))
        assertTrue(!guard.shouldStop("Wi-Fi"))
    }
}
