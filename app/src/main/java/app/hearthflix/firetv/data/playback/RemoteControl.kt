package app.hearthflix.firetv.data.playback

import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.RemoteCapabilities
import app.hearthflix.firetv.data.api.RemoteGeneral
import app.hearthflix.firetv.data.api.RemoteMessage
import app.hearthflix.firetv.data.api.RemotePlay
import app.hearthflix.firetv.data.api.RemotePlaystate
import app.hearthflix.firetv.data.api.StreamFlixApi
import app.hearthflix.firetv.data.api.normaliseId
import app.hearthflix.firetv.data.auth.ActiveProfile
import app.hearthflix.firetv.data.discovery.HomeContent
import app.hearthflix.firetv.data.discovery.isPlayableVideo
import app.hearthflix.firetv.data.discovery.nextEpisode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

// Lets another Jellyfin app, usually on a phone, start and control playback on this TV. StreamFlix leaves this
// to Jellyfin's own remote control, so these are Jellyfin's standard messages. Contains no Android code.

/** Something another device asked this one to do. */
sealed interface RemoteCommand {
    enum class Order { Now, Next, Last, Shuffle }

    data class Play(
        val ids: List<String>,
        val order: Order,
        val startIndex: Int = 0,
        val positionTicks: Long? = null,
        val sourceId: String? = null,
        val audioIndex: Int? = null,
        val subtitleIndex: Int? = null,
    ) : RemoteCommand

    enum class Transport : RemoteCommand { Stop, Pause, Unpause, PlayPause, Next, Previous, Rewind, Forward }
    data class Seek(val positionMs: Long) : RemoteCommand
    data class Audio(val index: Int) : RemoteCommand
    data class Subtitle(val index: Int) : RemoteCommand
    data class Message(val text: String, val durationMs: Long?) : RemoteCommand
    enum class Key : RemoteCommand { Up, Down, Left, Right, Select, Back, Menu }
    data object Home : RemoteCommand
    data object Search : RemoteCommand
    data object Settings : RemoteCommand
    data object Controls : RemoteCommand
    data object Stats : RemoteCommand
    data class Show(val id: String) : RemoteCommand
}

private val GENERAL: Map<String, RemoteCommand> = mapOf(
    "MoveUp" to RemoteCommand.Key.Up, "MoveDown" to RemoteCommand.Key.Down,
    "MoveLeft" to RemoteCommand.Key.Left, "MoveRight" to RemoteCommand.Key.Right,
    "Select" to RemoteCommand.Key.Select, "Back" to RemoteCommand.Key.Back,
    "ToggleContextMenu" to RemoteCommand.Key.Menu,
    "GoHome" to RemoteCommand.Home, "GoToSearch" to RemoteCommand.Search, "GoToSettings" to RemoteCommand.Settings,
    "ToggleOsd" to RemoteCommand.Controls, "ToggleStats" to RemoteCommand.Stats,
)

/** What this TV tells the server it can do. Other apps hide the buttons for anything left out. */
val REMOTE_CAPABILITIES = RemoteCapabilities(
    playableMediaTypes = listOf("Video"),
    supportedCommands = GENERAL.keys.toList() + listOf("SetAudioStreamIndex", "SetSubtitleStreamIndex", "DisplayMessage", "DisplayContent"),
    supportsMediaControl = true,
    supportsPersistentIdentifier = true,
)

private val TRANSPORT = mapOf(
    "Stop" to RemoteCommand.Transport.Stop, "Pause" to RemoteCommand.Transport.Pause,
    "Unpause" to RemoteCommand.Transport.Unpause, "PlayPause" to RemoteCommand.Transport.PlayPause,
    "NextTrack" to RemoteCommand.Transport.Next, "PreviousTrack" to RemoteCommand.Transport.Previous,
    "Rewind" to RemoteCommand.Transport.Rewind, "FastForward" to RemoteCommand.Transport.Forward,
)

private val ORDERS = mapOf(
    "PlayNow" to RemoteCommand.Order.Now, "PlayNext" to RemoteCommand.Order.Next,
    "PlayLast" to RemoteCommand.Order.Last, "PlayShuffle" to RemoteCommand.Order.Shuffle,
)

internal fun readMessage(text: String): RemoteMessage? = read(RemoteMessage.serializer(), text)

private fun <T> read(serializer: KSerializer<T>, text: String): T? = try {
    StreamFlixApi.json.decodeFromString(serializer, text)
} catch (_: SerializationException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

private fun <T> RemoteMessage.body(serializer: KSerializer<T>): T? = data?.let { read(serializer, it.toString()) }

/** Turns one message from the server into a command. Null for the many messages that aren't for this app. */
fun parseCommand(text: String): RemoteCommand? = readMessage(text)?.let(::commandIn)

internal fun commandIn(message: RemoteMessage): RemoteCommand? = when (message.type) {
    "Play" -> message.body(RemotePlay.serializer())?.let { play ->
        val order = ORDERS[play.command]
        if (order == null || play.itemIds.isEmpty()) null else RemoteCommand.Play(
            play.itemIds, order, play.startIndex ?: 0, play.startPositionTicks,
            play.mediaSourceId?.ifEmpty { null }, play.audioStreamIndex, play.subtitleStreamIndex,
        )
    }
    "Playstate" -> message.body(RemotePlaystate.serializer())?.let { state ->
        if (state.command == "Seek") state.seekPositionTicks?.let { RemoteCommand.Seek(maxOf(0, it) / TICKS_PER_MS) }
        else TRANSPORT[state.command]
    }
    "GeneralCommand" -> message.body(RemoteGeneral.serializer())?.let { general ->
        val args = general.arguments
        val index = args["Index"]?.toIntOrNull()
        when (general.name) {
            "SetAudioStreamIndex" -> index?.takeIf { it >= 0 }?.let(RemoteCommand::Audio)
            "SetSubtitleStreamIndex" -> index?.let { RemoteCommand.Subtitle(maxOf(SUBTITLES_OFF, it)) }
            "DisplayMessage" -> listOfNotNull(args["Header"], args["Text"]).map { it.trim() }.filter { it.isNotEmpty() }
                .distinct().joinToString(": ").ifEmpty { null }
                ?.let { RemoteCommand.Message(it, args["TimeoutMs"]?.toLongOrNull()?.takeIf { ms -> ms > 0 }) }
            "DisplayContent" -> args["ItemId"]?.ifEmpty { null }?.let(RemoteCommand::Show)
            else -> GENERAL[general.name]
        }
    }
    else -> null
}

/** What a [RemoteCommand.Play] comes to once its titles are known. */
data class RemoteStart(val item: MediaItem, val positionTicks: Long?, val choice: PlayChoice?, val queue: PlayQueue?)

const val REMOTE_QUEUE = "Play Queue"

/**
 * Works out what to start. One title plays as if chosen here, so a single episode still leads on to the next.
 * Several become a queue. [wanted] is the ID the command meant to start with.
 */
fun remoteStart(command: RemoteCommand.Play, items: List<MediaItem>, shuffle: (List<MediaItem>) -> List<MediaItem> = { it.shuffled() }): RemoteStart? {
    if (items.isEmpty()) return null
    val wanted = normaliseId(command.ids.getOrNull(command.startIndex) ?: command.ids.first())
    val order = if (command.order == RemoteCommand.Order.Shuffle) shuffle(items) else items
    val index = if (command.order == RemoteCommand.Order.Shuffle) 0 else maxOf(0, order.indexOfFirst { it.key == wanted })
    val item = order[index]
    val chosen = item.key == wanted
    val choice = PlayChoice(item.id, command.sourceId, command.audioIndex, command.subtitleIndex)
        .takeIf { chosen && (it.sourceId != null || it.tracksChosen) }
    val queue = if (order.size > 1) PlayQueue(REMOTE_QUEUE, order, index) else null
    val position = command.positionTicks?.takeIf { chosen } ?: if (queue != null || item.userData.played) 0L else null
    return RemoteStart(item, position, choice, queue)
}

/** Adds [items] straight after the one playing, or at the end. Without a queue, [current] becomes its start. */
fun PlayQueue?.adding(current: MediaItem, items: List<MediaItem>, next: Boolean): PlayQueue {
    val queue = this ?: PlayQueue(REMOTE_QUEUE, listOf(current))
    val at = if (next) queue.index + 1 else queue.items.size
    return queue.copy(items = queue.items.take(at) + items + queue.items.drop(at))
}

/** An open connection to the server. */
interface RemoteSocket {
    /** The next message, or null once the connection has closed. */
    suspend fun receive(): String?
    fun send(text: String)
    fun close()
}

/** Stays connected for one profile and passes on what other devices ask for. */
class RemoteControl(private val api: StreamFlixApi, private val profile: ActiveProfile, private val retryMs: Long = 2_000) {
    private val token = profile.accessToken

    /** Runs until cancelled, reconnecting whenever the connection drops. */
    suspend fun listen(onCommand: (RemoteCommand) -> Unit) {
        var wait = retryMs
        while (true) {
            try {
                // Announced on every connection, because a restarted server has forgotten it.
                api.announceRemote(token, REMOTE_CAPABILITIES)
                val socket = api.openSocket(token)
                try {
                    coroutineScope {
                        val alive = Channel<Int>(Channel.CONFLATED)
                        val pinger = launch {
                            var seconds = alive.receive()
                            while (true) {
                                socket.send(KEEP_ALIVE)
                                delay(seconds * 500L)
                                seconds = alive.tryReceive().getOrNull() ?: seconds
                            }
                        }
                        while (true) {
                            val text = socket.receive() ?: break
                            wait = retryMs
                            val message = readMessage(text) ?: continue
                            if (message.type == "ForceKeepAlive") {
                                alive.trySend(((message.data as? JsonPrimitive)?.intOrNull ?: 60).coerceIn(2, 600))
                            } else {
                                commandIn(message)?.let(onCommand)
                            }
                        }
                        pinger.cancel()
                    }
                } finally {
                    socket.close()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                // Browsing notices an expired sign-in and deals with it.
                if (e.status == 401 || e.status == 403) return
            }
            delay(wait)
            wait = minOf(wait * 2, 60_000)
        }
    }

    /** The videos behind [ids], in that order, leaving out anything this profile shouldn't see. */
    suspend fun titles(ids: List<String>): List<MediaItem> {
        // In batches, so a long list doesn't make an address the server refuses.
        val found = ids.map(::normaliseId).distinct().chunked(100).flatMap { batch ->
            api.items(token, profile.userId, "Ids" to batch.joinToString(","), "Fields" to "Overview,Genres,PrimaryImageAspectRatio").items
        }.associateBy { it.key }
        val out = mutableListOf<MediaItem>()
        for (id in ids) {
            val item = found[normaliseId(id)] ?: continue
            if (!allowed(item)) continue
            when {
                item.isPlayableVideo -> out += item
                item.isSeries -> api.episodes(token, profile.userId, item.id).items.let { episodes ->
                    if (ids.size > 1) out += episodes else nextEpisode(episodes)?.let(out::add)
                }
                item.type == "Season" -> out += api.items(
                    token, profile.userId, "ParentId" to item.id, "IncludeItemTypes" to "Episode", 
                    "SortBy" to "ParentIndexNumber,IndexNumber,SortName", "Fields" to "Overview,Genres,PrimaryImageAspectRatio",
                ).items.filter { it.isPlayableVideo }
                item.isPlaylist -> out += api.playlistItems(token, profile.userId, item.id).items.filter { it.isPlayableVideo }
                item.isCollection -> out += api.items(
                    token, profile.userId, "ParentId" to item.id, "SortBy" to "PremiereDate,ProductionYear,SortName",
                    "Fields" to "Overview,Genres,PrimaryImageAspectRatio",
                ).items.filter { it.isPlayableVideo }
            }
        }
        return HomeContent.kidsSafe(out, profile.isKids)
    }

    /** A title to show the page of, or null if this profile can't see it. */
    suspend fun title(id: String): MediaItem? = api.item(token, profile.userId, id).takeIf(::allowed)

    private fun allowed(item: MediaItem) = HomeContent.kidsSafe(listOf(item), profile.isKids).isNotEmpty()

    private companion object {
        const val KEEP_ALIVE = """{"MessageType":"KeepAlive"}"""
    }
}
