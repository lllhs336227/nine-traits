@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.ninetraits.offline

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun RosterPage(model: PlannerViewModel, session: Session) {
    val words = LocalWords.current
    var query by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableStateOf<Int?>(null) }
    var trait by rememberSaveable { mutableStateOf<String?>(null) }
    val catalog = model.catalog
    val visible = remember(query, cost, trait, catalog) { catalog.filter(query, cost, trait) }
    LazyColumn(
        Modifier.fillMaxSize().testTag("roster-page"),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 7.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            PanelCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        SectionHeading(words.owned)
                        Text(
                            words.filled(session.owned.size, session.capacity),
                            color = if (session.owned.size > session.capacity) Peach else Muted,
                            modifier = Modifier.testTag("owned-count"),
                        )
                    }
                    if (session.owned.isNotEmpty()) TextButton(model::clearOwned) { Text(words.clear) }
                }
                if (session.owned.isNotEmpty()) {
                    for (id in session.owned) {
                        OwnedHero(catalog.heroById.getValue(id), session, model)
                    }
                }
            }
        }
        item {
            HeroFilters(catalog, query, { query = it }, cost, { cost = it }, trait, { trait = it }, allCosts = true)
        }
        if (visible.isEmpty()) item { Text(words.noMatches, color = Muted, modifier = Modifier.padding(vertical = 12.dp)) }
        items(visible, key = Hero::id) { hero ->
            HeroTile(
                hero, catalog, selected = hero.id in session.owned,
                locked = hero.cost < 7 && hero.unlockable && hero.id !in session.unlocked,
                onSelect = { model.toggleOwned(hero.id) },
            )
        }
    }
}

@Composable
private fun OwnedHero(hero: Hero, session: Session, model: PlannerViewModel) {
    val words = LocalWords.current
    val language = LocalLanguage.current
    Column(
        Modifier.fillMaxWidth().testTag("owned-${hero.id}"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            HeroPortrait(hero, 32.dp)
            Text(hero.names[language], fontWeight = FontWeight.SemiBold)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(
                selected = hero.id in session.locked, onClick = { model.toggleLock(hero.id) },
                modifier = Modifier.testTag("lock-${hero.id}"),
                label = { Text(if (hero.id in session.locked) words.locked else words.lock) },
            )
            if ("KDA" in hero.traits) {
                FilterChip(
                    selected = (session.stars[hero.id] ?: 1) > 1, onClick = { model.cycleStars(hero.id) },
                    modifier = Modifier.testTag("star-${hero.id}"),
                    label = { Text("${session.stars[hero.id] ?: 1}★") },
                )
            }
            TextButton({ model.removeOwned(hero.id) }) { Text(words.remove) }
        }
    }
}

@Composable
private fun HeroFilters(
    catalog: Catalog,
    query: String,
    onQuery: (String) -> Unit,
    cost: Int?,
    onCost: (Int?) -> Unit,
    trait: String?,
    onTrait: (String?) -> Unit,
    allCosts: Boolean,
) {
    val words = LocalWords.current
    val language = LocalLanguage.current
    var selectTrait by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        OutlinedTextField(
            query, onQuery, Modifier.fillMaxWidth().testTag("hero-search"),
            label = { Text(words.search) }, singleLine = true,
            trailingIcon = if (query.isNotEmpty()) {
                { TextButton({ onQuery("") }) { Text(words.clear) } }
            } else null,
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            val costs = listOf(null, 1, 2, 3, 4, 5) + if (allCosts) listOf(7) else emptyList()
            for (option in costs) {
                FilterChip(
                    selected = cost == option, onClick = { onCost(option) },
                    label = { Text(option?.let(words::fee) ?: words.all) },
                )
            }
        }
        OutlinedButton({ selectTrait = true }) {
            Text(trait?.let { catalog.traitById.getValue(it).names[language] } ?: words.filterTrait)
        }
        DropdownMenu(expanded = selectTrait, onDismissRequest = { selectTrait = false }) {
            DropdownMenuItem({ Text(words.all) }, onClick = { onTrait(null); selectTrait = false })
            for (option in catalog.traits) {
                DropdownMenuItem({ Text(option.names[language]) }, onClick = { onTrait(option.id); selectTrait = false })
            }
        }
    }
}

@Composable
private fun HeroTile(hero: Hero, catalog: Catalog, selected: Boolean, locked: Boolean, onSelect: () -> Unit) {
    val words = LocalWords.current
    val language = LocalLanguage.current
    Surface(
        onClick = onSelect, modifier = Modifier.fillMaxWidth().testTag("hero-${hero.id}"),
        color = if (selected) Raised else Panel, shape = RoundedCornerShape(15.dp),
        border = BorderStroke(1.dp, if (selected) Peach else Border),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            HeroPortrait(hero, 42.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(hero.names[language], fontWeight = FontWeight.SemiBold)
                Text(
                    (listOf(words.fee(hero.cost)) + hero.traits.map { catalog.traitById.getValue(it).names[language] })
                        .joinToString(" · "),
                    color = Muted, style = MaterialTheme.typography.bodySmall,
                )
            }
            if (locked) Label(words.needsUnlock, Peach)
            if (selected) Text("✓", color = Peach, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun CollaborationDialog(model: PlannerViewModel, session: Session, close: () -> Unit) {
    val words = LocalWords.current
    val language = LocalLanguage.current
    val catalog = model.catalog
    var query by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableStateOf<Int?>(null) }
    var trait by rememberSaveable { mutableStateOf<String?>(null) }
    val visible = remember(query, cost, trait, catalog) { catalog.filter(query, cost, trait, regularOnly = true) }
    val combos = remember(session.collaboration, catalog) { catalog.compatibleCombinations(session.collaboration) }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(horizontal = 12.dp, vertical = 18.dp).widthIn(max = 600.dp).fillMaxWidth().fillMaxHeight(.91f),
            shape = RoundedCornerShape(24.dp),
        ) {
            Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 14.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        SectionHeading(words.chooseCollaboration)
                        Text("${session.collaboration.size} / 6", color = Mint)
                    }
                    TextButton(close) { Text(words.done) }
                }
                LazyColumn(
                    Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                ) {
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (id in session.collaboration) {
                                val hero = catalog.heroById.getValue(id)
                                HeroLabel(hero, "${hero.names[language]} ×", Peach) {
                                    model.toggleCollaboration(id)
                                }
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton({ model.skipCollaboration(); close() }) { Text(words.skip) }
                            if (session.collaboration.isNotEmpty()) TextButton(model::clearCollaboration) { Text(words.clear) }
                        }
                        HeroFilters(catalog, query, { query = it }, cost, { cost = it }, trait, { trait = it }, allCosts = false)
                    }
                    if (session.collaboration.isNotEmpty() && combos.isEmpty()) item {
                        Text(words.collaborationNone, color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    items(combos, key = { "combo-$it" }) { index ->
                        if (catalog.combinations[index] != session.collaboration) {
                            OutlinedButton({ model.useCombination(index); close() }, Modifier.fillMaxWidth()) {
                                val summary = catalog.combinations[index].joinToString(" · ") { catalog.heroById.getValue(it).names[language] }
                                Text("#${index + 1}  $summary")
                            }
                        }
                    }
                    if (visible.isEmpty()) item { Text(words.noMatches, color = Muted) }
                    items(visible, key = Hero::id) { hero ->
                        HeroTile(
                            hero, catalog, selected = hero.id in session.collaboration,
                            locked = hero.unlockable && hero.id !in session.unlocked,
                        ) { model.toggleCollaboration(hero.id) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsPage(model: PlannerViewModel, session: Session) {
    val words = LocalWords.current
    val language = LocalLanguage.current
    var showEmblems by rememberSaveable { mutableStateOf(false) }
    var showUnlocks by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 7.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        item {
            PanelCard {
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        SectionHeading(words.population)
                        Text("${session.capacity}  (+${session.extra})", color = Mint)
                    }
                    OutlinedButton({ model.setExtra(session.extra - 1) }, enabled = session.extra > 0) { Text("−") }
                    Button({ model.setExtra(session.extra + 1) }, enabled = session.extra < MAX_EXTRA) { Text("+") }
                }
            }
        }
        item {
            PanelCard {
                SettingsToggle("${words.emblems} · ${session.emblems.values.sum()}", showEmblems) { showEmblems = !showEmblems }
                if (showEmblems) {
                    if (session.emblems.isNotEmpty()) TextButton(model::clearEmblems) { Text(words.clear) }
                    for (trait in model.catalog.emblems) {
                        val count = session.emblems[trait.id] ?: 0
                        Row(
                            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(trait.names[language], Modifier.weight(1f))
                            TextButton({ model.changeEmblem(trait.id, -1) }, enabled = count > 0) { Text("−") }
                            Text("$count", color = if (count > 0) Peach else Muted)
                            TextButton({ model.changeEmblem(trait.id, 1) }) { Text("+") }
                        }
                    }
                } else if (session.emblems.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        for ((id, count) in session.emblems) {
                            Label("${model.catalog.traitById.getValue(id).names[language]} ×$count", Peach)
                        }
                    }
                }
            }
        }
        item {
            PanelCard {
                SettingsToggle("${words.unlocks} · ${session.unlocked.size}", showUnlocks) { showUnlocks = !showUnlocks }
                if (showUnlocks) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (hero in model.catalog.unlockable) {
                            FilterChip(
                                selected = hero.id in session.unlocked, onClick = { model.toggleUnlocked(hero.id) },
                                leadingIcon = { HeroPortrait(hero, 22.dp) },
                                label = { Text(hero.names[language], color = feeColor(hero.cost)) },
                            )
                        }
                    }
                }
            }
        }
        item {
            PanelCard {
                SectionHeading(words.languageTitle)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (option in Language.entries) {
                        FilterChip(
                            selected = option == session.language, onClick = { model.setLanguage(option) },
                            modifier = Modifier.testTag("language-${option.name}"),
                            label = { Text(option.label) },
                        )
                    }
                }
            }
        }
        item {
            PanelCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        SectionHeading(words.dataset)
                        Text("Set ${model.catalog.season}", color = Muted)
                    }
                    OutlinedButton(model::newRound, Modifier.testTag("new-round")) { Text(words.newRound) }
                }
            }
        }
    }
}

@Composable
private fun SettingsToggle(title: String, expanded: Boolean, toggle: () -> Unit) {
    val words = LocalWords.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { SectionHeading(title) }
        TextButton(toggle) { Text(if (expanded) words.close else words.say("展開", "展开", "Show")) }
    }
}
