package dev.rohit.labelaudit

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.response.ChangesResponse
import androidx.health.connect.client.response.ReadRecordsResponse
import androidx.health.connect.client.units.Mass
import androidx.test.core.app.ApplicationProvider
import java.lang.reflect.Proxy
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RepositoryIntegrationTest {
    private lateinit var context: Context

    @Before
    fun reset() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("nutrition.db")
    }

    private fun food() =
        JSONObject()
            .put("id", "food")
            .put("name", "Test food")
            .put("basis", 100)
            .put("unit", "g")
            .put("barcode", "012345678901")
            .put("kcal", 1300)
            .put("protein", 10)
            .put("carbs", 20)
            .put("fat", 30)

    private fun batch() =
        JSONObject()
            .put("id", "batch")
            .put("name", "Test batch")
            .put("available", 1)
            .put("completed", JSONObject.NULL)
            .put("share", 1)
            .put("portionTracking", true)
            .put(
                "ingredients",
                JSONArray().put(JSONObject().put("food", food()).put("quantity", 100)),
            )

    @Test
    fun historyMovesAreAtomicAndKeepOtherPortionsAndFoodDefinitions() {
        val repo = TrackerRepository(context)
        val db = repo.db
        val zone = java.time.ZoneId.of("America/Chicago")
        val day = java.time.LocalDate.parse("2025-11-03")
        fun at(date: java.time.LocalDate, hour: Int) = date.atTime(hour, 27).atZone(zone).toInstant().toEpochMilli()
        val before = day.minusDays(2)
        db.save("food", food())
        db.save("direct", batch().put("id", "direct").put("available", at(day, 12)).put("completed", at(day, 12)))
        db.save("calorie", JSONObject().put("id", "quick").put("kcal", 100).put("time", at(day, 13)))
        val batch = BatchOperations.record(BatchOperations.record(batch().put("available", at(before, 8)),
            .25, at(day, 10), "ate"), .5, at(day, 11), "ate")
        db.save("batch", batch)
        val event = batch.getJSONArray("eatingEvents").getJSONObject(0).getString("id")
        val refs = listOf(HistoryEntry("direct", "direct"), HistoryEntry("calorie", "quick"), HistoryEntry("batch", "batch", event))
        assertThrows(IllegalArgumentException::class.java) { db.editHistory(refs, before.minusDays(1), null, zone) }
        assertEquals(at(day, 12), db.list("direct").single().getLong("completed"))
        val undo = db.editHistory(refs, before, null, zone)
        assertEquals(at(before, 12), db.list("direct").single().getLong("available"))
        assertEquals(at(before, 13), db.list("calorie").single().getLong("time"))
        val events = db.list("batch").single().getJSONArray("eatingEvents")
        assertEquals(at(before, 10), events.getJSONObject(0).getLong("time"))
        assertEquals(at(day, 11), events.getJSONObject(1).getLong("time"))
        db.undoHistoryMove(undo)
        assertEquals(batch.toString(), db.list("batch").single().toString())
        db.editHistory(refs, before, java.time.LocalTime.of(19, 27), zone)
        assertEquals(at(before, 19), db.list("calorie").single().getLong("time"))
        db.editHistory(refs, null, null, zone)
        assertTrue(db.list("direct").isEmpty() && db.list("calorie").isEmpty())
        assertEquals(1, db.list("batch").single().getJSONArray("eatingEvents").length())
        assertEquals(1, db.list("food").size)
    }

    @Test
    fun importedWeightSurvivesBackupAndOverlappingHealthConnectReads() {
        val repo = TrackerRepository(context)
        val db = repo.db
        val date = java.time.LocalDate.parse("2024-02-20")
        val zone = java.time.ZoneId.of("Europe/Paris")
        val json =
            """{"schemaVersion":1,"unit":"lb","timeZone":"Europe/Paris","weighIns":[
            {"date":"2024-02-20","time":"13:38","weight":165.3,"bodyFatPercent":21},
            {"date":"2024-02-20","time":"08:20","weight":167},
            {"date":"2024-02-19","weight":166}]}"""
        val rows = WeightImport.parse(json, java.time.ZoneOffset.UTC)
        val clock = rows.first().instant!!.plusSeconds(15).toEpochMilli()
        val scale = WeighIn("scale", clock, rows.first().kg, "scale.app")
        assertEquals(1, db.importWeights(listOf(rows.first()), emptySet()))
        db.applyWeightSync(mapOf("scale" to scale), null, clock, 0, "checkpoint")
        val preview = db.weightCandidates(rows)
        assertTrue(preview.first().duplicate)
        assertEquals(listOf(scale), preview[1].sameDay)
        assertEquals(1, db.importWeights(rows, emptySet()))
        assertEquals(1, db.importWeights(rows, setOf(rows[1].id)))
        assertEquals(0, db.importWeights(rows, setOf(rows[1].id)))
        val backup = db.backup()
        db.restore(backup)
        val displayed =
            db.chartWeights(date.minusDays(1), date.plusDays(1), zone, Instant.ofEpochMilli(clock))
        assertEquals(3, displayed.size)
        assertNull(displayed.first().time)
        assertEquals(1, displayed.count { it.imported == null })
        assertEquals(
            21.0,
            db.list(WeightImport.kind)
                .single { it.getString("id") == rows.first().id }
                .getDouble("bodyFatPercent"),
            0.0,
        )
    }

    @Test
    fun manualWeightRefreshRecoversMissedRecordWhenChangesAreEmpty() = runBlocking {
        val now = Instant.parse("2026-11-21T12:00:00Z")
        val recent = now.minus(Duration.ofDays(1))
        val old = WeighIn("older", now.minus(Duration.ofDays(40)).toEpochMilli(), 81.0, "scale")
        val record = WeightRecord(recent, null, Mass.kilograms(80.0), Metadata.manualEntry())
        var visible = false
        var reads = 0
        val client =
            Proxy.newProxyInstance(
                HealthConnectClient::class.java.classLoader,
                arrayOf(HealthConnectClient::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "getChangesToken" -> "checkpoint"
                    "getChanges" -> ChangesResponse(emptyList(), "next", false, false)
                    "readRecords" -> {
                        reads++
                        ReadRecordsResponse(if (visible) listOf(record) else emptyList(), null)
                    }
                    else -> error(method.name)
                }
            } as HealthConnectClient
        Data(context).use { db ->
            val sync = WeightSync(context, db)
            sync.syncRecords(client, now, false)
            visible = true
            sync.syncRecords(client, now, false)
            assertEquals(1, reads)
            assertTrue(db.weighIns(0, now.toEpochMilli()).isEmpty())
            db.applyWeightSync(mapOf(old.id to old), null, now.toEpochMilli(), old.time, "next")
            repeat(2) { sync.syncRecords(client, now, true) }
            assertEquals(3, reads)
            assertEquals(listOf(81.0, 80.0), db.weighIns(0, now.toEpochMilli()).map { it.kg })
            visible = false
            sync.syncRecords(client, now, true)
            assertEquals(listOf(old), db.weighIns(0, now.toEpochMilli()))
        }
    }

    @Test
    fun syncedWeightUpdatesReplaceAndDeleteById() {
        Data(context).use { db ->
            val a = WeighIn("scale-a", 10, 70.0, "scale")
            val b = WeighIn("scale-b", 11, 72.0, "scale")
            db.applyWeightSync(mapOf(a.id to a, b.id to b), 0, 20, 0, "first")
            val corrected = a.copy(kg = 71.0, time = 13)
            db.applyWeightSync(mapOf(a.id to corrected, b.id to null), null, 25, 0, "second")
            assertEquals(listOf(corrected), db.weighIns(0, 30))
            db.applyWeightSync(emptyMap(), 0, 30, 0, "recovered")
            assertTrue(db.weighIns(0, 30).isEmpty())
            assertEquals(30L, db.lastWeightSync())
        }
    }

    @Test
    fun versionTwoDatabaseMigratesWithoutChangingFacts() {
        val path = context.getDatabasePath("nutrition.db")
        path.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.execSQL(
                "CREATE TABLE records(id TEXT PRIMARY KEY,kind TEXT NOT NULL,body TEXT NOT NULL)"
            )
            db.execSQL("CREATE INDEX records_kind ON records(kind)")
            db.execSQL(
                "INSERT INTO records VALUES(?,?,?)",
                arrayOf("food", "food", food().toString()),
            )
            db.version = 2
        }
        Data(context).use { db ->
            assertEquals(5, db.readableDatabase.version)
            assertEquals("Test food", db.list("food").single().getString("name"))
            assertEquals(0, db.lookupArchive().length())
        }
    }

    @Test
    fun backupRoundTripKeepsRawFieldsAndDoesNotDuplicate() {
        val r = TrackerRepository(context)
        val raw = "{\"status\":1,\"product\":{\"future\":\"α\"}}"
        val lookup =
            r.db.cacheLookup(
                "012345678901",
                "https://world.openfoodfacts.org/api/v2/product/012345678901.json",
                raw,
            )
        r.db.save("food", food().put("lookupId", lookup))
        r.db.save("batch", batch())
        val backup = r.db.backup()
        r.db.save("food", food().put("name", "Changed"))
        r.db.restore(backup)
        r.db.restore(backup)
        assertEquals(1, r.db.list("food").size)
        assertEquals("Test food", r.db.list("food").single().getString("name"))
        assertEquals(raw, r.db.lookupArchive().getJSONObject(0).getString("payload"))
        assertEquals(1, r.db.list("batch").size)
        r.db.close()
    }

    @Test
    fun invalidRestoreLeavesExistingDatabaseIntact() {
        val r = TrackerRepository(context)
        r.db.save("food", food())
        val backup = JSONObject(r.db.backup())
        backup.getJSONArray("records").getJSONObject(0).getJSONObject("data").put("basis", -1)
        try {
            r.db.restore(backup.toString())
            fail("Expected validation failure")
        } catch (expected: Exception) {}
        assertEquals("Test food", r.db.list("food").single().getString("name"))
        r.db.close()
    }

    @Test
    fun composedRepositoryChargesRecordedShareOnlyOnce() {
        val r = TrackerRepository(context)
        r.db.save("batch", BatchOperations.record(batch(), .3, 10, "ate"))
        assertEquals(390.0, r.intake(0, 100, 100)[0], 1e-9)
        r.db.save("batch", BatchOperations.finish(r.db.list("batch").single(), 110))
        assertEquals(390.0, r.intake(0, 100, 200)[0], 1e-9)
        assertEquals(910.0, r.intake(100, 200, 200)[0], 1e-9)
        r.db.close()
    }

    @Test
    fun backdatedCalorieEditMovesIntakeWithoutDuplicating() {
        val v =
            TrackerViewModel(
                context as android.app.Application,
                androidx.lifecycle.SavedStateHandle(),
            )
        v.saveCalories("Test meal", 1100.0)
        val original = v.repo.db.list("calorie").single()
        val id = original.getString("id")
        val today = java.time.LocalDate.now(v.repo.zone)
        val yesterday =
            today.minusDays(1).atTime(21, 30).atZone(v.repo.zone).toInstant().toEpochMilli()
        v.beginCalories(original)
        v.saveCalories("Test meal", 1100.0, yesterday)
        val updated = v.repo.db.list("calorie").single()
        org.junit.Assert.assertEquals(id, updated.getString("id"))
        org.junit.Assert.assertEquals(yesterday, updated.getLong("time"))
        val now = System.currentTimeMillis() + 1
        org.junit.Assert.assertEquals(0.0, v.repo.intake(v.repo.midnight(today), now, now)[0], 0.0)
        org.junit.Assert.assertEquals(
            1100.0,
            v.repo.intake(v.repo.midnight(today.minusDays(1)), v.repo.midnight(today), now)[0],
            0.0,
        )
        v.repo.db.close()
    }

    @Test
    fun calorieEditWithoutTimeChangePreservesOriginalInstant() {
        val v =
            TrackerViewModel(
                context as android.app.Application,
                androidx.lifecycle.SavedStateHandle(),
            )
        val time = System.currentTimeMillis() - 3600000
        v.saveCalories("Snack", 120.0, time)
        v.beginCalories(v.repo.db.list("calorie").single())
        v.saveCalories("Snack corrected", 150.0)
        val record = v.repo.db.list("calorie").single()
        org.junit.Assert.assertEquals(time, record.getLong("time"))
        org.junit.Assert.assertEquals(150.0, record.getDouble("kcal"), 0.0)
        v.repo.db.close()
    }

    @Test
    fun nutrientProfileReferencesAndCustomOverridesSurviveBackupWithoutChangingFood() {
        val r = TrackerRepository(context)
        r.db.save("food", food())
        val originalFood = r.db.list("food").single().toString()
        val settings =
            r.settings.put(
                "nutrientProfile",
                JSONObject()
                    .put("policy", NutrientReferences.POLICY)
                    .put("age", 30)
                    .put("sex", "male")
                    .put("stage", "general"),
            )
        r.db.save("settings", settings)
        r.reload()
        assertEquals(56.0, r.goal(1), 0.0)
        assertEquals(38.0, r.goal(4), 0.0)
        settings.put("nutrientGoals", JSONObject().put("protein", 125))
        r.db.save("settings", settings)
        r.reload()
        assertEquals(125.0, r.goal(1), 0.0)
        assertTrue(r.customGoal(1))
        val backup = r.db.backup()
        r.db.restore(backup)
        r.reload()
        assertEquals(125.0, r.goal(1), 0.0)
        assertEquals(38.0, r.goal(4), 0.0)
        assertEquals(originalFood, r.db.list("food").single().toString())
        settings.getJSONObject("nutrientGoals").remove("protein")
        r.db.save("settings", settings)
        r.reload()
        assertEquals(56.0, r.goal(1), 0.0)
        val invalid = JSONObject(backup)
        val rows = invalid.getJSONArray("records")
        for (i in 0 until rows.length()) if (rows.getJSONObject(i).getString("kind") == "settings")
            rows
                .getJSONObject(i)
                .getJSONObject("data")
                .getJSONObject("nutrientProfile")
                .put("sex", "unknown")
        try {
            r.db.restore(invalid.toString())
            fail("Invalid profile restored")
        } catch (expected: Exception) {}
        assertEquals(56.0, r.goal(1), 0.0)
        r.db.close()
    }

    @Test
    fun birthMonthProfileRoundTripsWithoutBirthDayAndInvalidRestoreKeepsFacts() {
        val r = TrackerRepository(context)
        val current = java.time.YearMonth.now(r.zone)
        val profile =
            JSONObject()
                .put("policy", NutrientReferences.POLICY)
                .put("birthMonth", current.monthValue)
                .put("birthYear", current.year - 30)
                .put("sex", "male")
                .put("stage", "general")
        r.db.save("settings", r.settings.put("nutrientProfile", profile))
        r.reload()
        assertEquals(
            30,
            NutrientReferences.age(r.settings.getJSONObject("nutrientProfile"), current),
        )
        assertEquals(.4, r.goal(18), 1e-12)
        val backup = r.db.backup()
        r.db.restore(backup)
        r.reload()
        val restored = r.settings.getJSONObject("nutrientProfile")
        assertEquals(current.monthValue, restored.getInt("birthMonth"))
        assertEquals(current.year - 30, restored.getInt("birthYear"))
        assertFalse(restored.has("age"))
        assertFalse(restored.has("birthDay"))
        val bad = JSONObject(backup)
        val rows = bad.getJSONArray("records")
        for (i in 0 until rows.length()) if (rows.getJSONObject(i).getString("kind") == "settings")
            rows
                .getJSONObject(i)
                .getJSONObject("data")
                .getJSONObject("nutrientProfile")
                .put("birthMonth", 13)
        try {
            r.db.restore(bad.toString())
            fail("Invalid month accepted")
        } catch (expected: Exception) {}
        r.reload()
        assertEquals(
            current.monthValue,
            r.settings.getJSONObject("nutrientProfile").getInt("birthMonth"),
        )
        r.db.close()
    }

    @Test
    fun labelPercentageInputsAndUnknownFormsSurviveBackupAndSnapshots() {
        val r = TrackerRepository(context)
        val f =
            food()
                .put(
                    "labelPercentages",
                    JSONObject()
                        .put(
                            "vitamin-a",
                            LabelDailyValues.entry(
                                "vitamin-a",
                                10.0,
                                LabelDailyValues.LEGACY,
                                "unknown",
                            ),
                        )
                        .put(
                            "vitamin-c",
                            LabelDailyValues.entry(
                                "vitamin-c",
                                20.0,
                                LabelDailyValues.LEGACY,
                                "unknown",
                            ),
                        ),
                )
                .put("vitamin-c", .012)
        r.db.save("food", f)
        val b =
            batch()
                .put(
                    "ingredients",
                    JSONArray().put(JSONObject().put("food", f).put("quantity", 100)),
                )
        r.db.save("batch", b)
        val backup = r.db.backup()
        r.db.restore(backup)
        val restored = r.db.list("food").single()
        assertFalse(restored.has("vitamin-a"))
        assertEquals(.012, restored.getDouble("vitamin-c"), 1e-12)
        assertEquals(
            10.0,
            restored
                .getJSONObject("labelPercentages")
                .getJSONObject("vitamin-a")
                .getDouble("percent"),
            0.0,
        )
        r.db.save("food", JSONObject(restored.toString()).put("vitamin-c", .02))
        val snapshot =
            r.db
                .list("batch")
                .single()
                .getJSONArray("ingredients")
                .getJSONObject(0)
                .getJSONObject("food")
        assertEquals(.012, snapshot.getDouble("vitamin-c"), 1e-12)
        assertTrue(snapshot.has("labelPercentages"))
        val bad = JSONObject(backup)
        val rows = bad.getJSONArray("records")
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            if (row.getString("kind") == "food")
                row.getJSONObject("data")
                    .getJSONObject("labelPercentages")
                    .getJSONObject("vitamin-c")
                    .put("percent", -1)
        }
        assertThrows(Exception::class.java) { r.db.restore(bad.toString()) }
        assertEquals(.02, r.db.list("food").single().getDouble("vitamin-c"), 1e-12)
        r.db.close()
    }

    @Test
    fun calorieOnlySnapshotRequiresExplicitFlagAndNeverInventsMacroZeroes() {
        val f =
            JSONObject()
                .put("id", "calorie-estimate")
                .put("name", "Approximate seasoning")
                .put("unit", "serving")
                .put("basis", 1)
                .put("kcal", 100)
        Data.validate("food", f)
        f.put("calorieOnly", true)
        Data.validate("food", f)
        assertThrows(Exception::class.java) {
            Data.validate("food", JSONObject(f.toString()).put("protein", 0))
        }
        assertThrows(Exception::class.java) {
            Data.validate("food", JSONObject(f.toString()).put("calorieOnly", "true"))
        }
        val full =
            FoodEntry.build(f, JSONObject().put("protein", "1").put("carbs", "2").put("fat", "3"))
                .food!!
        assertFalse(full.has("calorieOnly"))
        Data.validate("food", full)
    }
}
