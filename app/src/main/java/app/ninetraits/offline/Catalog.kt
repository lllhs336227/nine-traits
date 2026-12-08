package app.ninetraits.offline

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class Language(val label: String) {
    TRADITIONAL("繁體中文"),
    SIMPLIFIED("简体中文"),
    ENGLISH("English");

    fun choose(tw: String, cn: String, en: String) = when (this) {
        TRADITIONAL -> tw
        SIMPLIFIED -> cn
        ENGLISH -> en
    }

    companion object {
        fun fromDevice(locale: Locale) = when {
            locale.language != "zh" -> ENGLISH
            locale.script == "Hans" || locale.country in setOf("CN", "SG") -> SIMPLIFIED
            else -> TRADITIONAL
        }
    }
}

data class Names(val tw: String, val cn: String, val en: String) {
    operator fun get(language: Language) = language.choose(tw, cn, en)
}

data class Hero(
    val id: String,
    val names: Names,
    val cost: Int,
    val traits: List<String>,
    val unlockable: Boolean,
    val aliases: String,
    val code: Int?,
)

data class Trait(val id: String, val names: Names, val min: Int, val scoring: Boolean, val emblem: Boolean)
data class Family(val id: String, val names: Names, val variants: List<String>)
data class Core(val id: String, val heroes: List<String>, val stars: Map<String, Int>)
data class Reference(val heroes: List<String>, val matches: List<String>)

class Catalog(json: String) {
    private val data = JSONObject(json)
    val season = data.getInt("season")
    val heroes = data.getJSONArray("heroes").objects().map {
        Hero(
            it.getString("id"), it.localizedNames(), it.getInt("cost"), it.strings("traits"),
            it.getBoolean("unlockable"), it.getString("aliases"),
            if (it.isNull("code")) null else it.getInt("code"),
        )
    }
    val traits = data.getJSONArray("traits").objects().map {
        Trait(it.getString("id"), it.localizedNames(), it.getInt("min"), it.getBoolean("scoring"), it.getBoolean("emblem"))
    }
    val cores = data.getJSONArray("cores").objects().map {
        Core(it.getString("id"), it.strings("heroes"), it.getJSONObject("stars").intMap())
    }
    val families = data.getJSONArray("families").objects().map {
        Family(it.getString("id"), it.localizedNames(), it.strings("variants"))
    }
    val references = data.getJSONArray("references").objects().map {
        Reference(it.strings("heroes"), it.strings("matches"))
    }
    val combinations = data.getJSONArray("combinations").let { values ->
        List(values.length()) { values.getJSONArray(it).strings() }
    }
    val heroById = heroes.associateBy(Hero::id)
    val traitById = traits.associateBy(Trait::id)
    val heroByCode = heroes.filter { it.code != null }.associateBy(Hero::code)
    val playable = heroes.filter { it.cost < 7 }
    val emblems = traits.filter(Trait::emblem)
    val unlockable = playable.filter(Hero::unlockable)

    private val searchIndex = heroes.associate { hero ->
        val keywords = listOf(hero.id, hero.aliases, hero.names.tw, hero.names.cn, hero.names.en) +
            hero.traits.flatMap { id -> traitById.getValue(id).names.let { listOf(it.tw, it.cn, it.en) } }
        hero.id to keywords.joinToString(" ").lowercase(Locale.ROOT)
    }

    fun filter(query: String, cost: Int?, trait: String?, regularOnly: Boolean = false): List<Hero> {
        val needle = query.trim().lowercase(Locale.ROOT)
        return (if (regularOnly) playable else heroes).filter { hero ->
            (cost == null || hero.cost == cost) && (trait == null || trait in hero.traits) &&
                needle in searchIndex.getValue(hero.id)
        }
    }

    fun compatibleCombinations(chosen: List<String>): List<Int> =
        if (chosen.isEmpty()) emptyList() else combinations.indices.filter { combinations[it].containsAll(chosen) }

    private fun JSONObject.localizedNames() = getJSONArray("names").let {
        Names(it.getString(0), it.getString(1), it.getString(2))
    }
}

private fun JSONArray.objects() = List(length(), ::getJSONObject)
internal fun JSONArray.strings() = List(length(), ::getString)
internal fun JSONObject.strings(key: String) = optJSONArray(key)?.strings().orEmpty()
internal fun JSONObject.intMap() = keys().asSequence().associateWith { optInt(it) }

const val TARGET = 9
const val MAX_EXTRA = 5
const val MAX_COLLAB = 6
const val MIN_COLLAB = 3

enum class Mode { TEMPLATE, OWNED }

data class Session(
    val language: Language,
    val mode: Mode = Mode.TEMPLATE,
    val collaboration: List<String> = emptyList(),
    val skipCollaboration: Boolean = false,
    val owned: List<String> = emptyList(),
    val locked: Set<String> = emptySet(),
    val stars: Map<String, Int> = emptyMap(),
    val emblems: Map<String, Int> = emptyMap(),
    val unlocked: Set<String> = emptySet(),
    val extra: Int = 0,
    val template: String? = null,
) {
    val capacity get() = TARGET + extra
    val collaborationEnabled get() = !skipCollaboration && collaboration.size >= MIN_COLLAB

    fun sanitized(catalog: Catalog) = copy(
        collaboration = if (skipCollaboration) emptyList() else collaboration.distinct()
            .filter { catalog.heroById[it]?.cost in 1..5 }.take(MAX_COLLAB),
        owned = owned.distinct().filter(catalog.heroById::containsKey),
        locked = locked.filterTo(mutableSetOf()) { it in owned && it in catalog.heroById },
        stars = stars.filter { (id, count) ->
            id in owned && count in 2..3 && catalog.heroById[id]?.traits?.contains("KDA") == true
        },
        emblems = emblems.filter { (id, count) -> count > 0 && catalog.traitById[id]?.emblem == true },
        unlocked = unlocked.filterTo(mutableSetOf()) { catalog.heroById[it]?.let { hero ->
            hero.unlockable && hero.cost < 7
        } == true },
        extra = extra.coerceIn(0, MAX_EXTRA),
        template = template?.takeIf { id -> catalog.cores.any { it.id == id } },
    )
}

object SessionJson {
    fun encode(session: Session): String = with(session) {
        JSONObject()
            .put("schema", 1)
            .put("language", language.name)
            .put("mode", mode.name)
            .put("collaboration", JSONArray(collaboration))
            .put("skipCollaboration", skipCollaboration)
            .put("owned", JSONArray(owned))
            .put("locked", JSONArray(locked))
            .put("stars", JSONObject(stars))
            .put("emblems", JSONObject(emblems))
            .put("unlocked", JSONArray(unlocked))
            .put("extra", extra)
            .put("template", template)
            .toString()
    }

    fun decode(json: String, fallback: Language): Session = with(JSONObject(json)) {
        Session(
            language = Language.entries.find { it.name == optString("language") } ?: fallback,
            mode = Mode.entries.find { it.name == optString("mode") } ?: Mode.TEMPLATE,
            collaboration = strings("collaboration"),
            skipCollaboration = optBoolean("skipCollaboration"),
            owned = strings("owned"),
            locked = strings("locked").toSet(),
            stars = optJSONObject("stars")?.intMap().orEmpty(),
            emblems = optJSONObject("emblems")?.intMap().orEmpty(),
            unlocked = strings("unlocked").toSet(),
            extra = optInt("extra"),
            template = optString("template").ifBlank { null },
        )
    }
}
