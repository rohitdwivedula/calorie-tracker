package dev.rohit.labelaudit

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp

@Composable
internal fun FoodImportScreen(v: TrackerViewModel) {
    val clipboard = LocalClipboardManager.current
    val text = v.field("food-import", "json")
    var preview by remember { mutableStateOf<List<ImportedFood>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    Page {
        if (preview.isEmpty()) {
            OutlinedTextField(text, {
                v.field("food-import", "json", it, true)
                error = null
            }, label = { Text("Food JSONL · one food per line") },
                modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 8,
                isError = error != null, supportingText = error?.let { { Text(it) } })
            Row {
                TextButton(onClick = {
                    v.field("food-import", "json", clipboard.getText()?.text.orEmpty(), true)
                    error = null
                }) { Text("Paste") }
                TextButton(onClick = { clipboard.setText(AnnotatedString(FoodImport.prompt)) }) { Text("Copy prompt") }
            }
            Button(enabled = text.isNotBlank(), onClick = {
                try { preview = FoodImport.parse(text) }
                catch (e: Exception) { error = e.message ?: "Check the food JSONL" }
            }) { Text("Review foods") }
            TextButton(onClick = v::manualFood) { Text("Enter food manually") }
        } else {
            for (item in preview) {
                val food = item.food
                val fraction = item.quantity / food.getDouble("basis")
                val total = Nutrients.Total().apply { add(v.repo.nutrientValues(food), fraction) }
                Section(food.getString("name"), LoggedAmount.food(food, item.quantity)) {
                    Text(v.repo.nutrientText(total, 0))
                    MacroSummary(v.repo, total, compact = true)
                    if (food.optBoolean("estimatedNutrition")) Text("Estimated nutrition")
                }
            }
            val count = preview.size
            val foods = if (count == 1) "1 food" else "$count foods"
            Button(onClick = { v.run { v.importFoods(preview) } }) {
                Text(when (v.mode) {
                    "dish" -> "Add $foods to dish"
                    "library" -> "Save $foods"
                    else -> "Log $foods"
                })
            }
            TextButton(onClick = { preview = emptyList() }) { Text("Edit JSONL") }
        }
    }
}
