@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package dev.rohit.labelaudit

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import kotlinx.coroutines.flow.distinctUntilChanged
import org.json.*

private data class FoodLog(
    val key: String,
    val record: JSONObject,
    val kind: String,
    val time: Long,
    val fraction: Double,
    val portion: Int = -1,
)

@Composable
internal fun HistoryScreen(v: TrackerViewModel, selection: List<String>, toggle: (String) -> Unit,
    action: String, dismiss: () -> Unit, clear: () -> Unit, snack: SnackbarHostState) {
    val scope = rememberCoroutineScope()
    val from = v.field("history", "from", "").toLongOrNull()
    val until = v.field("history", "until", "").toLongOrNull()
    val logs =
        remember(v.revision, from, until) {
            buildList<FoodLog> {
                    v.repo.db.list("batch").forEach { b ->
                        val events = b.optJSONArray("eatingEvents")
                        if (events != null && events.length() > 0) {
                            for (i in 0 until events.length()) {
                                val e = events.getJSONObject(i)
                                add(
                                    FoodLog(
                                        org.json.JSONArray().put("batch").put(b.getString("id")).put(e.getString("id")).toString(),
                                        b,
                                        "batch",
                                        e.getLong("time"),
                                        e.getDouble("fraction"),
                                        i,
                                    )
                                )
                            }
                        } else if (!b.isNull("completed") && !b.optBoolean("portionTracking"))
                            add(
                                FoodLog(
                                    "legacy:${b.getString("id")}",
                                    b,
                                    "legacy",
                                    b.getLong("completed"),
                                    b.getDouble("share"),
                                )
                            )
                    }
                    v.repo.db.list("direct").forEach {
                        add(
                            FoodLog(
                                "direct:${it.getString("id")}",
                                it,
                                "direct",
                                it.getLong("completed"),
                                it.getDouble("share"),
                            )
                        )
                    }
                    v.repo.db.list("calorie").forEach {
                        add(
                            FoodLog(
                                "calorie:${it.getString("id")}",
                                it,
                                "calorie",
                                it.getLong("time"),
                                1.0,
                            )
                        )
                    }
                }
                .filter { (from == null || it.time >= from) && (until == null || it.time < until) }
                .sortedWith(compareByDescending<FoodLog> { it.time }.thenBy { it.key })
        }
    var limit by rememberSaveable { mutableIntStateOf(25) }
    val state = rememberLazyListState()
    LaunchedEffect(state, logs.size) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collect { last ->
                if (last >= limit - 5 && limit < logs.size) limit = minOf(logs.size, limit + 25)
            }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (from != null)
            item { TextButton(onClick = { v.clearForm("history") }) { Text("Show all history") } }
        if (logs.isEmpty())
            item {
                EmptyState(
                    Icons.Default.History,
                    "Your story starts here",
                    "Logged foods and dish portions will appear here.",
                )
            }
        itemsIndexed(logs.take(limit), key = { _, item -> item.key }) { index, item ->
            val day = Instant.ofEpochMilli(item.time).atZone(v.repo.zone).toLocalDate()
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (
                    index == 0 ||
                        day !=
                            Instant.ofEpochMilli(logs[index - 1].time)
                                .atZone(v.repo.zone)
                                .toLocalDate()
                )
                    Text(
                        day.format(DateTimeFormatter.ofPattern("EEEE, MMM d")),
                        Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        Instant.ofEpochMilli(item.time)
                            .atZone(v.repo.zone)
                            .format(DateTimeFormatter.ofPattern("HH:mm")),
                        Modifier.widthIn(min = 52.dp),
                        maxLines = 1,
                        softWrap = false,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val marked = item.key in selection
                    Card(
                        modifier = Modifier.weight(1f).semantics { selected = marked }
                            .combinedClickable(onLongClickLabel = "Select entry", onLongClick = { toggle(item.key) }, onClick = {
                            if (selection.isNotEmpty()) toggle(item.key)
                            else if (item.kind == "calorie") v.beginCalories(item.record)
                            else if (item.portion >= 0)
                                v.detail(
                                    "batch",
                                    item.record.getString("id"),
                                    item.record
                                        .getJSONArray("eatingEvents")
                                        .getJSONObject(item.portion)
                                        .getString("id"),
                                )
                            else
                                v.detail(
                                    if (item.kind == "legacy") "batch" else item.kind,
                                    item.record.getString("id"),
                                )
                        }),
                        colors = if (marked) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                            else CardDefaults.cardColors(),
                    ) {
                        Column(
                            Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (marked) Icon(Icons.Default.Check, "Selected", Modifier.size(18.dp))
                            Text(
                                item.record.optString("name").ifBlank { "Quick log" },
                                style = MaterialTheme.typography.titleMedium,
                            )
                            if (item.kind == "calorie")
                                Text(
                                    "${fmt(item.record.getDouble("kcal"))} kcal · macros unknown",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            else {
                                val total = v.repo.batchNutrients(item.record, item.fraction)
                                if (item.kind == "direct")
                                    LoggedAmount.single(item.record, item.fraction)?.let { amount ->
                                        Text(
                                            amount,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                Text(
                                    (if (item.kind == "batch")
                                        "${fmt(item.fraction*100)}% of dish · "
                                    else if (item.kind == "legacy") "Legacy estimate · " else "") +
                                        v.repo.nutrientText(total, 0),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                MacroSummary(v.repo, total, compact = true)
                            }
                        }
                    }
                }
            }
        }
    }

    val count = selection.size
    val noun = if (count == 1) "entry" else "entries"
    fun applyEdit(date: LocalDate?, time: LocalTime?) {
        v.run {
            val chosen = logs.filter { it.key in selection }
            require(chosen.size == count) { "The selected entries changed. Select them again." }
            val refs = chosen.map { item ->
                HistoryEntry(if (item.kind == "legacy") "batch" else item.kind, item.record.getString("id"),
                    if (item.portion < 0) null else item.record.getJSONArray("eatingEvents").getJSONObject(item.portion).getString("id"))
            }
            val undo = v.repo.db.editHistory(refs, date, time, v.repo.zone)
            clear()
            v.refresh()
            scope.launch {
                snack.currentSnackbarData?.dismiss()
                if (date == null) snack.showSnackbar("Deleted $count $noun")
                else if (snack.showSnackbar("Moved $count $noun to ${date.format(DateTimeFormatter.ofPattern("MMM d"))}",
                        actionLabel = "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                    v.run { v.repo.db.undoHistoryMove(undo); v.refresh() }
                }
            }
        }
    }
    if (action == "delete") AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Delete $count food log $noun?") },
        confirmButton = { TextButton(onClick = { applyEdit(null, null) }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
    if (action == "move") MoveHistoryDialog(count, v.repo.zone, dismiss, ::applyEdit)
}

@Composable
private fun MoveHistoryDialog(count: Int, zone: ZoneId, dismiss: () -> Unit, move: (LocalDate, LocalTime?) -> Unit) {
    val today = LocalDate.now(zone)
    val state = rememberDatePickerState(initialSelectedDateMillis = today.toEpochDay() * 86400000,
        selectableDates = remember(today) { object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today.toEpochDay() * 86400000
        } })
    var chooseTime by rememberSaveable { mutableStateOf(false) }
    val now = LocalTime.now(zone)
    val time = rememberTimePickerState(now.hour, now.minute, is24Hour = true)
    val date = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
    val label = if (count == 1) "Move 1 entry" else "Move $count entries"
    if (chooseTime) AlertDialog(
        onDismissRequest = { chooseTime = false }, title = { Text("Set meal time · 24-hour") },
        text = { TimeInput(time) },
        confirmButton = { TextButton(onClick = { date?.let { move(it, LocalTime.of(time.hour, time.minute)) } }) { Text(label) } },
        dismissButton = { TextButton(onClick = { chooseTime = false }) { Text("Back") } },
    ) else DatePickerDialog(
        onDismissRequest = dismiss,
        confirmButton = { TextButton(enabled = date != null, onClick = { date?.let { move(it, null) } }) { Text(label) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    ) {
        DatePicker(state, title = {
            TextButton(enabled = date != null, onClick = { chooseTime = true }) { Text("Set meal time…") }
        })
    }
}
