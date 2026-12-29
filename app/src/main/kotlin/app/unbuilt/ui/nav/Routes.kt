package app.unbuilt.ui.nav

import kotlinx.serialization.Serializable

/** Type-safe navigation destinations. */
object Routes {
    @Serializable data object Workspace
    @Serializable data class Capture(val measuredEnvelope: String? = null)
    @Serializable data class Analyze(val imagePath: String, val hint: String? = null, val envelope: String? = null, val replaceId: String? = null)
    @Serializable data class Project(val id: String, val tab: Int = 0)
    @Serializable data class Remix(val id: String)
    @Serializable data class Ar(val id: String? = null, val measureOnly: Boolean = false)
    @Serializable data object Settings
    @Serializable data object Account
}

/** Envelopes travel between screens as a compact "w,h,d,source,tol" string. */
object EnvelopeArg {
    fun encode(e: app.unbuilt.model.Envelope): String =
        listOf(e.widthMm, e.heightMm, e.depthMm).joinToString(",") { "%.2f".format(java.util.Locale.US, it) } +
            ",${e.source.name},${"%.1f".format(java.util.Locale.US, e.tolerancePct)}"

    fun decode(s: String?): app.unbuilt.model.Envelope? {
        val p = s?.split(",") ?: return null
        if (p.size != 5) return null
        val w = p[0].toDoubleOrNull() ?: return null
        val h = p[1].toDoubleOrNull() ?: return null
        val d = p[2].toDoubleOrNull() ?: return null
        if (w <= 0 || h <= 0 || d <= 0) return null
        val src = runCatching { app.unbuilt.model.MeasureSource.valueOf(p[3]) }.getOrNull() ?: return null
        return app.unbuilt.model.Envelope(w, h, d, src, p[4].toDoubleOrNull() ?: 5.0)
    }
}
