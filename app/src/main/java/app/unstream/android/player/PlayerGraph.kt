package app.unstream.android.player

import android.content.Context
import app.unstream.android.core.PlaybackProgress
import app.unstream.android.core.PlayerController
import kotlinx.coroutines.flow.StateFlow

/**
 * Single shared player for the whole app. The controller lives as long as
 * the process does, which matches the foreground playback service: the
 * queue, sleep timer, and connection survive the UI being recreated.
 */
object PlayerGraph {

    @Volatile
    private var instance: PlayerControllerImpl? = null

    fun controller(context: Context): PlayerController =
        instance ?: synchronized(this) {
            instance ?: PlayerControllerImpl(context.applicationContext)
                .also { instance = it }
        }

    /**
     * Sleep timer with the option to let the current track finish before
     * pausing. The plain PlayerController.setSleepTimer pauses right at
     * the deadline.
     */
    /**
     * Position, duration and buffered amount. Collect this in the mini
     * player, player slider, time labels and lyrics instead of reading
     * position from PlayerState, which no longer ticks.
     */
    fun progress(context: Context): StateFlow<PlaybackProgress> =
        (controller(context) as PlayerControllerImpl).progress

    fun setSleepTimer(context: Context, minutes: Int?, finishCurrentTrack: Boolean) {
        (controller(context) as PlayerControllerImpl)
            .setSleepTimer(minutes, finishCurrentTrack)
    }
}
