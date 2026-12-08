package app.ninetraits.offline

import kotlinx.coroutines.ensureActive
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

data class TraitStatus(val trait: Trait, val count: Int)
data class Evaluation(val active: List<TraitStatus>, val near: List<TraitStatus>) {
    val score get() = active.size
}

enum class Strategy { RECOMMENDED, ECONOMY, ALTERNATIVE }
data class Lineup(val strategy: Strategy, val heroes: List<String>, val evaluation: Evaluation)
data class RankedCore(val core: Core, val preview: Int)
data class Swap(val remove: List<String>, val add: List<String>, val lineup: Lineup)
enum class OwnedStatus { EMPTY, OVER_CAPACITY, READY, NEED_MORE, NO_SOLUTION }

sealed interface Result {
    val timedOut: Boolean
    data class Templates(
        val order: List<RankedCore> = emptyList(),
        val selected: Core? = null,
        val lineups: List<Lineup> = emptyList(),
        override val timedOut: Boolean = false,
    ) : Result

    data class Owned(
        val current: Evaluation,
        val status: OwnedStatus,
        val lineups: List<Lineup> = emptyList(),
        val swaps: List<Swap> = emptyList(),
        override val timedOut: Boolean = false,
    ) : Result
}

class Optimizer(private val catalog: Catalog) {
    private val traits = catalog.traits.filter(Trait::scoring)
    private val traitIndex = traits.mapIndexed { index, trait -> trait.id to index }.toMap()
    private val collabIndex = traitIndex.getValue("COL")
    private val kdaIndex = traitIndex.getValue("KDA")
    private val thresholds = traits.map(Trait::min).toIntArray()
    private val contributions = catalog.heroes.associate { hero ->
        hero.id to hero.traits.mapNotNull(traitIndex::get).filter { it != collabIndex }.toIntArray()
    }

    suspend fun calculate(session: Session): Result {
        val budget = Budget(coroutineContext, 45_000)
        val round = Round(session)
        return if (session.mode == Mode.TEMPLATE) round.templates(budget) else round.owned(budget)
    }

    fun evaluate(heroes: List<String>, stars: Map<String, Int>, session: Session): Evaluation =
        Round(session).evaluate(heroes, stars)

    private data class Candidate(
        val additions: List<String>,
        val score: Int,
        val collab: Int,
        val locked: Int,
        val cost: Int,
        val lowerCostCount: Int,
    )

    private data class CoreResult(val core: Core, val options: List<Candidate>, val overlap: Int)
    private data class SearchKey(val core: List<String>, val stars: Map<String, Int>, val economy: Boolean)
    private data class Replacement(val excluded: List<String>, val kept: List<String>, val result: Candidate)

    private inner class Round(private val session: Session) {
        private val collaboration = if (session.collaborationEnabled) session.collaboration.toSet() else emptySet()
        private val pool = catalog.playable.filter { !it.unlockable || it.id in session.unlocked }
            .sortedWith(
                compareByDescending<Hero> { contributions.getValue(it.id).size + (if (it.id in collaboration) 1 else 0) }
                    .thenBy { it.unlockable }.thenBy { it.cost },
            )
        private val initial = IntArray(traits.size) { session.emblems[traits[it].id] ?: 0 }
        private val cache = mutableMapOf<SearchKey, List<Candidate>>()

        fun evaluate(heroes: List<String>, stars: Map<String, Int>): Evaluation {
            val counts = initial.copyOf()
            for (id in heroes) {
                contributions.getValue(id).forEach { counts[it] += weight(id, it, stars) }
                if (id in collaboration) counts[collabIndex]++
            }
            val active = mutableListOf<TraitStatus>()
            val near = mutableListOf<TraitStatus>()
            for ((index, trait) in traits.withIndex()) {
                val count = counts[index]
                if (count >= trait.min) active.add(TraitStatus(trait, count))
                else if (count > 0 && count == trait.min - 1) near.add(TraitStatus(trait, count))
            }
            return Evaluation(active, near)
        }

        fun templates(budget: Budget): Result.Templates {
            if (!session.skipCollaboration && !session.collaborationEnabled) return Result.Templates()
            val completed = mutableListOf<CoreResult>()
            var timedOut = false
            try {
                for (core in catalog.cores) {
                    budget.verify()
                    val options = search(core.heroes, core.stars, false, budget)
                    if (options.isNotEmpty()) {
                        completed.add(CoreResult(core, options, core.heroes.count { it in collaboration }))
                    }
                }
            } catch (_: Deadline) {
                timedOut = true
            }
            val order = completed.sortedWith(
                compareByDescending<CoreResult> { minOf(it.options.first().score, TARGET) }
                    .thenByDescending { it.options.first().collab }.thenBy { it.options.first().locked }
                    .thenByDescending { it.overlap }.thenByDescending { it.options.first().score },
            )
            val current = order.find { it.core.id == session.template } ?: order.firstOrNull()
            var lineups = emptyList<Lineup>()
            if (current != null) {
                lineups = listOf(lineup(Strategy.RECOMMENDED, current.core.heroes, current.core.stars, current.options.first()))
                try {
                    lineups = cards(current.core.heroes, current.core.stars, current.options, budget)
                } catch (_: Deadline) {
                    timedOut = true
                }
            }
            return Result.Templates(
                order.map { RankedCore(it.core, it.options.first().score) }, current?.core, lineups, timedOut,
            )
        }

        fun owned(budget: Budget): Result.Owned {
            val board = session.owned
            val current = evaluate(board, session.stars)
            if (board.isEmpty()) return Result.Owned(current, OwnedStatus.EMPTY)
            if (board.size > session.capacity) return Result.Owned(current, OwnedStatus.OVER_CAPACITY)

            var lineups = listOf(Lineup(Strategy.RECOMMENDED, board, current))
            var swaps = emptyList<Swap>()
            var timedOut = false
            try {
                val best = search(board, session.stars, false, budget)
                if (best.isNotEmpty()) {
                    lineups = listOf(lineup(Strategy.RECOMMENDED, board, session.stars, best.first()))
                    lineups = cards(board, session.stars, best, budget)
                }
                if (lineups.first().evaluation.score < TARGET) {
                    val replacement = replacements(budget.shorter(4_000))
                    swaps = replacement.first
                    timedOut = replacement.second
                }
            } catch (_: Deadline) {
                timedOut = true
            }
            val status = when {
                lineups.first().evaluation.score >= TARGET || swaps.isNotEmpty() -> OwnedStatus.READY
                board.size < session.capacity - 4 -> OwnedStatus.NEED_MORE
                else -> OwnedStatus.NO_SOLUTION
            }
            return Result.Owned(current, status, lineups, swaps, timedOut)
        }

        private fun lineup(kind: Strategy, core: List<String>, stars: Map<String, Int>, candidate: Candidate): Lineup {
            val heroes = core + candidate.additions
            return Lineup(kind, heroes, evaluate(heroes, stars))
        }

        private fun cards(
            core: List<String>, stars: Map<String, Int>, best: List<Candidate>, budget: Budget,
        ): List<Lineup> {
            val main = best.first()
            val budgetPick = search(core, stars, true, budget).firstOrNull()
            val alternate = best.withIndex().sortedWith(
                compareByDescending<IndexedValue<Candidate>> { minOf(it.value.score, TARGET) }
                    .thenByDescending { it.value.collab }.thenBy { it.value.locked }
                    .thenBy { it.value.additions.count(main.additions::contains) }.thenBy { it.index },
            ).firstOrNull {
                it.value.additions != main.additions && it.value.additions != budgetPick?.additions
            }?.value
            return listOf(Strategy.RECOMMENDED to main, Strategy.ECONOMY to budgetPick, Strategy.ALTERNATIVE to alternate)
                .mapNotNull { (kind, candidate) ->
                    candidate?.takeIf { minOf(it.score, TARGET) >= minOf(main.score, TARGET) }
                        ?.let { kind to it }
                }
                .distinctBy { it.second.additions }
                .map { (kind, candidate) -> lineup(kind, core, stars, candidate) }
        }

        private fun replacements(budget: Budget): Pair<List<Swap>, Boolean> {
            val movable = session.owned.filterNot(session.locked::contains)
            val found = mutableListOf<Replacement>()
            var timedOut = false
            val chosen = mutableListOf<String>()

            fun visit(from: Int, remaining: Int) {
                budget.verify()
                if (remaining == 0) {
                    val kept = session.owned.filterNot(chosen::contains)
                    val candidate = search(kept, session.stars, false, budget).firstOrNull {
                        it.score >= TARGET && it.additions.none(chosen::contains)
                    }
                    if (candidate != null) found.add(Replacement(chosen.toList(), kept, candidate))
                    return
                }
                for (index in from..movable.size - remaining) {
                    chosen.add(movable[index])
                    visit(index + 1, remaining - 1)
                    chosen.removeAt(chosen.lastIndex)
                }
            }

            try {
                for (size in 1..minOf(3, movable.size)) {
                    visit(0, size)
                    if (found.isNotEmpty()) break
                }
            } catch (_: Deadline) {
                timedOut = true
            }
            return found.sortedWith(
                compareBy<Replacement> { it.excluded.size }.thenBy { it.result.additions.size }
                    .thenBy { it.result.locked }.thenByDescending { it.result.collab }
                    .thenBy { it.result.cost }.thenByDescending { it.result.score },
            ).take(4).map {
                Swap(
                    it.excluded, it.result.additions,
                    lineup(Strategy.RECOMMENDED, it.kept, session.stars, it.result),
                )
            } to timedOut
        }

        private fun search(core: List<String>, stars: Map<String, Int>, economy: Boolean, budget: Budget): List<Candidate> =
            cache.getOrPut(SearchKey(core, stars, economy)) { enumerate(core, stars, economy, budget) }

        private fun enumerate(
            core: List<String>, stars: Map<String, Int>, economy: Boolean, budget: Budget,
        ): List<Candidate> {
            budget.verify()
            val slots = minOf(session.capacity - core.size, 4)
            val options = pool.filterNot { it.id in core }
            if (slots < 0 || slots > options.size) return emptyList()

            val counts = initial.copyOf()
            var active = thresholds.indices.count { counts[it] >= thresholds[it] }
            fun bump(index: Int, amount: Int) {
                val wasActive = counts[index] >= thresholds[index]
                counts[index] += amount
                val isActive = counts[index] >= thresholds[index]
                if (wasActive != isActive) active += if (isActive) 1 else -1
            }
            fun vector(id: String): IntArray {
                val base = contributions.getValue(id)
                return if (id in collaboration) base + collabIndex else base
            }
            for (id in core) vector(id).forEach { bump(it, weight(id, it, stars)) }
            val vectors = options.map { vector(it.id) }
            val weights = options.mapIndexed { index, hero ->
                vectors[index].map { weight(hero.id, it, stars) }.toIntArray()
            }
            val maxContribution = vectors.maxOfOrNull(IntArray::size) ?: 0
            val lockedCount = core.count { catalog.heroById.getValue(it).unlockable && it !in session.unlocked }
            val baseCost = core.sumOf { catalog.heroById.getValue(it).cost }
            val leaders = ArrayList<Candidate>(CANDIDATE_BUFFER)
            val chosen = IntArray(slots)

            fun compare(score: Int, collab: Int, cost: Int, low: Int, other: Candidate): Int {
                var result = minOf(other.score, TARGET).compareTo(minOf(score, TARGET))
                if (result == 0) result = other.collab.compareTo(collab)
                if (result == 0) result = lockedCount.compareTo(other.locked)
                if (result == 0) result = if (economy) cost.compareTo(other.cost) else low.compareTo(other.lowerCostCount)
                if (result == 0) result = other.score.compareTo(score)
                if (result == 0 && !economy) result = cost.compareTo(other.cost)
                return result
            }

            fun visit(from: Int, depth: Int, cost: Int, low: Int) {
                budget.tick()
                val remaining = slots - depth
                if (remaining > 0 && leaders.size == CANDIDATE_BUFFER &&
                    compare(active + maxContribution * remaining, 1, cost + remaining, low, leaders.last()) >= 0
                ) return
                if (remaining == 0) {
                    val collab = if (counts[collabIndex] >= thresholds[collabIndex]) 1 else 0
                    val insert = leaders.indexOfFirst { compare(active, collab, cost, low, it) < 0 }
                    if (insert < 0 && leaders.size == CANDIDATE_BUFFER) return
                    val entry = Candidate(chosen.map { options[it].id }, active, collab, lockedCount, cost, low)
                    leaders.add(if (insert < 0) leaders.size else insert, entry)
                    if (leaders.size > CANDIDATE_BUFFER) leaders.removeAt(leaders.lastIndex)
                    return
                }
                for (index in from..options.size - remaining) {
                    val vector = vectors[index]
                    val weight = weights[index]
                    for (i in vector.indices) bump(vector[i], weight[i])
                    chosen[depth] = index
                    val price = options[index].cost
                    visit(index + 1, depth + 1, cost + price, low + if (price <= 2) 1 else 0)
                    for (i in vector.indices) bump(vector[i], -weight[i])
                }
            }

            visit(0, 0, baseCost, 0)
            return leaders.take(RESULTS_RETAINED)
        }

        private fun weight(id: String, trait: Int, stars: Map<String, Int>) =
            if (trait == kdaIndex) stars[id] ?: 1 else 1
    }

    private class Deadline : RuntimeException()

    private class Budget(
        private val context: CoroutineContext,
        private val deadline: Long,
        private var visits: Int,
    ) {
        constructor(context: CoroutineContext, milliseconds: Long) :
            this(context, System.nanoTime() + milliseconds * 1_000_000, 0)

        fun shorter(milliseconds: Long) =
            Budget(context, minOf(deadline, System.nanoTime() + milliseconds * 1_000_000), 0)

        fun tick() {
            if ((++visits and 1023) == 0) verify()
        }

        fun verify() {
            context.ensureActive()
            if (System.nanoTime() >= deadline) throw Deadline()
        }
    }

    private companion object {
        const val CANDIDATE_BUFFER = 14
        const val RESULTS_RETAINED = 12
    }
}
