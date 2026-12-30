package fr.leplateau.coeur

import kotlinx.serialization.json.*

val J = Json { ignoreUnknownKeys = true; isLenient = true; explicitNulls = false }

fun lireObjet(s: String?): JsonObject? =
    s?.let { runCatching { J.parseToJsonElement(it) as? JsonObject }.getOrNull() }

fun JsonObject.txt(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
fun JsonObject.ent(k: String): Int? = (this[k] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() ?: it.contentOrNull?.toIntOrNull() }
fun JsonObject.lng(k: String): Long? = (this[k] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() ?: it.contentOrNull?.toLongOrNull() }
fun JsonObject.dbl(k: String): Double? = (this[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }
fun JsonObject.boo(k: String): Boolean? = (this[k] as? JsonPrimitive)?.let { it.booleanOrNull ?: it.contentOrNull?.toBooleanStrictOrNull() }
fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject
fun JsonObject.liste(k: String): List<JsonElement> = (this[k] as? JsonArray) ?: emptyList()
fun JsonObject.objets(k: String): List<JsonObject> = liste(k).mapNotNull { it as? JsonObject }
fun JsonObject.textes(k: String): List<String> = liste(k).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
fun List<String>.enJson(): JsonArray = JsonArray(map { JsonPrimitive(it) })
