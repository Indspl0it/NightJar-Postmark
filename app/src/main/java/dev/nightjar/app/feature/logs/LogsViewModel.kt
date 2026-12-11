package dev.nightjar.app.feature.logs

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.nightjar.app.core.ipc.PayloadLogStore
import dev.nightjar.app.core.log.ALog
import dev.nightjar.app.core.log.LogFileSink
import dev.nightjar.app.core.log.LogLevel
import dev.nightjar.app.core.root.RootOps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

sealed interface LogsEvent {
    data object Exported : LogsEvent

    /** The export did not complete. The reason goes to the app log, never to the screen. */
    data object Failed : LogsEvent

    /** The visible lines are in [file], ready for the share sheet. */
    data class ShareReady(
        val file: File,
    ) : LogsEvent

    /** The file for the share sheet was not written. The reason goes to the app log. */
    data object ShareFailed : LogsEvent
}

/**
 * The state of the Logs screen.
 *
 * The App tab reads the rotating app log files. The Framework tab shows the NightJar lines of the Vector or LSPosed log.
 * The Module tab shows the lines the payload pushed with the `log` call ([PayloadLogStore]); it does not depend on the
 * control binder being alive.
 *
 * Reading is in two steps. A full load reads the source one time and keeps the newest [MAX_LINES] lines. After that,
 * while the screen collects [state] and the user did not pause, a tick each [TAIL_INTERVAL_MS] reads only what is new:
 * the bytes after the last read position of the app log file ([LogTailReader]), or the lines that the module store
 * added ([storeDelta]). Only the new lines are parsed. All file work runs on the I/O dispatcher and parsing runs on the
 * default dispatcher; the main thread only swaps the list. The Framework log needs a root call for each read, so it is
 * read on demand only.
 */
@HiltViewModel
class LogsViewModel
    @Inject
    constructor(
        private val log: ALog,
        private val root: RootOps,
        @ApplicationContext private val context: Context,
    ) : ViewModel() {
        private val mutable = MutableStateFlow(LogsUiState())
        val state: StateFlow<LogsUiState> = mutable.asStateFlow()

        private val channel = Channel<LogsEvent>(Channel.BUFFERED)
        val events = channel.receiveAsFlow()

        /** The running full load. A tab switch cancels it so a slow read of the old tab cannot overwrite the new tab. */
        private var loadJob: Job? = null

        /**
         * Changes with each full load and each tab switch. A read that started under an older value gives its result
         * away, so lines of one source never reach the list of a different source.
         */
        private val generation = AtomicInteger(0)

        /** Serialises every read of a source and guards [appTail] and [payloadSeen]. */
        private val sourceLock = Mutex()

        /** One tick at a time, so two blocks of new lines always reach the list in the order of the log. */
        private val tickLock = Mutex()

        private val appTail = LogTailReader()

        /** The module store content at the last read, oldest first. */
        private var payloadSeen: List<String> = emptyList()

        private val nextId = AtomicLong(1)

        init {
            reload()
            viewModelScope.launch {
                // Ticks run only while a screen collects the state: no file work for a screen that is not visible.
                mutable.subscriptionCount
                    .map { it > 0 }
                    .distinctUntilChanged()
                    .collectLatest { watched ->
                        while (watched) {
                            delay(TAIL_INTERVAL_MS)
                            tick()
                        }
                    }
            }
        }

        fun selectTab(tab: LogTab) {
            if (tab == mutable.value.tab) return
            loadJob?.cancel()
            generation.incrementAndGet()
            if (tab == LogTab.AUDIT) {
                mutable.update { it.copy(tab = tab, loading = false) }
                return
            }
            mutable.update {
                it.copy(
                    tab = tab,
                    lines = emptyList(),
                    loading = true,
                    payloadUnavailable = false,
                    companionNeedsRoot = false,
                    loadFailed = false,
                    // A new source starts live and at its newest line.
                    paused = false,
                    follow = true,
                )
            }
            reload()
        }

        /** Reads the selected source again from its start. */
        fun reload() {
            load(quiet = false)
        }

        fun toggleLevel(
            level: LogLevel,
            enabled: Boolean,
        ) {
            mutable.update {
                val levels = it.levels.toMutableSet()
                if (enabled) levels += level else levels -= level
                it.copy(levels = levels)
            }
        }

        fun setQuery(query: String) {
            mutable.update { it.copy(query = query) }
        }

        /** All levels on and no search text. */
        fun resetFilters() {
            mutable.update { it.copy(levels = LogLevel.entries.toSet(), query = "") }
        }

        /** Stops or starts the live reading. After a resume the next read brings every line written during the pause. */
        fun setPaused(paused: Boolean) {
            mutable.update { it.copy(paused = paused) }
            if (!paused) viewModelScope.launch { tick() }
        }

        /** True keeps the list at the newest line. The screen sets false when the user scrolls to older lines. */
        fun setFollow(follow: Boolean) {
            mutable.update { it.copy(follow = follow) }
        }

        /** SAF text export of exactly what the filters show, in the style of the message export. */
        fun exportTo(uri: Uri) {
            val lines = mutable.value.visibleLines
            viewModelScope.launch {
                val written =
                    try {
                        withContext(Dispatchers.IO) {
                            context.contentResolver.openOutputStream(uri)?.use { stream ->
                                stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                                    lines.forEach { writer.append(it.raw).append('\n') }
                                }
                                true
                            } ?: false
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        log.w(TAG, "log export failed", e)
                        false
                    }
                channel.send(if (written) LogsEvent.Exported else LogsEvent.Failed)
            }
        }

        /**
         * Writes exactly what the filters show to a file in the shareable cache folder, for the share sheet. A file has
         * no size limit; text in the share intent itself has one. The lines keep their masks.
         */
        fun share() {
            val lines = mutable.value.visibleLines
            if (lines.isEmpty()) return
            viewModelScope.launch {
                val file =
                    try {
                        withContext(Dispatchers.IO) { writeShareFile(lines) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        log.w(TAG, "log share failed", e)
                        null
                    }
                channel.send(if (file != null) LogsEvent.ShareReady(file) else LogsEvent.ShareFailed)
            }
        }

        private fun writeShareFile(lines: List<LogLine>): File {
            val dir = File(context.cacheDir, SHARE_DIR)
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("share folder not created")
            val file = File(dir, SHARE_FILE)
            file.bufferedWriter(Charsets.UTF_8).use { writer ->
                lines.forEach { writer.append(it.raw).append('\n') }
            }
            return file
        }

        // ------------------------------------------------------------------ full load

        /** [quiet] keeps the lines on the screen while the read runs (a reload after a log rotation). */
        private fun load(quiet: Boolean) {
            loadJob?.cancel()
            val gen = generation.incrementAndGet()
            when (mutable.value.tab) {
                LogTab.APP -> {
                    loadApp(gen, quiet)
                }

                // The audit list has its own flow (AuditViewModel); there is no file to load.
                LogTab.AUDIT -> {
                    mutable.update { it.copy(loading = false) }
                }

                LogTab.COMPANION -> {
                    loadCompanion(gen)
                }

                LogTab.PAYLOAD -> {
                    loadPayload(gen, quiet)
                }
            }
        }

        private fun markLoading(quiet: Boolean) {
            if (quiet) return
            mutable.update {
                it.copy(loading = true, payloadUnavailable = false, companionNeedsRoot = false, loadFailed = false)
            }
        }

        private fun loadApp(
            gen: Int,
            quiet: Boolean,
        ) {
            markLoading(quiet)
            loadJob =
                viewModelScope.launch {
                    val lines = withContext(Dispatchers.IO) { sourceLock.withLock { readAppLog() } }
                    if (gen != generation.get()) return@launch
                    mutable.update {
                        it.copy(
                            loading = false,
                            lines = lines.orEmpty(),
                            loadFailed = lines == null,
                            payloadUnavailable = false,
                            companionNeedsRoot = false,
                        )
                    }
                }
        }

        /**
         * Reads the app log files, newest line first, up to [MAX_LINES], and starts to follow the current file. Null
         * when the current file cannot be read. An older file that cannot be read is left out.
         */
        private fun readAppLog(): List<LogLine>? {
            appTail.detach()
            val files = orderedLogFiles()
            if (files.isEmpty()) return emptyList()
            val newestFirst = ArrayList<String>(1024)
            try {
                addNewestFirst(appTail.readAll(files.first()), newestFirst)
            } catch (e: IOException) {
                appTail.detach()
                log.w(TAG, "log read failed", e)
                return null
            }
            for (older in files.drop(1)) {
                if (newestFirst.size >= MAX_LINES) break
                runCatching { older.readLines() }.onSuccess { addNewestFirst(it, newestFirst) }
            }
            return parse(newestFirst, newestFirst = true)
        }

        /** The log files with the file that the logger writes now first, then the older files, newest first. */
        private fun orderedLogFiles(): List<File> {
            val files = log.files()
            val current = files.firstOrNull { it.name == LogFileSink.CURRENT } ?: return files
            return listOf(current) + files.filter { it !== current }
        }

        /** Module tab: the lines the payload pushed with the `log` call, newest first. */
        private fun loadPayload(
            gen: Int,
            quiet: Boolean,
        ) {
            markLoading(quiet)
            loadJob =
                viewModelScope.launch {
                    val lines =
                        withContext(Dispatchers.IO) {
                            sourceLock.withLock {
                                val all = PayloadLogStore.of(context).lines()
                                payloadSeen = all
                                parse(all.takeLast(MAX_LINES), newestFirst = false)
                            }
                        }
                    if (gen != generation.get()) return@launch
                    // Nothing stored yet is the honest "not connected / nothing received" state.
                    mutable.update {
                        it.copy(
                            loading = false,
                            lines = lines,
                            payloadUnavailable = lines.isEmpty(),
                            companionNeedsRoot = false,
                            loadFailed = false,
                        )
                    }
                }
        }

        /** Framework tab: the NightJar lines of the Vector/LSPosed module log (start result and per-hook states). */
        private fun loadCompanion(gen: Int) {
            markLoading(quiet = false)
            loadJob =
                viewModelScope.launch {
                    val lines =
                        try {
                            val text = withContext(Dispatchers.IO) { root.readCompanionLog() }
                            withContext(Dispatchers.Default) {
                                val raw =
                                    text
                                        .orEmpty()
                                        .lineSequence()
                                        .filter { it.isNotBlank() }
                                        .toList()
                                parse(raw.takeLast(MAX_LINES), newestFirst = false)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (ignored: Exception) {
                            null
                        }
                    if (gen != generation.get()) return@launch
                    mutable.update {
                        it.copy(loading = false, companionNeedsRoot = lines == null, lines = lines.orEmpty())
                    }
                }
        }

        // ------------------------------------------------------------------ live reading

        /** One look at the selected source for new lines. Does nothing while paused, loading or failed. */
        private suspend fun tick() {
            tickLock.withLock {
                val now = mutable.value
                if (now.paused || now.loading || now.loadFailed) return
                val gen = generation.get()
                when (now.tab) {
                    LogTab.APP -> tickApp(gen)
                    LogTab.PAYLOAD -> tickPayload(gen)
                    LogTab.COMPANION, LogTab.AUDIT -> Unit
                }
            }
        }

        private suspend fun tickApp(gen: Int) {
            val result =
                withContext(Dispatchers.IO) {
                    sourceLock.withLock {
                        when {
                            gen != generation.get() -> TailResult.Unchanged

                            appTail.attached -> appTail.poll()

                            // No log file at the last load: look for the first one.
                            log.files().isEmpty() -> TailResult.Unchanged

                            else -> TailResult.Restart
                        }
                    }
                }
            if (gen != generation.get()) return
            when (result) {
                TailResult.Unchanged -> Unit
                TailResult.Restart -> load(quiet = true)
                is TailResult.Appended -> prepend(gen, result.lines)
            }
        }

        private suspend fun tickPayload(gen: Int) {
            val delta =
                withContext(Dispatchers.IO) {
                    sourceLock.withLock {
                        if (gen != generation.get()) {
                            StoreDelta.Unchanged
                        } else {
                            val all = PayloadLogStore.of(context).lines()
                            storeDelta(payloadSeen, all).also { payloadSeen = all }
                        }
                    }
                }
            if (gen != generation.get()) return
            when (delta) {
                StoreDelta.Unchanged -> {
                    Unit
                }

                is StoreDelta.Appended -> {
                    prepend(gen, delta.lines)
                }

                is StoreDelta.Replaced -> {
                    val lines = withContext(Dispatchers.Default) { parse(delta.lines.takeLast(MAX_LINES), newestFirst = false) }
                    if (gen != generation.get()) return
                    mutable.update { it.copy(lines = lines, payloadUnavailable = lines.isEmpty()) }
                }
            }
        }

        /** Parses [raw] (oldest first) and puts the result before the lines of the list, inside the window. */
        private suspend fun prepend(
            gen: Int,
            raw: List<String>,
        ) {
            val fresh = withContext(Dispatchers.Default) { parse(raw.takeLast(MAX_LINES), newestFirst = false) }
            if (fresh.isEmpty() || gen != generation.get()) return
            mutable.update { it.copy(lines = window(fresh, it.lines), payloadUnavailable = false) }
        }

        /**
         * Parses raw lines and gives the result newest first. Each line gets an id; a newer line gets a larger id.
         * [newestFirst] tells the order of [raw]. Blank lines are left out.
         */
        private fun parse(
            raw: List<String>,
            newestFirst: Boolean,
        ): List<LogLine> {
            val count = raw.size
            if (count == 0) return emptyList()
            val base = nextId.getAndAdd(count.toLong())
            val out = ArrayList<LogLine>(count)
            for (position in 0 until count) {
                // Position 0 is the newest line of the block, so it gets the largest id.
                val index = if (newestFirst) position else count - 1 - position
                val text = raw[index]
                if (text.isBlank()) continue
                out += parseLogLine(text, id = base + (count - 1 - position))
            }
            return out
        }

        private companion object {
            /** The window of lines in memory. Older lines stay in the log file and in the export of the file. */
            const val MAX_LINES = 4_000

            /** Time between two looks at a live source. A look without new bytes is one file length call. */
            const val TAIL_INTERVAL_MS = 1_000L
            const val TAG = "logs"
            const val SHARE_DIR = "diagnostics"
            const val SHARE_FILE = "nightjar-logs.txt"

            /** Adds the non-blank lines of [chronological] to [into], newest first, until the window is full. */
            fun addNewestFirst(
                chronological: List<String>,
                into: MutableList<String>,
            ) {
                for (index in chronological.indices.reversed()) {
                    if (into.size >= MAX_LINES) return
                    val line = chronological[index]
                    if (line.isNotBlank()) into += line
                }
            }

            /** [fresh] before [existing], cut to the window. Both are newest first. */
            fun window(
                fresh: List<LogLine>,
                existing: List<LogLine>,
            ): List<LogLine> {
                val out = ArrayList<LogLine>(minOf(MAX_LINES, fresh.size + existing.size))
                for (line in fresh) {
                    if (out.size >= MAX_LINES) break
                    out += line
                }
                for (line in existing) {
                    if (out.size >= MAX_LINES) break
                    out += line
                }
                return out
            }
        }
    }

/** `ISO8601-ms L tag message`. A line that does not split keeps its raw text. [id] is the identity in the list. */
internal fun parseLogLine(
    raw: String,
    id: Long = 0L,
): LogLine {
    val safe = LogRedactor.redact(raw)
    val parts = safe.split("  ", limit = 4)
    if (parts.size < 3) return LogLine(at = "", level = null, tag = "", message = safe, raw = safe, id = id)
    val level = LogLevel.entries.firstOrNull { it.letter.toString() == parts[1].trim() }
    return LogLine(
        at = parts[0].trim(),
        level = level,
        tag = parts[2].trim(),
        message = parts.getOrElse(3) { "" },
        raw = safe,
        id = id,
    )
}
