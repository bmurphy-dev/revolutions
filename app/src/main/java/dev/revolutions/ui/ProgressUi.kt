package dev.revolutions.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.revolutions.core.TrickStatus
import dev.revolutions.data.Milestone
import dev.revolutions.data.Progress
import dev.revolutions.data.ProgressSummary
import dev.revolutions.data.Repository
import dev.revolutions.data.Suggestion
import dev.revolutions.data.TrickIndex
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A trick's name for a key that may no longer be in the library (renamed since, or its channel removed). */
private fun TrickIndex?.nameOf(key: String) = this?.group(key)?.name ?: key.substringAfter('|').replaceFirstChar { it.uppercase() }

private fun Milestone.headline() = when {
    status == TrickStatus.Landed -> "Landed for the first time"
    else -> status.label
}

/** The level, how far through it, and what the next one takes. */
@Composable
private fun LevelBar(summary: ProgressSummary, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Level ${summary.level}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(
                "${summary.toNext} more ${if (summary.toNext == 1) "point" else "points"} to level ${summary.level + 1}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator({ summary.fraction }, Modifier.fillMaxWidth().height(8.dp))
    }
}

/** A trick to try next: tap to open it, or the bookmark to put it on the Want to learn list. */
@Composable
private fun SuggestionRow(s: Suggestion, onOpen: () -> Unit, onWant: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val wanted = s.trick.status == TrickStatus.Want
    Row(modifier.fillMaxWidth().clickable(onClick = onOpen).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.trick.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(s.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = { onWant(!wanted) }) {
            Icon(
                if (wanted) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                if (wanted) "Remove from Want to learn" else "Add to Want to learn",
                tint = if (wanted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Sits above every screen and marks each milestone as it happens ([Repository.milestones]): what
 * was reached, where that leaves the user's level, and a trick or two to try next.
 */
@Composable
fun MilestoneHost(repo: Repository, onOpenTrick: (String) -> Unit, onProgress: () -> Unit) {
    var shown by remember { mutableStateOf<Milestone?>(null) }
    LaunchedEffect(repo) { repo.milestones.collect { shown = it } }
    val m = shown ?: return
    val index by repo.trickIndex.collectAsState(initial = null)
    val elements by repo.elementIndex.collectAsState(initial = null)
    val hidden = LocalSettings.current?.hiddenElements.orEmpty()
    val scope = rememberCoroutineScope()
    val idx = index ?: return
    val summary = Progress.summary(idx)
    val levelBefore = Progress.level(summary.points - Progress.points(m.status) + Progress.points(m.previous))
    // Picked once per milestone, so the list doesn't reshuffle when one is bookmarked.
    val picks = remember(m) { Progress.suggest(idx, elements, hidden, after = idx.group(m.key), limit = 2).map { it.trick.key to it.reason } }
    val suggestions = picks.mapNotNull { (key, reason) -> idx.group(key)?.let { Suggestion(it, reason) } }
    val count = when (m.status) {
        TrickStatus.Mastered -> summary.count(TrickStatus.Mastered).let { "$it ${if (it == 1) "trick" else "tricks"} mastered" }
        else -> summary.count(TrickStatus.Landed, TrickStatus.Consistent, TrickStatus.Mastered).let { "$it ${if (it == 1) "trick" else "tricks"} landed so far" }
    }
    AlertDialog(
        onDismissRequest = { shown = null },
        icon = { Icon(m.status.icon, null) },
        title = { Text(if (summary.level > levelBefore) "Level ${summary.level}!" else m.headline()) },
        text = {
            Column {
                Text(
                    if (summary.level > levelBefore) "${m.headline()}: ${idx.nameOf(m.key)}. That takes you up a level." else idx.nameOf(m.key),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(count, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LevelBar(summary, Modifier.padding(top = 16.dp))
                if (suggestions.isNotEmpty()) {
                    Text("Try next", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 20.dp, bottom = 2.dp))
                    suggestions.forEach { s ->
                        SuggestionRow(
                            s,
                            onOpen = { shown = null; onOpenTrick(s.trick.key) },
                            onWant = { want -> scope.launch { repo.setTrickStatus(s.trick.key, TrickStatus.Want.takeIf { want }) } },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { shown = null }) { Text("Done") } },
        dismissButton = { TextButton(onClick = { shown = null; onProgress() }) { Text("See progress") } },
    )
}

/** Leveling up: the user's level, the tricks in each status, what to try next and every milestone so far. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(repo: Repository, onOpenTrick: (String) -> Unit, onBack: () -> Unit) {
    val index by repo.trickIndex.collectAsState(initial = null)
    val elements by repo.elementIndex.collectAsState(initial = null)
    val log by repo.trickStatusLog.collectAsState(initial = null)
    val hidden = LocalSettings.current?.hiddenElements.orEmpty()
    val scope = rememberCoroutineScope()
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Leveling up") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        )
    }) { pad ->
        val idx = index ?: return@Scaffold
        val summary = remember(idx) { Progress.summary(idx) }
        val milestones = remember(log) { Progress.milestones(log.orEmpty()) }
        val suggestions = remember(idx, elements, hidden) { Progress.suggest(idx, elements, hidden) }
        val monthAgo = remember { System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000 }
        val recent = milestones.filter { it.at >= monthAgo }
        LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            item(key = "level") {
                Card(Modifier.fillMaxWidth().padding(horizontal = Dimens.screen, vertical = 8.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        LevelBar(summary)
                        Text(
                            "A trick is worth 1 point once landed, 2 when consistent and 3 when mastered.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                }
            }
            item(key = "counts") {
                Row(Modifier.fillMaxWidth().padding(horizontal = Dimens.screen, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // The statuses on offer, plus any others that tricks still hold.
                    val shown = availableStatuses().filter { it != TrickStatus.Skipped } +
                        summary.counts.keys.filter { it.optional && it != TrickStatus.Skipped }
                    shown.distinct().sortedBy { it.ordinal }.forEach { status ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${summary.count(status)}", style = MaterialTheme.typography.headlineSmall)
                            Text(status.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            item(key = "pace") {
                val landed = recent.count { it.status == TrickStatus.Landed }
                val mastered = recent.count { it.status == TrickStatus.Mastered }
                Text(
                    if (recent.isEmpty()) "Nothing new in the last 30 days. Mark a trick Landed or Mastered and it shows up here."
                    else "Last 30 days: $landed landed for the first time, $mastered mastered.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Dimens.screen, vertical = 4.dp),
                )
            }
            if (suggestions.isNotEmpty()) {
                item(key = "next") { SectionHeader("Try next") }
                items(suggestions, key = { "next-${it.trick.key}" }) { s ->
                    SuggestionRow(
                        s,
                        onOpen = { onOpenTrick(s.trick.key) },
                        onWant = { want -> scope.launch { repo.setTrickStatus(s.trick.key, TrickStatus.Want.takeIf { want }) } },
                        Modifier.padding(start = Dimens.screen, end = 4.dp),
                    )
                }
            }
            if (milestones.isNotEmpty()) {
                item(key = "milestones") { SectionHeader("Milestones") }
                val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                items(milestones, key = { "m-${it.key}-${it.at}-${it.status.key}" }) { m ->
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = idx.group(m.key) != null) { onOpenTrick(m.key) }
                            .padding(horizontal = Dimens.screen, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(idx.nameOf(m.key), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                Instant.ofEpochMilli(m.at).atZone(ZoneId.systemDefault()).toLocalDate().format(date),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusBadge(m.status)
                    }
                }
            }
        }
    }
}
