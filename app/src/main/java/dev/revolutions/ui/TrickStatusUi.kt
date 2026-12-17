package dev.revolutions.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import dev.revolutions.core.TrickStatus
import dev.revolutions.data.STATUS_NONE

val TrickStatus.icon: ImageVector
    get() = when (this) {
        TrickStatus.Want -> Icons.Default.BookmarkBorder
        TrickStatus.Learning -> Icons.Default.Timelapse
        TrickStatus.Landed -> Icons.Default.Check
        TrickStatus.Consistent -> Icons.Default.DoneAll
        TrickStatus.Mastered -> Icons.Default.Verified
        TrickStatus.Review -> Icons.Default.Replay
        TrickStatus.OnHold -> Icons.Default.PauseCircle
        TrickStatus.Skipped -> Icons.Default.Block
    }

/** What each optional status means, for its switch in Settings. */
val TrickStatus.hint: String
    get() = when (this) {
        TrickStatus.Consistent -> "You hit it most tries, but it isn't smooth yet"
        TrickStatus.Review -> "You had it and need to get it back"
        TrickStatus.OnHold -> "Started, then shelved for now"
        TrickStatus.Skipped -> "Not for you; hidden from the lists"
        else -> ""
    }

/**
 * The statuses on offer: the core ones, the optional ones switched on in Settings, and the
 * trick's [current] one even if it has since been switched off.
 */
@Composable
fun availableStatuses(current: TrickStatus? = null): List<TrickStatus> {
    val on = LocalSettings.current?.optionalStatuses.orEmpty()
    return TrickStatus.entries.filter { !it.optional || it.key in on || it == current }
}

/** A trick's status on its row. The further along, the stronger the colour. */
@Composable
fun StatusBadge(status: TrickStatus, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (status) {
        TrickStatus.Mastered -> scheme.primary to scheme.onPrimary
        TrickStatus.Landed, TrickStatus.Consistent -> scheme.primaryContainer to scheme.onPrimaryContainer
        TrickStatus.Learning, TrickStatus.Review -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        else -> scheme.surfaceVariant to scheme.onSurfaceVariant
    }
    Surface(modifier, shape = MaterialTheme.shapes.small, color = bg, contentColor = fg) {
        Row(Modifier.padding(start = 4.dp, end = 6.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(status.icon, null, Modifier.size(14.dp))
            Spacer(Modifier.width(3.dp))
            Text(status.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** Pick a trick's status, or put it back to not started. */
@Composable
fun StatusMenu(
    expanded: Boolean,
    current: TrickStatus?,
    onPick: (TrickStatus?) -> Unit,
    onDismiss: () -> Unit,
    offset: DpOffset = DpOffset.Zero,
) {
    DropdownMenu(expanded, onDismiss, offset = offset) {
        @Composable
        fun item(status: TrickStatus?) = DropdownMenuItem(
            text = { Text(status?.label ?: TrickStatus.NOT_STARTED) },
            leadingIcon = { Icon(status?.icon ?: Icons.Default.RadioButtonUnchecked, null) },
            trailingIcon = { if (status == current) Icon(Icons.Default.Check, "Current") },
            onClick = { onDismiss(); if (status != current) onPick(status) },
        )
        item(null)
        availableStatuses(current).forEach { item(it) }
    }
}

/** The status line at the top of a trick's page: shows it, and opens the menu to change it. */
@Composable
fun StatusPicker(current: TrickStatus?, onPick: (TrickStatus?) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text("Status", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Box {
            AssistChip(
                onClick = { open = true },
                label = { Text(current?.label ?: TrickStatus.NOT_STARTED) },
                leadingIcon = { Icon(current?.icon ?: Icons.Default.RadioButtonUnchecked, null, Modifier.size(AssistChipDefaults.IconSize)) },
                trailingIcon = { Icon(Icons.Default.ArrowDropDown, null, Modifier.size(AssistChipDefaults.IconSize)) },
            )
            StatusMenu(open, current, onPick, { open = false })
        }
    }
}

/**
 * The status filter beside Favorites: narrows a list to tricks in the picked statuses
 * ([STATUS_NONE] for the ones not started). Nothing picked = no filter.
 */
@Composable
fun StatusFilterChip(selected: List<String>, onChange: (List<String>) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val label = when (selected.size) {
        0 -> "Status"
        1 -> TrickStatus.fromKey(selected.first())?.label ?: TrickStatus.NOT_STARTED
        else -> "${selected.size} statuses"
    }
    FilterChip(
        selected = selected.isNotEmpty(),
        onClick = { open = true },
        modifier = modifier,
        label = { Text(label) },
        leadingIcon = { Icon(Icons.Default.FilterList, null, Modifier.size(FilterChipDefaults.IconSize)) },
    )
    if (open) {
        var picked by remember { mutableStateOf(selected.toSet()) }
        // A status switched off in Settings stays in the list while the filter still has it.
        val options = TrickStatus.entries.filter { s -> s in availableStatuses() || s.key in picked }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Show tricks that are…") },
            text = {
                Column {
                    @Composable
                    fun row(key: String, text: String, icon: ImageVector) {
                        val toggle = { picked = if (key in picked) picked - key else picked + key }
                        Row(Modifier.fillMaxWidth().clickable { toggle() }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(key in picked, onCheckedChange = { toggle() })
                            Text(text, Modifier.weight(1f))
                            Icon(icon, null, Modifier.padding(end = 8.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    row(STATUS_NONE, TrickStatus.NOT_STARTED, Icons.Default.RadioButtonUnchecked)
                    options.forEach { row(it.key, it.label, it.icon) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    // Kept in the order of progress, whatever order they were ticked in.
                    onChange((listOf(STATUS_NONE) + TrickStatus.entries.map { it.key }).filter { it in picked })
                    open = false
                }) { Text("Done") }
            },
            dismissButton = { TextButton(onClick = { picked = emptySet() }, enabled = picked.isNotEmpty()) { Text("Show all") } },
        )
    }
}
