package app.ninetraits.offline

private const val CODE_CAPACITY = 10

sealed interface TeamImport {
    data object Invalid : TeamImport
    data class WrongSeason(val season: String) : TeamImport
    data class Success(val heroes: List<String>, val unknown: Int) : TeamImport
}

data class TeamExport(val code: String, val unmapped: List<String>, val truncated: Int)

class TeamCode(private val catalog: Catalog) {
    private val pattern = Regex("02([0-9a-f]{30})(?:TFTSet(\\d+))?", RegexOption.IGNORE_CASE)

    fun decode(input: String): TeamImport {
        val match = pattern.matchEntire(input.filterNot(Char::isWhitespace)) ?: return TeamImport.Invalid
        val season = match.groupValues[2]
        if (season.isNotEmpty() && season != catalog.season.toString()) return TeamImport.WrongSeason(season)
        val tokens = match.groupValues[1].chunked(3).map { it.toInt(16) }.filter { it != 0 }
        val heroes = tokens.mapNotNull { catalog.heroByCode[it]?.id }.distinct()
        return if (heroes.isEmpty()) TeamImport.Invalid else TeamImport.Success(
            heroes = heroes,
            unknown = tokens.count { it !in catalog.heroByCode },
        )
    }

    fun encode(heroes: List<String>): TeamExport {
        val unique = heroes.distinct()
        val codes = unique.mapNotNull { catalog.heroById[it]?.code }
        val content = codes.take(CODE_CAPACITY).joinToString("") { it.toString(16).padStart(3, '0') }
        return TeamExport(
            code = "02${content.padEnd(3 * CODE_CAPACITY, '0')}TFTSet${catalog.season}",
            unmapped = unique.filter { catalog.heroById[it]?.code == null },
            truncated = (codes.size - CODE_CAPACITY).coerceAtLeast(0),
        )
    }
}
