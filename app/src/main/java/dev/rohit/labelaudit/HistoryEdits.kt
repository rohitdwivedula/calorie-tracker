package dev.rohit.labelaudit

import java.time.*
import org.json.JSONObject

internal data class HistoryEntry(val kind: String, val id: String, val event: String? = null)
internal data class HistoryRevision(val kind: String, val id: String, val before: String, val after: String)

private fun <T> Data.historyTransaction(action: () -> T): T {
    val sql = writableDatabase
    sql.beginTransaction()
    try {
        val result = action()
        sql.setTransactionSuccessful()
        return result
    } finally {
        sql.endTransaction()
    }
}

/** A null destination deletes the selected consumption. Saved food and dish definitions survive. */
internal fun Data.editHistory(
    entries: List<HistoryEntry>, destination: LocalDate?, mealTime: LocalTime?, zone: ZoneId,
    now: Instant = Instant.now(),
): List<HistoryRevision> = historyTransaction {
    require(entries.isNotEmpty()) { "Select at least one entry" }
    val revisions = mutableListOf<HistoryRevision>()
    for ((kind, selected) in entries.distinct().groupBy { it.kind }) {
        require(kind in listOf("direct", "calorie", "batch"))
        val records = list(kind).associateBy { it.getString("id") }
        for ((id, group) in selected.groupBy { it.id }) {
            val row = requireNotNull(records[id]) { "This entry no longer exists" }
            val before = row.toString()
            if (destination == null && kind != "batch") {
                delete(row)
                continue
            }
            fun moved(time: Long): Long {
                val original = Instant.ofEpochMilli(time).atZone(zone)
                val local = destination!!.atTime(mealTime ?: original.toLocalTime())
                require(zone.rules.getValidOffsets(local).isNotEmpty()) { "That local time does not exist on the selected date. Set a meal time." }
                val instant = ZonedDateTime.ofLocal(local, zone, original.offset).toInstant()
                require(instant <= now) { "Eating time must be in the past. Choose an earlier date or time." }
                return instant.toEpochMilli()
            }
            when (kind) {
                "calorie" -> row.put("time", moved(row.getLong("time")))
                "direct" -> {
                    val time = moved(row.getLong("completed"))
                    row.put("available", time).put("completed", time)
                }
                "batch" -> for (entry in group) {
                    val events = row.optJSONArray("eatingEvents")
                    if (entry.event == null) {
                        require(!row.optBoolean("portionTracking") && (events == null || events.length() == 0))
                        if (destination == null) row.put("portionTracking", true)
                        else row.put("completed", moved(row.getLong("completed")))
                    } else {
                        requireNotNull(events) { "Portion no longer exists" }
                        val index = (0 until events.length()).firstOrNull {
                            events.getJSONObject(it).getString("id") == entry.event
                        } ?: error("Portion no longer exists")
                        val event = events.getJSONObject(index)
                        if (destination == null) {
                            events.remove(index)
                            row.put("portionTracking", true)
                            if (row.optString("finishEventId") == entry.event) row.remove("finishEventId")
                        } else {
                            val time = moved(event.getLong("time"))
                            require(time >= row.getLong("available") &&
                                (row.isNull("completed") || time <= row.getLong("completed"))) {
                                "Choose a time within the cooking and finish dates for " + row.getString("name")
                            }
                            event.put("time", time)
                        }
                    }
                }
            }
            save(kind, row)
            if (destination != null) revisions.add(HistoryRevision(kind, id, before, row.toString()))
        }
    }
    revisions
}

internal fun Data.undoHistoryMove(revisions: List<HistoryRevision>) = historyTransaction {
    for ((kind, changes) in revisions.groupBy { it.kind }) {
        val records = list(kind).associateBy { it.getString("id") }
        for (change in changes) {
            require(records[change.id]?.toString() == change.after) { "An entry changed after the move. Undo is unavailable." }
            save(kind, JSONObject(change.before))
        }
    }
}
