// The file is named for the group of functions it holds; NjTimeSource is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.ui.time

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.nightjar.app.data.repository.Clock
import dev.nightjar.app.data.repository.SystemClock
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * "Now" and the time zone for composables. A composable that shows "Today", "Yesterday" or a clock time reads them
 * from [LocalNjTime] and never from `System.currentTimeMillis()`, `LocalDate.now()` or `ZoneId.systemDefault()`, so a
 * preview and a screenshot test can give a fixed time.
 *
 * [live] is true in the app: the clock moves, so [rememberNjToday] checks the date again while the screen shows.
 * [live] is false for a fixed time ([fixed]): nothing changes, and no check runs.
 */
@Immutable
class NjTimeSource(
    val clock: Clock,
    val zone: ZoneId,
    val live: Boolean,
) {
    /** The local date of this moment in [zone]. */
    fun today(): LocalDate = Instant.ofEpochMilli(clock.now()).atZone(zone).toLocalDate()

    /** Milliseconds from this moment to the start of the next local day in [zone]. Never negative. */
    fun millisToNextDay(): Long {
        val now = clock.now()
        val nextDay =
            Instant
                .ofEpochMilli(now)
                .atZone(zone)
                .toLocalDate()
                .plusDays(1)
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli()
        return (nextDay - now).coerceAtLeast(0L)
    }

    companion object {
        /** The clock and the time zone of the device, as they are at this call. */
        fun system(): NjTimeSource = NjTimeSource(SystemClock(), ZoneId.systemDefault(), live = true)

        /** A time that does not move: [nowMs] in [zone]. For previews and screenshot tests. */
        fun fixed(
            nowMs: Long,
            zone: ZoneId,
        ): NjTimeSource = NjTimeSource(Clock { nowMs }, zone, live = false)
    }
}

/**
 * The time source of the composition. The activity gives the injected clock and the live time zone
 * ([rememberLiveNjTime]). Without a provider (a preview that gives no time) it is the device clock and the device
 * time zone of the first read.
 */
val LocalNjTime = staticCompositionLocalOf { NjTimeSource.system() }

/** The fixed "now" of the previews and of the fake screen states: Friday 13 November 2026, 21:14 UTC. */
const val NJ_PREVIEW_NOW_MS = 1_794_604_440_000L

/** The fixed time of the previews and of the fake screen states: [NJ_PREVIEW_NOW_MS] in UTC. */
val NjPreviewTime: NjTimeSource = NjTimeSource.fixed(NJ_PREVIEW_NOW_MS, ZoneOffset.UTC)

/**
 * The time source of the app: [clock] with the time zone of the device. A change of the time zone gives a new source,
 * so every composable that reads [LocalNjTime] shows the new local times at once.
 *
 * The system sends `ACTION_TIMEZONE_CHANGED` to a registered receiver. The zone is also read again each time the
 * screen starts, for a change that the receiver did not get.
 */
@Composable
fun rememberLiveNjTime(clock: Clock): NjTimeSource {
    val context = LocalContext.current.applicationContext
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    // The intent names the new zone. The default zone of the process can still be the old one here.
                    val sent = intent.getStringExtra(Intent.EXTRA_TIMEZONE)
                    zone = sent?.let { id -> runCatching { ZoneId.of(id) }.getOrNull() } ?: ZoneId.systemDefault()
                }
            }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_TIMEZONE_CHANGED), Context.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    LifecycleStartEffect(context) {
        zone = ZoneId.systemDefault()
        onStopOrDispose { }
    }
    return remember(clock, zone) { NjTimeSource(clock, zone, live = true) }
}

/**
 * The local date of today from [LocalNjTime], as state. With a live source the date changes at midnight while the
 * screen shows, so a "Today" header never stays on the day before.
 *
 * The check runs only while the screen is started. It sleeps until the next midnight, but never longer than
 * [MAX_DAY_CHECK_MS]: the user or the network can set the clock, and the sleep was computed with the old time. Each
 * start of the screen checks at once, so a screen that was in the background at midnight is correct when it comes
 * back. A check is one date computation; the state changes only when the date changes.
 */
@Composable
fun rememberNjToday(): LocalDate {
    val time = LocalNjTime.current
    var today by remember(time) { mutableStateOf(time.today()) }
    if (time.live) {
        val lifecycleOwner = LocalLifecycleOwner.current
        LaunchedEffect(time, lifecycleOwner) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    today = time.today()
                    delay(time.millisToNextDay().coerceIn(MIN_DAY_CHECK_MS, MAX_DAY_CHECK_MS))
                }
            }
        }
    }
    return today
}

/** The shortest sleep of the day check, so a clock that stands still at midnight cannot make a busy loop. */
private const val MIN_DAY_CHECK_MS = 50L

/** The longest sleep of the day check: a changed clock shows the correct day after one minute at most. */
private const val MAX_DAY_CHECK_MS = 60_000L
