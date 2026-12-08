@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.ninetraits.offline

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow

internal val LocalLanguage = staticCompositionLocalOf { Language.ENGLISH }
internal val LocalWords = staticCompositionLocalOf { Words(Language.ENGLISH) }

private enum class Page { PLAN, HEROES, SETTINGS }
private enum class Sheet { COLLABORATION, IMPORT }

@Composable
fun PlannerScreen(model: PlannerViewModel, session: Session?, computed: Computation?, copy: (String) -> Unit) {
    if (session == null) {
        Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    val words = remember(session.language) { Words(session.language) }
    CompositionLocalProvider(LocalLanguage provides session.language, LocalWords provides words) {
        var page by rememberSaveable { mutableStateOf(Page.PLAN) }
        var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
        val selectedResult = computed?.takeIf { it.input == session.copy(language = Language.ENGLISH) }?.result
        val notice = remember { SnackbarHostState() }
        val focus = LocalFocusManager.current
        LaunchedEffect(model, words) {
            model.noticeEvents.receiveAsFlow().collectLatest { event ->
                if (notice.showSnackbar(event.text, words.undo.takeIf { event.undo }, true, SnackbarDuration.Short)
                    == SnackbarResult.ActionPerformed
                ) model.undo()
            }
        }
        BackHandler(sheet == null && page != Page.PLAN) { focus.clearFocus(); page = Page.PLAN }
        Scaffold(
            snackbarHost = { SnackbarHost(notice, Modifier.imePadding()) },
            bottomBar = {
                NavigationBar(containerColor = Panel, tonalElevation = 0.dp) {
                    for ((index, item) in Page.entries.withIndex()) {
                        val title = when (item) {
                            Page.PLAN -> words.overview
                            Page.HEROES -> words.heroes
                            Page.SETTINGS -> words.settings
                        }
                        NavigationBarItem(
                            selected = page == item,
                            onClick = { focus.clearFocus(); page = item },
                            modifier = Modifier.testTag("nav-${item.name}"),
                            icon = { NavigationGlyph(index) },
                            label = { Text(title) },
                        )
                    }
                }
            },
        ) { safe ->
            Box(Modifier.fillMaxSize().padding(safe).imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                    Header(
                        title = when (page) {
                            Page.PLAN -> words.appName
                            Page.HEROES -> words.heroes
                            Page.SETTINGS -> words.settings
                        },
                        onImport = { sheet = Sheet.IMPORT },
                    )
                    when (page) {
                        Page.PLAN -> PlanPage(model, session, selectedResult, {
                            model.openCollaboration()
                            sheet = Sheet.COLLABORATION
                        }, { page = Page.HEROES }, copy)
                        Page.HEROES -> RosterPage(model, session)
                        Page.SETTINGS -> SettingsPage(model, session)
                    }
                }
            }
        }
        when (sheet) {
            Sheet.COLLABORATION -> CollaborationDialog(model, session) { sheet = null }
            Sheet.IMPORT -> ImportDialog(onDismiss = { sheet = null }) { raw ->
                val error = model.importCode(raw)
                if (error == null) {
                    sheet = null
                    page = Page.PLAN
                }
                error
            }
            null -> Unit
        }
    }
}

@Composable
private fun NavigationGlyph(index: Int) {
    val color = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(23.dp)) {
        val unit = size.width / 24f
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
            color, Offset(x1 * unit, y1 * unit), Offset(x2 * unit, y2 * unit), 1.8f * unit, StrokeCap.Round,
        )
        when (index) {
            0 -> {
                line(3f, 19f, 21f, 19f)
                line(6f, 15f, 6f, 10f)
                line(12f, 15f, 12f, 5f)
                line(18f, 15f, 18f, 8f)
            }
            1 -> {
                drawCircle(color, 3.2f * unit, Offset(12f * unit, 8f * unit), style = Stroke(1.8f * unit))
                drawArc(color, 202f, 136f, false, Offset(5f * unit, 13f * unit),
                    androidx.compose.ui.geometry.Size(14f * unit, 12f * unit), style = Stroke(1.8f * unit))
                line(7f, 17f, 5f, 20f)
                line(17f, 17f, 19f, 20f)
            }
            else -> {
                line(4f, 7f, 20f, 7f)
                line(4f, 12f, 20f, 12f)
                line(4f, 17f, 20f, 17f)
                line(9f, 5f, 9f, 9f)
                line(15f, 10f, 15f, 14f)
                line(10f, 15f, 10f, 19f)
            }
        }
    }
}

@Composable
private fun Header(title: String, onImport: () -> Unit) {
    val words = LocalWords.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AppMark()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("TFT SET 19", color = Mint, fontSize = 10.sp, fontFamily = FontFamily.Monospace, letterSpacing = 2.sp)
        }
        TextButton(onImport, Modifier.testTag("import-open")) { Text(words.importCode) }
    }
}

@Composable
private fun PlanPage(
    model: PlannerViewModel,
    session: Session,
    result: Result?,
    chooseCollaboration: () -> Unit,
    chooseHeroes: () -> Unit,
    copy: (String) -> Unit,
) {
    val words = LocalWords.current
    val state = rememberLazyListState()
    LazyColumn(
        Modifier.testTag("plan-page").fillMaxSize(), state = state,
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 7.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        item {
            ModeSelector(session.mode, model::setMode)
        }
        item {
            CollaborationStrip(session, model.catalog, chooseCollaboration, model::skipCollaboration)
        }
        if (result == null) {
            item {
                PanelCard {
                    Text(words.computing, color = Muted)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
        if (result?.timedOut == true) item {
            PanelCard {
                Text(words.timedOut, color = Peach)
                OutlinedButton(model::retryCalculation) { Text(words.retry) }
            }
        }
        when (result) {
            is Result.Templates -> {
                if (result.selected == null && !result.timedOut) item {
                    EmptyPlan(words.lowCount, words.chooseOrSkip, words.chooseCollaboration, chooseCollaboration)
                }
                if (result.selected != null) {
                    item { TemplatePicker(model, result) }
                    for ((index, lineup) in result.lineups.withIndex()) item(key = "template-$index") {
                        LineupCard(model, session, lineup, copy, core = result.selected.heroes, stars = result.selected.stars)
                    }
                    item { ReferenceSection(model, session, copy) }
                }
            }
            is Result.Owned -> {
                when (result.status) {
                    OwnedStatus.EMPTY -> item {
                        EmptyPlan(words.owned, words.selectToBegin, words.chooseHeroes, chooseHeroes)
                    }
                    else -> {
                        item {
                            PanelCard {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        SectionHeading(words.current)
                                        Text(words.filled(session.owned.size, session.capacity), color = Muted)
                                    }
                                    Score(result.current.score)
                                }
                                TraitSummary(result.current)
                                if (result.status == OwnedStatus.OVER_CAPACITY) Text(words.overCapacity, color = Peach)
                                OutlinedButton(chooseHeroes) { Text(words.chooseHeroes) }
                            }
                        }
                        if (result.status == OwnedStatus.NEED_MORE) item { Text(words.needMore, color = Muted) }
                        if (result.status == OwnedStatus.NO_SOLUTION && !result.timedOut) item {
                            PanelCard {
                                Text(words.noSolution)
                                if (session.locked.isNotEmpty()) TextButton(model::unlockAll) { Text(words.unlockAll) }
                            }
                        }
                        for ((index, swap) in result.swaps.withIndex()) item(key = "swap-$index") {
                            LineupCard(model, session, swap.lineup, copy, swap = swap)
                        }
                        if (result.swaps.isEmpty()) for ((index, lineup) in result.lineups.withIndex()) item(key = "owned-$index") {
                            LineupCard(model, session, lineup, copy)
                        }
                    }
                }
            }
            null -> Unit
        }
    }
}

@Composable
internal fun PanelCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), color = Panel, shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, Border)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp), content = content)
    }
}

@Composable
internal fun SectionHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun ModeSelector(mode: Mode, choose: (Mode) -> Unit) {
    val words = LocalWords.current
    Row(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (option in Mode.entries) {
            val selected = mode == option
            Surface(
                selected = selected, onClick = { choose(option) },
                modifier = Modifier.weight(1f).testTag("mode-${option.name}"),
                color = if (selected) Peach else Panel, contentColor = if (selected) Ink else Muted,
                shape = RoundedCornerShape(14.dp),
            ) {
                Box(Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Text(if (option == Mode.TEMPLATE) words.template else words.owned, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun CollaborationStrip(session: Session, catalog: Catalog, edit: () -> Unit, skip: () -> Unit) {
    val words = LocalWords.current
    PanelCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionHeading(words.collaboration)
                Text(
                    if (session.skipCollaboration) words.skipped else "${session.collaboration.size} / 6",
                    color = if (session.collaborationEnabled) Mint else Muted, fontSize = 13.sp,
                )
            }
            if (!session.skipCollaboration) TextButton(skip, Modifier.testTag("skip-collaboration")) { Text(words.skip) }
            OutlinedButton(edit, Modifier.testTag("edit-collaboration")) { Text(words.settings) }
        }
        if (session.collaboration.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                for (id in session.collaboration) HeroLabel(catalog.heroById.getValue(id), color = Mint)
            }
        }
    }
}

@Composable
private fun EmptyPlan(title: String, text: String, button: String, action: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(25.dp)).background(RoundedPlanColor),
    ) {
        Canvas(Modifier.align(Alignment.TopEnd).size(118.dp)) {
            val origin = Offset(size.width * .91f, size.height * .24f)
            for (radius in listOf(.19f, .36f, .53f)) {
                drawCircle(Mint.copy(alpha = .16f), size.width * radius, origin, style = Stroke(1.2.dp.toPx()))
            }
            drawCircle(Peach.copy(alpha = .7f), 3.dp.toPx(), Offset(size.width * .57f, size.height * .35f))
        }
        Column(Modifier.padding(21.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(text, color = Muted, style = MaterialTheme.typography.bodyMedium)
            Button(action) { Text(button) }
        }
    }
}

private val RoundedPlanColor = Color(0xFF213232)

@Composable
private fun TemplatePicker(model: PlannerViewModel, result: Result.Templates) {
    val current = result.selected ?: return
    val language = LocalLanguage.current
    val words = LocalWords.current
    val families = model.catalog.families
    val orderedFamilies = result.order.mapNotNull { ranked -> families.find { ranked.core.id in it.variants } }.distinct()
    val chosen = orderedFamilies.first { current.id in it.variants }
    PanelCard {
        SectionHeading(words.template)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            for (family in orderedFamilies) {
                val best = result.order.first { it.core.id in family.variants }
                FilterChip(
                    selected = family == chosen, onClick = { model.setTemplate(best.core.id) },
                    label = { Text("${family.names[language]} · ${best.preview}/9") },
                )
            }
        }
        if (chosen.variants.size > 1) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                for (variant in result.order.filter { it.core.id in chosen.variants }) {
                    val hero = model.catalog.heroById.getValue(variant.core.heroes.last())
                    FilterChip(
                        selected = variant.core.id == current.id, onClick = { model.setTemplate(variant.core.id) },
                        leadingIcon = { HeroPortrait(hero, 22.dp) },
                        label = { Text(hero.names[language]) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LineupCard(
    model: PlannerViewModel,
    session: Session,
    lineup: Lineup,
    copy: (String) -> Unit,
    core: List<String> = emptyList(),
    stars: Map<String, Int> = session.stars,
    swap: Swap? = null,
) {
    val words = LocalWords.current
    val language = LocalLanguage.current
    val title = if (swap != null) words.swapTitle(swap.remove.size) else when (lineup.strategy) {
        Strategy.RECOMMENDED -> words.recommended
        Strategy.ECONOMY -> words.economy
        Strategy.ALTERNATIVE -> words.alternative
    }
    PanelCard(Modifier.testTag("lineup-card")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionHeading(title)
                Text(words.formulaNeeds(lineup.heroes.count { it !in session.owned }), color = Muted)
            }
            Score(lineup.evaluation.score)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (index in 1..TARGET) {
                Box(
                    Modifier.weight(1f).height(4.dp)
                        .background(if (index <= lineup.evaluation.score) Peach else Border, RoundedCornerShape(4.dp)),
                )
            }
        }
        if (swap != null) {
            for ((label, ids, color) in listOf(Triple(words.swapOut, swap.remove, Peach), Triple(words.swapIn, swap.add, Mint))) {
                Text(label, color = color, style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (id in ids) HeroLabel(model.catalog.heroById.getValue(id), color = color)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (id in lineup.heroes) {
                val hero = model.catalog.heroById.getValue(id)
                val suffix = buildString {
                    if (hero.unlockable && id !in session.unlocked && hero.cost < 7) append(" · ${words.needsUnlock}")
                    if ((stars[id] ?: 1) > 1) append(" ${stars[id]}★")
                    if (session.collaborationEnabled && id in session.collaboration) append(" · ${words.collaboration}")
                }
                val name = "${if (id in session.owned) "✓ " else ""}${hero.names[language]}$suffix"
                HeroLabel(hero, name, if (id in core) Peach else feeColor(hero.cost)) {
                    model.toggleOwned(id)
                }
            }
        }
        TraitSummary(lineup.evaluation)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ model.copyCode(lineup.heroes, copy) }, Modifier.testTag("copy-code")) { Text(words.copyCode) }
            if (swap != null) Button({ model.applySwap(swap) }) { Text(words.applySwap) }
        }
    }
}

@Composable
private fun ReferenceSection(model: PlannerViewModel, session: Session, copy: (String) -> Unit) {
    val words = LocalWords.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    PanelCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionHeading(words.seeReferences) }
            TextButton({ expanded = !expanded }) {
                Text(if (expanded) words.close else words.say("展開", "展开", "Show"))
            }
        }
        if (expanded) {
            val bestHits = model.catalog.references.maxOf { it.matches.count(session.collaboration::contains) }
            val titles = listOf(
                words.say("古典編舞阿璃組", "古典编舞阿狸组", "Classical Ahri"),
                words.say("巴德與賈克斯爵士組", "巴德与贾克斯爵士组", "Bard & Jax Jazz"),
                words.say("路西恩古典組", "卢锡安古典组", "Lucian Classical"),
            )
            for ((index, reference) in model.catalog.references.withIndex()) {
                val hits = reference.matches.count(session.collaboration::contains)
                SectionHeading(titles[index])
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (id in reference.heroes) HeroLabel(model.catalog.heroById.getValue(id))
                }
                if (hits > 0) Text(words.matched(hits), color = if (hits == bestHits) Mint else Muted)
                OutlinedButton({ model.copyCode(reference.heroes, copy) }) { Text(words.copyCode) }
            }
        }
    }
}

@Composable
private fun Score(score: Int) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("$score", style = MaterialTheme.typography.headlineLarge, color = Peach, fontWeight = FontWeight.Bold)
        Text("/9", modifier = Modifier.padding(bottom = 6.dp), fontFamily = FontFamily.Monospace, color = Muted)
    }
}

@Composable
internal fun Label(text: String, color: Color, action: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(9.dp)
    val interaction = if (action == null) Modifier else Modifier.clickable(role = Role.Button, onClick = action)
    Text(
        text, modifier = Modifier.background(color.copy(alpha = .12f), shape).then(interaction)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun TraitSummary(evaluation: Evaluation) {
    val words = LocalWords.current
    val language = LocalLanguage.current
    for ((title, traits, color) in listOf(Triple(words.active, evaluation.active, Mint), Triple(words.near, evaluation.near, Muted))) {
        if (traits.isNotEmpty()) {
            Text(title, color = color, style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                for ((trait, count) in traits) Label("${trait.names[language]} $count/${trait.min}", color)
            }
        }
    }
    if (evaluation.active.isEmpty()) Text(words.noActive, color = Muted, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ImportDialog(onDismiss: () -> Unit, onImport: (String) -> String?) {
    val words = LocalWords.current
    var input by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(words.importCode) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(words.copyFormat, color = Muted)
                OutlinedTextField(
                    input, { input = it; error = null },
                    modifier = Modifier.fillMaxWidth().testTag("code-input"), label = { Text(words.codeExample) },
                    minLines = 2, maxLines = 4, isError = error != null,
                    supportingText = error?.let { message -> { Text(message) } },
                )
            }
        },
        confirmButton = {
            Button({ error = onImport(input) }, enabled = input.isNotBlank(), modifier = Modifier.testTag("code-confirm")) {
                Text(words.importCode)
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(words.close) } },
    )
}
