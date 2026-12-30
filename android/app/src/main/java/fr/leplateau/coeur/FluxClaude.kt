package fr.leplateau.coeur

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

sealed interface Evenement {
    data class Pensee(val texte: String) : Evenement
    data class Action(val outil: String, val arguments: JsonObject) : Evenement
    data class Fin(val tours: Int, val erreur: Boolean, val motif: String, val texte: String, val jetonsEntree: Long, val jetonsSortie: Long) : Evenement
    /** depense = l'usage passerait (ou est passé) sur des crédits payants. */
    data class Limite(val atteinte: Boolean, val depense: Boolean, val resetEpoch: Long?, val type: String?, val utilisation: Double?) : Evenement
    /** Part déjà consommée des deux fenêtres du forfait, de 0 à 1. */
    data class Fenetres(val cinqHeures: Double?, val semaine: Double?) : Evenement
    data class Compte(val methode: String, val forfait: String) : Evenement
    data class Diagnostic(val texte: String) : Evenement
}

/** Traduit la sortie `--output-format stream-json` de Claude Code. Tout champ inconnu est ignoré. */
object FluxClaude {
    fun lire(ligne: String): List<Evenement> {
        val o = lireObjet(ligne) ?: return emptyList()
        return when (o.txt("type")) {
            "assistant" -> {
                val out = mutableListOf<Evenement>()
                val m = o.obj("message")
                (m?.get("content") as? JsonArray)?.forEach { b ->
                    val c = b as? JsonObject ?: return@forEach
                    when (c.txt("type")) {
                        "text" -> c.txt("text")?.trim()?.takeIf { it.isNotEmpty() }?.let { out += if (it.startsWith("API Error")) Evenement.Diagnostic(it) else Evenement.Pensee(it) }
                        // Les blocs de raisonnement interne ne sont ni lus ni affichés : seul compte ce qu'elle écrit pour être lu.
                        "tool_use" -> out += Evenement.Action(c.txt("name").orEmpty().removePrefix("mcp__plateau__"), c.obj("input") ?: JsonObject(emptyMap()))
                    }
                }
                if (o.txt("error") == "rate_limit") out += Evenement.Limite(true, false, null, null, null)
                if (o.txt("error") == "billing_error") out += Evenement.Limite(true, true, null, null, null)
                out
            }
            "rate_limit_event" -> {
                val i = o.obj("rate_limit_info") ?: return emptyList()
                val rejete = i.txt("status") == "rejected"
                val surplus = i.boo("isUsingOverage") == true || i.txt("errorCode") == "credits_required" ||
                    (rejete && i.txt("overageStatus") in setOf("allowed", "allowed_warning"))
                val f = i.obj("unifiedWindows")?.let { w -> Evenement.Fenetres(w.obj("five_hour")?.dbl("utilization"), w.obj("seven_day")?.dbl("utilization")) }
                listOfNotNull(Evenement.Limite(rejete || surplus, surplus, i.lng("resetsAt"), i.txt("rateLimitType"), i.dbl("utilization")), f)
            }
            "system" -> when (o.txt("subtype")) {
                "api_retry" -> when (o.txt("error")) {
                    "rate_limit" -> listOf(Evenement.Limite(o.obj("usage_limit") != null, false, o.obj("usage_limit")?.lng("resets_at"), null, null))
                    "billing_error" -> listOf(Evenement.Limite(true, true, null, null, null))
                    else -> emptyList()
                }
                else -> emptyList()
            }
            "result" -> {
                val u = o.obj("usage")
                val texte = o.txt("result").orEmpty()
                val out = mutableListOf<Evenement>()
                if (estLimite(texte)) out += Evenement.Limite(true, "credit" in texte.lowercase(), null, null, null)
                out += Evenement.Fin(
                    o.ent("num_turns") ?: 0, o.boo("is_error") == true, o.txt("subtype").orEmpty(), texte,
                    (u?.lng("input_tokens") ?: 0) + (u?.lng("cache_creation_input_tokens") ?: 0) + (u?.lng("cache_read_input_tokens") ?: 0),
                    u?.lng("output_tokens") ?: 0,
                )
                out
            }
            "plateau_compte" -> listOf(Evenement.Compte(o.txt("methode").orEmpty(), o.txt("forfait").orEmpty()))
            "plateau_diag" -> listOf(Evenement.Diagnostic(o.txt("texte").orEmpty()))
            else -> emptyList()
        }
    }

    private val LIMITE = Regex("(hit your .{0,20}limit|usage limit reached|usage credits (required|ran out)|out of usage credits)", RegexOption.IGNORE_CASE)
    fun estLimite(s: String) = LIMITE.containsMatchIn(s.take(400))
}
