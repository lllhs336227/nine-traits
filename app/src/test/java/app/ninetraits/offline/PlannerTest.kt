package app.ninetraits.offline

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlannerTest {
    private val catalog = Catalog(File("src/main/assets/set19.json").readText())
    private val optimizer = Optimizer(catalog)
    private val reference = JSONObject(javaClass.getResource("/web-fixtures.json")!!.readText())

    @Test
    fun templateOrderingAndLineupsMatchReference() = runBlocking {
        val variants = reference.getJSONArray("variants")
        repeat(variants.length()) { index ->
            val expected = variants.getJSONObject(index)
            val label = expected.getString("name")
            val actual = optimizer.calculate(expected.getJSONObject("state").session(Mode.TEMPLATE)) as Result.Templates
            assertFalse(label, actual.timedOut)
            assertEquals(label, expected.strings("ordering"), actual.order.map { it.core.id })
            val cards = expected.getJSONArray("cards")
            assertEquals(label, cards.length(), actual.lineups.size)
            repeat(cards.length()) { cardIndex ->
                val card = cards.getJSONObject(cardIndex)
                val result = actual.lineups[cardIndex]
                assertEquals(label, card.getString("kind").strategy(), result.strategy)
                assertEquals(label, card.strings("heroes"), result.heroes)
                assertEquals(label, card.getInt("score"), result.evaluation.score)
                assertEquals(label, card.strings("active"), result.evaluation.active.map { it.trait.id })
                assertEquals(label, card.strings("near"), result.evaluation.near.map { it.trait.id })
            }
        }
    }

    @Test
    fun ownedScoringAndMinimumSwapCountMatchReference() = runBlocking {
        val boards = reference.getJSONArray("owned")
        val statuses = listOf(OwnedStatus.EMPTY, OwnedStatus.READY, OwnedStatus.READY, OwnedStatus.NO_SOLUTION, OwnedStatus.OVER_CAPACITY)
        repeat(boards.length()) { index ->
            val expected = boards.getJSONObject(index)
            val label = expected.getString("name")
            val input = expected.getJSONObject("state").session(Mode.OWNED)
            val actual = optimizer.calculate(input) as Result.Owned
            assertFalse(label, actual.timedOut)
            assertEquals(label, statuses[index], actual.status)
            assertEquals(label, expected.getInt("score"), actual.current.score)
            assertEquals(label, expected.strings("active"), actual.current.active.map { it.trait.id })
            assertEquals(label, expected.strings("near"), actual.current.near.map { it.trait.id })
            val cards = expected.getJSONArray("cards")
            assertEquals(label, cards.length(), actual.lineups.size)
            repeat(cards.length()) { cardIndex ->
                val card = cards.getJSONObject(cardIndex)
                assertEquals(label, card.strings("heroes"), actual.lineups[cardIndex].heroes)
                assertEquals(label, card.getInt("score"), actual.lineups[cardIndex].evaluation.score)
            }
            val swaps = expected.getJSONArray("swaps")
            assertEquals(label, swaps.length(), actual.swaps.size)
            repeat(swaps.length()) { swapIndex ->
                val swap = swaps.getJSONObject(swapIndex)
                assertEquals(label, swap.strings("out"), actual.swaps[swapIndex].remove)
                assertEquals(label, swap.strings("inn"), actual.swaps[swapIndex].add)
                assertEquals(label, swap.getInt("score"), actual.swaps[swapIndex].lineup.evaluation.score)
                assertTrue(actual.swaps[swapIndex].remove.none(input.locked::contains))
            }
        }
    }

    @Test
    fun codeRoundTripMatchesWebAndRejectsOtherSeasons() {
        val case = reference.getJSONObject("codes")
        val codec = TeamCode(catalog)
        val encoding = codec.encode(case.strings("lineup"))
        assertEquals(case.getJSONObject("encoded").getString("code"), encoding.code)
        assertEquals(case.getJSONObject("encoded").strings("skip").size, encoding.unmapped.size)
        val accepted = TeamImport.Success(case.getJSONObject("parsed").strings("ids"), 0)
        assertEquals(accepted, codec.decode(encoding.code))
        assertEquals(accepted, codec.decode(encoding.code.removeSuffix("TFTSet19").chunked(5).joinToString("\n")))
        assertEquals(TeamImport.WrongSeason("18"), codec.decode(encoding.code.replace("Set19", "Set18")))
        assertEquals(TeamImport.Invalid, codec.decode("02" + "0".repeat(30)))
        val mixed = codec.encode(catalog.heroes.filter { it.code != null }.take(12).map(Hero::id) + "unmapped")
        assertEquals(2, mixed.truncated)
        assertEquals(listOf("unmapped"), mixed.unmapped)
        val unknown = codec.decode("02fff${mixed.code.substring(5)}") as TeamImport.Success
        assertEquals(1, unknown.unknown)
    }

    @Test
    fun sessionRoundTripRetainsConfigurationAndDiscardedIdsAreFiltered() {
        val session = Session(
            Language.SIMPLIFIED, Mode.OWNED, collaboration = listOf("Taric", "Camille", "Ezreal"),
            owned = listOf("Ahri", "Vlad", "Smeech"), locked = setOf("Vlad"), stars = mapOf("Ahri" to 3),
            emblems = mapOf("KDA" to 2, "JZ" to 1), unlocked = setOf("Vlad"), extra = 2, template = "cla",
        )
        assertEquals(session, SessionJson.decode(SessionJson.encode(session), Language.ENGLISH).sanitized(catalog))
        val foreign = session.copy(owned = session.owned + "removed unit", locked = session.locked + "removed unit")
        assertEquals(session, foreign.sanitized(catalog))
    }

    @Test
    fun localizationFiltersAndCollaborationMatch() {
        assertEquals(listOf("Jax"), catalog.filter("武器大师", null, null).map(Hero::id))
        assertTrue(catalog.filter("jax", 4, null).any { it.id == "Jax" } == (catalog.heroById.getValue("Jax").cost == 4))
        assertTrue(catalog.filter("", null, "KDA").all { "KDA" in it.traits })
        assertTrue(catalog.compatibleCombinations(catalog.combinations.first()).contains(0))
        catalog.heroes.forEach { hero -> hero.traits.forEach { assertNotNull(catalog.traitById[it]) } }
    }

    private fun JSONObject.session(mode: Mode): Session {
        val emblems = getJSONArray("emblems")
        return Session(
            Language.ENGLISH, mode, strings("col"), getBoolean("noCol"), strings("owned"),
            strings("lockedOwned").toSet(), getJSONObject("stars").intMap(),
            List(emblems.length()) { emblems.getJSONObject(it).getString("trait") }.groupingBy { it }.eachCount(),
            strings("unlocked").toSet(), getInt("extra"),
        )
    }

    private fun String.strategy() = when (this) {
        "best" -> Strategy.RECOMMENDED
        "cheap" -> Strategy.ECONOMY
        "alt" -> Strategy.ALTERNATIVE
        else -> error("Unexpected reference strategy: $this")
    }
}
