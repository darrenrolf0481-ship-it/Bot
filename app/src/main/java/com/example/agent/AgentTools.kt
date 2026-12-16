package com.example.agent

import org.json.JSONArray
import org.json.JSONObject

internal fun json(vararg fields: Pair<String, Any?>) = JSONObject().apply {
    fields.forEach { (name, value) -> put(name, value ?: JSONObject.NULL) }
}

internal fun invalid(message: String): Nothing = throw AgentError("invalid_arguments", message)

internal data class Argument(val name: String, val schema: JSONObject, val required: Boolean)

internal fun string(name: String, required: Boolean = true, max: Int = 30_000, allowEmpty: Boolean = false) =
    Argument(name, json("type" to "string", "maxLength" to max, "minLength" to if (allowEmpty) 0 else 1), required)

internal inline fun <reified T : Enum<T>> choice(name: String, required: Boolean = true) =
    Argument(name, json("type" to "string", "enum" to JSONArray(enumValues<T>().map { it.name })), required)

internal fun flag(name: String, required: Boolean = true) = Argument(name, json("type" to "boolean"), required)

internal fun count(name: String, min: Int = 0, max: Int = Int.MAX_VALUE, required: Boolean = false) =
    Argument(name, json("type" to "integer", "minimum" to min, "maximum" to max), required)

internal fun strings(name: String, required: Boolean = true) =
    Argument(name, json("type" to "array", "items" to json("type" to "string")), required)

internal fun JSONObject.strings(name: String): List<String> {
    val array = optJSONArray(name) ?: return emptyList()
    return List(array.length()) { array.getString(it) }
}

internal inline fun <reified T : Enum<T>> JSONObject.choice(name: String, fallback: T): T =
    if (has(name)) enumValueOf<T>(getString(name)) else fallback

/** The same declarations drive MCP discovery and validation of every caller, including CLI calls. */
internal class AgentTools {
    private class Tool(
        val spec: JSONObject,
        val args: List<Argument>,
        val action: suspend JSONObject.() -> JSONObject,
    )

    private val tools = linkedMapOf<String, Tool>()

    fun tool(name: String, description: String, vararg args: Argument, action: suspend JSONObject.() -> JSONObject) {
        check(name !in tools)
        val schema = json(
            "type" to "object", "additionalProperties" to false,
            "properties" to json(*args.map { it.name to it.schema }.toTypedArray()),
            "required" to JSONArray(args.filter { it.required }.map { it.name }),
        )
        tools[name] = Tool(json("name" to name, "description" to description, "inputSchema" to schema),
            args.toList(), action)
    }

    suspend fun dispatch(request: JSONObject): JSONObject {
        if (request.keys().asSequence().any { it != "name" && it != "arguments" }) invalid("Unknown request field.")
        val name = request.opt("name") as? String ?: invalid("Missing tool name.")
        val input = if (request.has("arguments")) request.optJSONObject("arguments")
            ?: invalid("Expected arguments object.") else JSONObject()
        if (name == "discover") return json("tools" to JSONArray(tools.values.map { it.spec }))
        val tool = tools[name] ?: throw AgentError("unknown_tool", "Use discover to list commands.")
        if (input.keys().asSequence().any { key -> tool.args.none { it.name == key } }) {
            invalid("Unexpected argument for $name.")
        }
        for ((key, spec, required) in tool.args) {
            if (!input.has(key)) {
                if (required) invalid("Missing $key.")
                continue
            }
            val value = input.get(key)
            val valid = when (spec.getString("type")) {
                "string" -> value is String && value.length <= spec.optInt("maxLength", Int.MAX_VALUE) &&
                    (spec.optInt("minLength") == 0 || value.isNotBlank()) &&
                    (!spec.has("enum") || value in spec.strings("enum"))
                "boolean" -> value is Boolean
                "integer" -> (value is Int || value is Long) &&
                    (value as Number).toLong() in spec.getLong("minimum")..spec.getLong("maximum")
                "array" -> value is JSONArray && (0 until value.length()).all { value.get(it) is String }
                else -> false
            }
            if (!valid) invalid("Invalid $key for $name.")
        }
        return tool.action(input)
    }
}
