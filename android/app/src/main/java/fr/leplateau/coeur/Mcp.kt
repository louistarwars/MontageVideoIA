package fr.leplateau.coeur

import kotlinx.serialization.json.*

sealed interface Contenu {
    data class Texte(val texte: String) : Contenu
    class Image(val base64: String, val mime: String = "image/jpeg") : Contenu
}

class ResultatOutil(val contenus: List<Contenu>, val erreur: Boolean = false) {
    constructor(texte: String, erreur: Boolean = false) : this(listOf(Contenu.Texte(texte)), erreur)
    val texte: String get() = contenus.filterIsInstance<Contenu.Texte>().joinToString("\n") { it.texte }
}

/** Refus expliqué à l'IA : le message lui est renvoyé tel quel. */
class RefusOutil(message: String) : Exception(message)

class Outil(val nom: String, val description: String, val schema: JsonObject)

/** Protocole MCP (transport « Streamable HTTP », réponses JSON simples), sans état. */
object Mcp {
    private val VERSIONS = listOf("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05")

    fun traiter(corps: String, outils: List<Outil>, appeler: (String, JsonObject) -> ResultatOutil): Reponse {
        val racine = runCatching { J.parseToJsonElement(corps) }.getOrNull()
            ?: return Reponse.json(erreur(JsonNull, -32700, "JSON illisible").toString(), 400)
        if (racine is JsonArray) {
            val r = racine.mapNotNull { (it as? JsonObject)?.let { o -> un(o, outils, appeler) } }
            return if (r.isEmpty()) Reponse(202) else Reponse.json(JsonArray(r).toString())
        }
        val r = un(racine as? JsonObject ?: return Reponse.texte("?", 400), outils, appeler) ?: return Reponse(202)
        return Reponse.json(r.toString())
    }

    private fun un(o: JsonObject, outils: List<Outil>, appeler: (String, JsonObject) -> ResultatOutil): JsonObject? {
        val id = o["id"]
        val methode = o.txt("method") ?: return null
        if (id == null || id is JsonNull) return null // notification
        val p = o.obj("params") ?: JsonObject(emptyMap())
        return when (methode) {
            "initialize" -> ok(id, buildJsonObject {
                val v = p.txt("protocolVersion")
                put("protocolVersion", if (v in VERSIONS) v else VERSIONS.first())
                putJsonObject("capabilities") { putJsonObject("tools") {} }
                putJsonObject("serverInfo") { put("name", "plateau"); put("version", "1.0") }
            })
            "ping" -> ok(id, JsonObject(emptyMap()))
            "tools/list" -> ok(id, buildJsonObject {
                putJsonArray("tools") {
                    outils.forEach { t ->
                        addJsonObject { put("name", t.nom); put("description", t.description); put("inputSchema", t.schema) }
                    }
                }
            })
            "tools/call" -> {
                val nom = p.txt("name").orEmpty()
                if (outils.none { it.nom == nom }) return erreur(id, -32602, "Outil inconnu ou non autorisé : $nom")
                val r = try {
                    appeler(nom, p.obj("arguments") ?: JsonObject(emptyMap()))
                } catch (e: RefusOutil) {
                    ResultatOutil(e.message.orEmpty(), true)
                } catch (e: Exception) {
                    ResultatOutil("Panne de l'outil : ${e.message ?: e.javaClass.simpleName}", true)
                }
                ok(id, buildJsonObject {
                    putJsonArray("content") {
                        r.contenus.forEach { c ->
                            when (c) {
                                is Contenu.Texte -> addJsonObject { put("type", "text"); put("text", c.texte) }
                                is Contenu.Image -> addJsonObject { put("type", "image"); put("data", c.base64); put("mimeType", c.mime) }
                            }
                        }
                    }
                    put("isError", r.erreur)
                })
            }
            else -> erreur(id, -32601, "Méthode inconnue : $methode")
        }
    }

    private fun ok(id: JsonElement, r: JsonObject) = buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("result", r) }
    private fun erreur(id: JsonElement, code: Int, m: String) = buildJsonObject {
        put("jsonrpc", "2.0"); put("id", id); putJsonObject("error") { put("code", code); put("message", m) }
    }
}
