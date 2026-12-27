package gg.neighbor.musedive.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceIntentTest {
    @Test fun questionsAnswerWithoutMovingPhone() {
        assertEquals(VoiceIntent.Question("apa itu inflasi"), VoiceIntentClassifier.classify("apa itu inflasi"))
        assertEquals(VoiceIntent.Question("siapa presiden pertama Indonesia"), VoiceIntentClassifier.classify("siapa presiden pertama Indonesia"))
        assertEquals(VoiceIntent.Question("jelaskan fotosintesis"), VoiceIntentClassifier.classify("jelaskan fotosintesis"))
        assertEquals(VoiceIntent.Question("buatkan teks ucapan ulang tahun"), VoiceIntentClassifier.classify("buatkan teks ucapan ulang tahun"))
        assertEquals(VoiceIntent.Question("di mana letak Monas"), VoiceIntentClassifier.classify("di mana letak Monas"))
        assertEquals(VoiceIntent.Question("besok hujan tidak?"), VoiceIntentClassifier.classify("besok hujan tidak?"))
    }

    @Test fun actionVerbsRunPhone() {
        assertEquals(VoiceIntent.Action("buka WhatsApp"), VoiceIntentClassifier.classify("buka WhatsApp"))
        assertEquals(VoiceIntent.Action("nyalakan Wi-Fi"), VoiceIntentClassifier.classify("nyalakan Wi-Fi"))
        assertEquals(VoiceIntent.Action("ketik halo di kolom itu"), VoiceIntentClassifier.classify("ketik halo di kolom itu"))
        assertEquals(VoiceIntent.Action("cari di WhatsApp chat Budi"), VoiceIntentClassifier.classify("cari di WhatsApp chat Budi"))
        assertEquals(VoiceIntent.Action("geser ke bawah"), VoiceIntentClassifier.classify("geser ke bawah"))
        assertEquals(VoiceIntent.Action("kembali"), VoiceIntentClassifier.classify("kembali"))
    }

    @Test fun stopStops() {
        assertEquals(VoiceIntent.Stop, VoiceIntentClassifier.classify("berhenti"))
        assertEquals(VoiceIntent.Stop, VoiceIntentClassifier.classify("berhenti bicara"))
        assertEquals(VoiceIntent.Stop, VoiceIntentClassifier.classify("stop"))
    }

    @Test fun unclearAsksBackInsteadOfGuessing() {
        assertEquals(VoiceIntent.Ambiguous("WhatsApp Budi"), VoiceIntentClassifier.classify("WhatsApp Budi"))
        assertEquals(VoiceIntent.Ambiguous("baterai"), VoiceIntentClassifier.classify("baterai"))
    }

    @Test fun clarificationAnswers() {
        assertEquals(true, VoiceIntentClassifier.clarificationAnswer("pertanyaan"))
        assertEquals(true, VoiceIntentClassifier.clarificationAnswer("itu pertanyaan"))
        assertEquals(false, VoiceIntentClassifier.clarificationAnswer("perintah"))
        assertEquals(false, VoiceIntentClassifier.clarificationAnswer("jalankan saja"))
        assertNull(VoiceIntentClassifier.clarificationAnswer("terserah"))
    }
}
