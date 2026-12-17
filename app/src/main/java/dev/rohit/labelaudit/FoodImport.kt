package dev.rohit.labelaudit

import org.json.JSONObject

internal data class ImportedFood(val food: JSONObject, val quantity: Double) {
    fun ingredient(): JSONObject = JSONObject().put("food", food).put("quantity", quantity)
}

internal object FoodImport {
    val prompt = """
        Based on the foods, measured cooked weights and nutrition we discussed, return JSONL:
        one complete JSON object per food on its own line. Keep different foods separate.
        Use the existing estimates we agreed on. If I asked you to estimate, set
        "estimatedNutrition":true. Use the actual measured weight as basis.quantity in g
        and give the nutrients for that entire amount. If nutrition is per 100 g instead,
        use a 100 g basis and set portionQuantity to the grams I ate. portionQuantity uses
        the basis unit and defaults to one whole basis. For label values keep the printed
        basis. Omit unknown nutrients. Include explicit zeros. No markdown or commentary.
        Example shape (replace all values):
        {"schemaVersion":1,"name":"Cooked dal","estimatedNutrition":true,"basis":{"quantity":180,"unit":"g"},"nutrients":{"kcal":{"amount":210,"unit":"kcal"},"protein":{"amount":12,"unit":"g"}}}
        Basis units: g, ml, serving. A serving basis can include servingGrams or servingMl.
        Supported nutrients: ${Nutrients.KEYS.indices.joinToString(", ") { "${Nutrients.KEYS[it]} (${Nutrients.unit(it)})" }}.
    """.trimIndent()

    fun parse(raw: String): List<ImportedFood> {
        require(raw.length <= 100_000) { "Paste up to 100,000 characters at a time" }
        var text = raw.trim()
        if (text.startsWith("```")) {
            require(text.substringBefore('\n').trim().lowercase() in setOf("```", "```json", "```jsonl") &&
                text.endsWith("```") && '\n' in text) { "Paste the complete JSONL code block" }
            text = text.substringAfter('\n').dropLast(3).trim()
        }
        require(text.isNotBlank()) { "Paste at least one food" }
        // Preserve pretty-printed single-food imports from the original prompt.
        val single = runCatching { LabelJson.readObject(text) }.getOrNull()
        if (single != null) return listOf(parseFood(single))
        return text.lines().mapIndexedNotNull { index, line ->
            if (line.isBlank()) null else try {
                parseFood(LabelJson.readObject(line))
            } catch (e: Exception) {
                throw IllegalArgumentException("Line ${index + 1}: ${e.message}", e)
            }
        }
    }

    private fun parseFood(obj: JSONObject): ImportedFood {
        val portion = obj.remove("portionQuantity")
        val estimated = obj.remove("estimatedNutrition")
        require(estimated == null || estimated is Boolean) { "estimatedNutrition must be true or false" }
        val fields = LabelJson.fields(obj)
        val result = FoodEntry.build(JSONObject(), fields)
        val food = requireNotNull(result.food) { result.errors.entries.joinToString { "${it.key}: ${it.value}" } }
        if (estimated == true) food.put("estimatedNutrition", true)
        val quantity = if (portion == null) food.getDouble("basis") else {
            require(portion is Number && portion.toDouble() in .001..1_000_000.0) { "Enter a valid portionQuantity in the basis unit" }
            portion.toDouble()
        }
        return ImportedFood(food, quantity)
    }
}
