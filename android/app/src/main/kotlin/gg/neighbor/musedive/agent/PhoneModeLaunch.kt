package gg.neighbor.musedive.agent

/**
 * Pure one-tap launch plan for Mode HP Saja, free of Android types so it is
 * unit-testable: tapping "Mode HP Saja — tanpa laptop" on Home turns the
 * always-on cursor, Panggil "Dive", and the floating Q&A panel on together.
 * Missing permissions are asked in order (overlay, then microphone +
 * notifications) and a refusal never blocks the parts that can still run.
 */
object PhoneModeLaunch {

    data class Inputs(
        val overlayGranted: Boolean,
        val micGranted: Boolean,
        /** True when granted, or when this Android version needs no permission. */
        val notificationsGranted: Boolean,
        val providerReady: Boolean,
    )

    enum class Step {
        ASK_OVERLAY,
        ASK_MIC_AND_NOTIFICATIONS,
        START_CURSOR_WITH_PANEL,
        START_WAKE,
    }

    /** Ordered steps for the current permission state. */
    fun plan(inputs: Inputs): List<Step> = buildList {
        if (!inputs.overlayGranted) add(Step.ASK_OVERLAY)
        if (!inputs.micGranted || !inputs.notificationsGranted) {
            add(Step.ASK_MIC_AND_NOTIFICATIONS)
        }
        if (inputs.overlayGranted) add(Step.START_CURSOR_WITH_PANEL)
        if (inputs.micGranted) add(Step.START_WAKE)
    }

    /**
     * Honest Indonesian status lines after the permission round, naming what
     * is on and what a refusal turned off. Empty when everything is ready.
     */
    fun statusLines(inputs: Inputs): List<String> = buildList {
        if (!inputs.overlayGranted) {
            add(
                "Izin tampil di atas aplikasi lain ditolak, jadi kursor dan panel " +
                    "tidak bisa muncul. Panggil \"Dive\" tetap bisa jalan. Izinkan " +
                    "lewat tombol nyalakan lagi di layar ini bila mau kursornya.",
            )
        }
        if (!inputs.micGranted) {
            add(
                "Izin mikrofon ditolak, jadi Panggil \"Dive\" dan tombol Mic mati. " +
                    "Kursor dan panel tetap tampil, ketik saja perintahnya.",
            )
        }
        if (!inputs.notificationsGranted) {
            add(
                "Izin notifikasi ditolak: notifikasi kursor/mendengarkan panggilan " +
                    "mungkin tidak tampil. Matikan lewat toggle di layar ini.",
            )
        }
        if (!inputs.providerReady) {
            add(
                "API key provider belum diisi. Panel tetap muncul, tapi Tanya dan " +
                    "Jalankan belum bisa bekerja sampai key diisi di Provider AI.",
            )
        }
    }

    /** One-line ready message when cursor, panel, and voice all came up. */
    fun readyLine(inputs: Inputs): String? =
        if (inputs.overlayGranted && inputs.micGranted) {
            "Siap. Kursor tampil, panel terbuka, Panggil \"Dive\" nyala. " +
                "Langsung ucapkan \"Dive\" lalu pertanyaan atau perintahmu, " +
                "atau ketik di panel."
        } else {
            null
        }
}
