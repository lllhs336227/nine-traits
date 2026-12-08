package app.ninetraits.offline

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(0xFF1C2527.toInt()),
        )
        val model = ViewModelProvider(this)[PlannerViewModel::class.java]
        setContent {
            NineTraitsTheme {
                val round = model.session.collectAsStateWithLifecycle().value
                val computation = model.computation.collectAsStateWithLifecycle().value
                PlannerScreen(model, round, computation) { code ->
                    getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("TFT Set 19", code))
                }
            }
        }
    }
}

private val Context.roundStore by preferencesDataStore(name = "round")
private val roundKey = stringPreferencesKey("round_v1")

data class Computation(val input: Session, val result: Result)
data class Notice(val text: String, val undo: Boolean = false)

class PlannerViewModel(app: Application) : AndroidViewModel(app) {
    val catalog = Catalog(app.assets.open("set19.json").bufferedReader().use { it.readText() })
    private val optimizer = Optimizer(catalog)
    private val teamCode = TeamCode(catalog)
    private val current = MutableStateFlow<Session?>(null)
    val session = current.asStateFlow()
    private val calculated = MutableStateFlow<Computation?>(null)
    val computation = calculated.asStateFlow()
    private val retries = MutableStateFlow(0)
    private val persistence = Channel<Session>(Channel.CONFLATED)
    private val notices = Channel<Notice>(Channel.BUFFERED)
    val noticeEvents = notices
    private var beforeAction: Session? = null

    init {
        val fallback = Language.fromDevice(app.resources.configuration.locales[0])
        viewModelScope.launch {
            val loaded = try {
                app.roundStore.data.first()[roundKey]?.let { SessionJson.decode(it, fallback).sanitized(catalog) }
            } catch (_: IOException) {
                notify(Notice(Words(fallback).loadError))
                null
            } catch (_: JSONException) {
                notify(Notice(Words(fallback).loadError))
                null
            }
            current.value = loaded ?: Session(fallback)
            for (snapshot in persistence) {
                try {
                    app.roundStore.edit { it[roundKey] = SessionJson.encode(snapshot) }
                } catch (_: IOException) {
                    notify(Notice(Words(snapshot.language).saveError))
                }
            }
        }
        viewModelScope.launch {
            current.filterNotNull().map { it.copy(language = Language.ENGLISH) }.distinctUntilChanged()
                .combine(retries) { input, attempt -> input to attempt }
                .collectLatest { (input, _) ->
                    val result = withContext(Dispatchers.Default) { optimizer.calculate(input) }
                    calculated.value = Computation(input, result)
                }
        }
    }

    fun retryCalculation() {
        calculated.value = null
        retries.value++
    }

    private fun notify(message: Notice) { notices.trySend(message) }

    private fun update(
        notice: ((Words) -> String)? = null,
        action: (Session) -> Session,
    ) {
        val previous = current.value ?: return
        val changed = action(previous)
        if (previous == changed) return
        beforeAction = previous.takeIf { notice != null }
        commit(changed)
        notice?.let { notify(Notice(it(Words(changed.language)), undo = true)) }
    }

    private fun commit(changed: Session) {
        current.value = changed
        persistence.trySend(changed)
    }

    fun undo() {
        val previous = beforeAction ?: return
        beforeAction = null
        commit(previous.copy(language = current.value?.language ?: previous.language))
    }

    fun setLanguage(language: Language) {
        current.value?.let { if (it.language != language) commit(it.copy(language = language)) }
    }
    fun setMode(mode: Mode) = update { it.copy(mode = mode) }
    fun setTemplate(id: String) = update { it.copy(template = id) }
    fun newRound() = update({ it.resetDone }) { Session(it.language) }
    fun setExtra(extra: Int) = update {
        if (extra !in 0..MAX_EXTRA || (it.mode == Mode.OWNED && TARGET + extra < it.owned.size && extra < it.extra)) {
            notify(Notice(Words(it.language).overCapacity))
            it
        } else it.copy(extra = extra)
    }

    fun changeEmblem(id: String, delta: Int) = update {
        val next = ((it.emblems[id] ?: 0) + delta).coerceAtLeast(0)
        it.copy(emblems = if (next == 0) it.emblems - id else it.emblems + (id to next))
    }
    fun clearEmblems() = update({ it.emblemsCleared }) { it.copy(emblems = emptyMap()) }

    fun toggleUnlocked(id: String) = update {
        it.copy(unlocked = if (id in it.unlocked) it.unlocked - id else it.unlocked + id)
    }

    fun openCollaboration() = update { it.copy(skipCollaboration = false) }
    fun skipCollaboration() = update({ it.collaborationChanged }) {
        it.copy(skipCollaboration = true, collaboration = emptyList(), template = null)
    }
    fun clearCollaboration() = update({ it.collaborationChanged }) {
        it.copy(skipCollaboration = false, collaboration = emptyList(), template = null)
    }
    fun useCombination(index: Int) = update({ it.collaborationChanged }) {
        it.copy(skipCollaboration = false, collaboration = catalog.combinations[index], template = null)
    }

    fun toggleCollaboration(id: String) {
        val previous = current.value ?: return
        val chosen = previous.collaboration
        when {
            id in chosen -> update { it.copy(collaboration = chosen - id, template = null) }
            chosen.size >= MAX_COLLAB -> notify(Notice(Words(previous.language).collaborationFull))
            else -> {
                val entered = chosen + id
                val matched = catalog.compatibleCombinations(entered).singleOrNull()
                    ?.let(catalog.combinations::get)?.takeIf { it.size > entered.size }
                if (matched == null) update { it.copy(collaboration = entered, template = null, skipCollaboration = false) }
                else {
                    beforeAction = previous.copy(collaboration = entered, template = null, skipCollaboration = false)
                    commit(previous.copy(collaboration = matched, template = null, skipCollaboration = false))
                    notify(Notice(Words(previous.language).collaborationCompleted, undo = true))
                }
            }
        }
    }

    fun toggleOwned(id: String) {
        val previous = current.value ?: return
        when {
            id in previous.owned -> removeOwned(id)
            previous.owned.size >= previous.capacity -> notify(Notice(Words(previous.language).overCapacity))
            else -> update { it.copy(owned = it.owned + id) }
        }
    }
    fun removeOwned(id: String) = update({ it.boardChanged }) {
        it.copy(owned = it.owned - id, locked = it.locked - id, stars = it.stars - id)
    }
    fun clearOwned() = update({ it.boardChanged }) {
        it.copy(owned = emptyList(), locked = emptySet(), stars = emptyMap())
    }
    fun toggleLock(id: String) = update {
        if (id !in it.owned) it else it.copy(locked = if (id in it.locked) it.locked - id else it.locked + id)
    }
    fun unlockAll() = update({ it.boardChanged }) { it.copy(locked = emptySet()) }
    fun cycleStars(id: String) = update {
        if (id !in it.owned || "KDA" !in catalog.heroById.getValue(id).traits) it
        else {
            val stars = it.stars[id] ?: 1
            it.copy(stars = if (stars == 3) it.stars - id else it.stars + (id to stars + 1))
        }
    }

    fun applySwap(swap: Swap) = update({ it.swapApplied }) {
        if (swap.remove.any { id -> id in it.locked || id !in it.owned }) it
        else {
            val newBoard = (it.owned.filterNot(swap.remove::contains) + swap.add).distinct()
            if (newBoard.size > it.capacity) it else it.copy(
                owned = newBoard, stars = it.stars.filterKeys(newBoard::contains),
            )
        }
    }

    fun importCode(raw: String): String? {
        val words = Words(current.value?.language ?: Language.ENGLISH)
        return when (val imported = teamCode.decode(raw)) {
            TeamImport.Invalid -> words.invalidCode
            is TeamImport.WrongSeason -> words.wrongSeason(imported.season)
            is TeamImport.Success -> {
                update({ it.importDone(imported.heroes.size, imported.unknown) }) {
                    it.copy(owned = imported.heroes, locked = emptySet(), stars = emptyMap(), mode = Mode.OWNED)
                }
                null
            }
        }
    }

    fun copyCode(heroes: List<String>, copy: (String) -> Unit) {
        val words = Words(current.value?.language ?: Language.ENGLISH)
        val encoding = teamCode.encode(heroes)
        copy(encoding.code)
        notify(Notice(words.copied(encoding.truncated, encoding.unmapped.size)))
    }
}
