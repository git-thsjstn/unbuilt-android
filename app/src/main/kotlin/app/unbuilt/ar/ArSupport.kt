package app.unbuilt.ar

import android.content.Context
import com.google.ar.core.ArCoreApk

object ArSupport {
    /** True when the device can run ARCore (installed now, or installable from Play). */
    fun isSupported(context: Context): Boolean = runCatching {
        val a = ArCoreApk.getInstance().checkAvailability(context)
        a.isSupported || a == ArCoreApk.Availability.UNKNOWN_CHECKING
    }.getOrDefault(false)
}
