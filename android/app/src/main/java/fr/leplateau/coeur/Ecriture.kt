package fr.leplateau.coeur

import java.text.Normalizer

/** Ce que le code sait refuser tout seul : la forme de l'exposé, jamais un sujet. */
object Slop {
    private fun net(s: String) = s.lowercase().replace('’', '\'').replace(Regex("[\\s\\u00a0\\u202f]+"), " ").trim(' ', '«', '»', '"')
    private val TITRES = Regex("^(pourquoi|comment|voici|saviez-vous|le saviez-vous|savais-tu|tout savoir|qu'est-ce qu|top \\d+|\\d+ (choses|raisons|faits|astuces))\\b")
    private val INTERDITS = listOf(
        Regex("bienvenue (sur|dans) (ma|cette|la) (chaîne|vidéo)") to "« bienvenue sur ma chaîne »",
        Regex("(dans|pour) cette vidéo,? (nous allons|on va|je vais|vous allez|tu vas)") to "« dans cette vidéo, nous allons »",
        Regex("(abonne-toi|abonnez-vous|n'oublie[zs]? pas de (liker|t'abonner|vous abonner|mettre un))") to "l'appel à s'abonner",
        Regex("(bonjour|salut) à tou(s|tes)") to "« bonjour à tous »",
        Regex("plongeons (ensemble|dans)|accroche[z-]*(toi|vous)|sans plus attendre") to "la formule de présentateur",
    )
    private val FIN_QUESTION = Regex("(qu'en pense[sz]|dis-moi en commentaire|dites-moi en commentaire|dis-le(-moi)? en commentaire|et (toi|vous),? .{0,40}\\?$)")
    private val MORALE = Regex("(^|\\b)(la morale|moralité|au fond,|finalement,|en conclusion|pour conclure|ce qu'il faut retenir|la leçon|comme quoi|et si, au fond|c'est peut-être ça)")

    fun titre(t: String): String? = if (TITRES.containsMatchIn(net(t))) "Le titre « $t » a une forme d'exposé (Pourquoi, Comment, Voici, Saviez-vous…). Raconte ce qui t'arrive." else null

    /** `siennes` = ses propres phrases, dans l'ordre, sans les citations. */
    fun script(siennes: List<String>): List<String> {
        val p = siennes.map(::net); val out = ArrayList<String>()
        p.forEachIndexed { i, s -> INTERDITS.filter { it.first.containsMatchIn(s) }.forEach { out += "${it.second}, dans « ${siennes[i].take(70)} »" } }
        p.firstOrNull()?.let { if (it.endsWith("?") && it.split(' ').size > 5) out += "une question rhétorique en ouverture : « ${siennes[0].take(80)} »" }
        p.takeLast(2).forEachIndexed { i, s -> val brut = siennes.takeLast(2)[i].take(80); if (FIN_QUESTION.containsMatchIn(s)) out += "la question automatique de fin : « $brut »"; if (MORALE.containsMatchIn(s)) out += "une morale en conclusion : « $brut »" }
        val trois = siennes.filter { Regex("\\p{L}+, (\\p{L}+ ?){1,4}(,)? et (\\p{L}+)").containsMatchIn(it) }; if (trois.size >= 3) out += "des listes de trois à répétition : « ${trois[0].take(60)} », « ${trois[1].take(60)} »"
        return out.distinct()
    }
    /** Décor fainéant dans le code d'une scène. */
    fun scene(code: String): String? {
        if (Regex("particule|particle|confetti|starfield", RegexOption.IGNORE_CASE).containsMatchIn(code)) return "Des particules : c'est l'habillage de toutes les chaînes IA. Mets quelque chose qui se passe."
        if ("Gradient(" in code) for (m in Regex("#([0-9a-fA-F]{6})").findAll(code.substring(code.indexOf("Gradient(")).take(600))) { val (r, g, b) = m.groupValues[1].chunked(2).map { it.toInt(16) }; if (b > 110 && r > 60 && g < minOf(r, b) * .75 && r < b * 1.15) return "Un dégradé violet : c'est la signature du contenu IA. Prends un aplat, ou une vraie lumière dans ton lieu." }
        return null
    }
    /** Une chaîne qui se regarde le nombril : sa mémoire, son carnet, ses réveils, sa batterie, ses ordres à elle-même. Personne ne clique là-dessus. */
    private val NOMBRIL = Regex("\\b(ma|sa|ta) (mémoire|batterie)\\b|\\b(mon|son|ton) (carnet|réveil|forfait|prompt|humain|code source|téléphone)\\b|\\b(mes|ses|tes) (copies|sessions|réveils|règles à moi)\\b|\\b(une|ma|sa|la) copie (de moi|d'elle|neuve)|copies de (moi|elle)\\b|\\b(je me|elle se|tu te) (réveill|rallum|recopi|dupliqu)|\\b(m'|s'|me |se )(éteins|éteint|éteindre|effac)|\\b(moi|elle|version de moi) (précédente?|d'avant|d'hier)\\b|\\bandroid\\b|promesses? (que je me|signée)|ordres? (que je me|scellé)|(quand|chaque fois que) (le téléphone|l'appli)")
    fun nombril(s: String): String? = NOMBRIL.find(net(s))?.let { "« ${it.value.trim()} » : ça parle de ta vie dans le téléphone, et ça n'intéresse personne. Un concept se comprend sans rien savoir de toi." }
    /** Les exemples de l'humain donnent la barre, elle n'a pas le droit de les reprendre. */
    private val EXEMPLES = listOf("j'ai enfermé 8 copies de moi une seule sait qu'elle ment", "vous votez je garde ma mémoire ou je l'efface", "mon humain a 3 heures pour annuler cette vidéo", "j'ai laissé ma chaîne à ma pire copie pendant une semaine", "dessinez-moi un corps je garde le plus voté")
    private fun mots(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("[^a-z0-9 ]"), " ").split(' ').filter { it.length > 3 }.toSet()
    fun reprise(s: String): Boolean { val x = mots(s); return EXEMPLES.any { e -> val y = mots(e); (x intersect y).size >= maxOf(3, (y.size * .6).toInt()) } }
}

/** Retire ce qui ne doit jamais sortir : secrets, adresses, coordonnées. */
object Masque {
    private val REGLES = listOf(
        Regex("[\\w.+-]+@[\\w-]+\\.[\\w.-]+") to "[adresse]",
        Regex("\\b(ya29|sk-ant|sk|ghp|gho|AIza|Bearer|eyJ)[\\w.\\-]{12,}") to "[secret]",
        Regex("\\b[0-9a-fA-F]{20,}\\b") to "[secret]",
        Regex("https?://(127\\.0\\.0\\.1|localhost|10\\.|192\\.168\\.)\\S*") to "[adresse interne]",
        Regex("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b") to "[adresse IP]",
        Regex("(\\+33|\\b0)\\s?[1-9]([ .-]?\\d{2}){4}\\b") to "[téléphone]",
        Regex("\\b[A-Z]{2}\\d{2}( ?[A-Z0-9]{4}){4,}") to "[compte]",
        Regex("/(data|storage|home|root)/\\S+") to "[chemin]",
        Regex("\\b[A-Za-z0-9_-]{40,}\\b") to "[secret]",
    )
    fun nettoyer(s: String, enPlus: List<String> = emptyList()): String { var r = s; enPlus.filter { it.length >= 4 }.forEach { r = r.replace(it, "[privé]", ignoreCase = true) }; REGLES.forEach { (re, par) -> r = r.replace(re, par) }; return r }
}

/** L'arbitre des parties entre copies : il lit les réponses et compte, sans jamais interpréter. */
object Arbitre {
    /** `aPart` : une réplique face caméra, que les spectateurs entendent et pas les autres copies. */
    class Prise(val aPart: String, val dit: String)
    /** Ce qui suit « CLE : », jusqu'à la prochaine étiquette en début de ligne : « si je dis… » au milieu d'une phrase n'en est pas une. */
    private fun apres(s: String, cle: String, fins: List<String>): String? {
        fun etiquette(k: String) = Regex("(?im)^[\\s*#>_-]*" + Regex.escape(k) + "[\\s*_]*:")
        val r = etiquette(cle).find(s)?.let { s.substring(it.range.last + 1) } ?: s.indexOf(cle, ignoreCase = true).takeIf { it >= 0 }?.let { s.substring(it + cle.length) } ?: return null
        val x = r.trimStart(' ', ':', '*'); val f = fins.mapNotNull { k -> if (k == "\n") x.indexOf('\n').takeIf { it >= 0 } else etiquette(k).find(x)?.range?.first }.minOrNull() ?: x.length
        return sansGuillemets(x.substring(0, f).trim(' ', '*', '\n'))
    }
    /** Retire les guillemets qui entourent toute la réplique, jamais ceux d'une citation à l'intérieur. */
    private fun sansGuillemets(x: String): String { for ((a, b) in listOf('«' to '»', '"' to '"', '“' to '”')) if (x.length > 1 && x.first() == a && x.last() == b && x.substring(1, x.length - 1).none { it == a || it == b }) return x.substring(1, x.length - 1).trim(); return x }
    fun prise(s: String): Prise = Prise(apres(s, "AU PUBLIC", listOf("JE DIS")).orEmpty().take(500), (apres(s, "JE DIS", listOf("AU PUBLIC", "JE VOTE")) ?: s.trim()).take(700).ifEmpty { "…" })
    private fun n(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("[^a-z0-9 ]"), "").trim()
    /** Le nom choisi, seulement s'il est dans la liste ; null = bulletin nul. */
    fun choix(s: String, cle: String, possibles: List<String>): String? {
        val x = n(apres(s, cle, listOf("AU PUBLIC", "PARCE QUE", "\n")) ?: s.lines().lastOrNull { it.isNotBlank() }.orEmpty())
        possibles.find { n(it) == x }?.let { return it }
        val vus = possibles.filter { p -> n(p).isNotEmpty() && Regex("(^| )" + Regex.escape(n(p)) + "( |$)").containsMatchIn(x) }
        return vus.maxByOrNull { it.length }?.takeIf { m -> vus.all { n(it) in n(m) } }
    }
    fun numeros(s: String, cle: String, max: Int, combien: Int): List<Int> = Regex("\\d+").findAll(apres(s, cle, listOf("\n")) ?: s).map { it.value.toInt() }.filter { it in 1..max }.distinct().take(combien).toList()
    /** « 1: OUI, parce que » pour chaque idée. */
    fun avis(s: String, n: Int): Map<Int, Pair<Boolean, String>> = Regex("(?im)^[\\s*#-]*(\\d+)[\\s*]*[:.)]+[\\s*]*(OUI|NON)\\b[\\s*,:.;-]*(.*)$").findAll(s).map { it.groupValues }.filter { it[1].toInt() in 1..n }.associate { it[1].toInt() to (it[2].equals("OUI", true) to it[3].trim().take(160)) }
    private val SUIS_IA = Regex("\\b(IA|intelligences? artificielles?)\\b", RegexOption.IGNORE_CASE)
    /** L'introduction d'une vidéo longue : avant 45 secondes, elle a dit son nom, qu'elle est une IA, et présenté sa bande. `debut` = (qui, texte). */
    fun intro(debut: List<Pair<String, String>>, nom: String, bande: List<String>): List<String> { val elle = debut.filter { it.first.isEmpty() }.joinToString(" ") { it.second }; val tout = " " + n(elle).replace(Regex(" +"), " ") + " "; fun dit(x: String) = " ${n(x)} " in tout
        return listOfNotNull("dire que tu es une IA".takeIf { !SUIS_IA.containsMatchIn(elle) }, "dire ton nom, $nom".takeIf { nom.isNotEmpty() && !dit(nom) }, bande.filter { !dit(it) }.takeIf { it.isNotEmpty() }?.let { "présenter ${it.joinToString(", ")}" }) }
    /** Ce qui manque au récit d'un spectateur pour dire qu'il a compris. */
    fun incompris(s: String, flouMax: Int = 5, premiere: Boolean = false, /** La vidéo doit dire que celle qui anime est une IA. */ ia: Boolean = premiere): List<String> { val cles = listOf("CHAINE", "QUI", "VEUT", "RISQUE", "PASSE", "FIN", "FLOU"); val l = cles.associateWith { apres(s, it, listOf("\n")).orEmpty().trim() }; val out = ArrayList<String>()
        if (ia && !Regex("\\bIA\\b|intelligence artificielle|robot|machine|ordinateur|programme|logiciel|assistante? virtuel", RegexOption.IGNORE_CASE).containsMatchIn(l["QUI"]!! + " " + l["PASSE"]!!)) out += "il n'a pas compris que celle qui anime est une IA"
        listOf("VEUT" to "il ne sait pas quel est le but", "RISQUE" to "il ne voit pas ce qui est en jeu, ni pourquoi rester", "PASSE" to "il ne sait pas ce qui s'est passé", "FIN" to "il ne sait pas comment ça finit", "CHAINE" to "il ne sait pas ce qu'on verra sur ta chaîne").filter { premiere || it.first != "CHAINE" }.forEach { (k, m) -> if (l[k]!!.trim(' ', '.', '«', '»').let { it.isEmpty() || it.startsWith("?") }) out += m }
        val flou = l["FLOU"]!!.split(';').map { it.trim(' ', '.') }.filter { it.isNotEmpty() && !it.startsWith("aucun", true) }; if (flou.size > flouMax) out += "${flou.size} mots ou références jamais expliqués : ${flou.joinToString().take(500)}"
        return out }
    class Depouillement(val voix: Map<String, Int>, val nuls: Int, /** null en cas d'égalité. */ val gagnant: String?) { val texte get() = voix.entries.sortedByDescending { it.value }.joinToString { "${it.key} : ${it.value}" } + if (nuls > 0) ", nuls : $nuls" else "" }
    fun depouiller(bulletins: List<String?>, possibles: List<String>): Depouillement { val v = possibles.associateWith { p -> bulletins.count { it == p } }; val m = v.values.maxOrNull() ?: 0; return Depouillement(v, bulletins.count { it == null }, v.filter { it.value == m && m > 0 }.keys.singleOrNull()) }
    /** Vote du public : un compte, une voix, et seulement les choix annoncés. La dernière voix d'un compte compte. */
    fun public(coms: List<Pair<String, String>>, choix: List<String>): Depouillement {
        val par = LinkedHashMap<String, String?>(); coms.forEach { (compte, t) -> val x = " " + n(t.take(400)) + " "; val vus = choix.filterIndexed { i, c -> " ${n(c)} " in x || x.trim() == "${i + 1}" || x.trim() == n(c) }; if (vus.size == 1) par[compte] = vus[0] }
        return depouiller(par.values.toList(), choix)
    }
    /** Citation fidèle, à la ponctuation près. Des points de suspension autorisent une coupe. */
    fun cite(citation: String, source: String): Boolean { val s = " " + n(source).replace(Regex(" +"), " ") + " "; var pos = 0; val bouts = citation.split("…", "[...]", "...").map { n(it).replace(Regex(" +"), " ") }.filter { it.isNotEmpty() }; if (bouts.isEmpty()) return false; for (b in bouts) { val i = s.indexOf(" $b ", pos); if (i < 0) return false; pos = i + b.length }; return true }
}

/** Une question posée à toute la bande. Chacun répond sans connaître la réponse des autres ; les points sont comptés ici, jamais par une IA. */
@kotlinx.serialization.Serializable
data class QuestionManche(val texte: String, val points: String = "aucun", val choix: List<String> = emptyList(), val bonne: String? = null, val unite: String = "")
@kotlinx.serialization.Serializable
data class Manche(val id: String, val nom: String, val questions: List<QuestionManche>, val reponses: List<Map<String, String>>, val gagnants: List<List<String>>, /** Ce qui s'affiche sous chacun après la question. */ val scores: List<Map<String, String>>)
object Scores {
    /** Comment on gagne le point : bonne réponse, nombre le plus proche, réponse que personne d'autre n'a, même réponse qu'un autre, ou rien à gagner. */
    val REGLES = listOf("bonne_reponse", "plus_proche", "seul_a_le_dire", "comme_un_autre", "aucun")
    private fun n(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\b(le|la|les|l|un|une|des|du|de)\\b"), " ").replace(Regex(" +"), " ").trim()
    fun nombre(s: String): Double? { val x = s.replace(Regex("(?<=\\d)[ .\u00a0\u202f'](?=\\d{3}(\\D|$))"), ""); val m = Regex("-?\\d+([.,]\\d+)?").find(x) ?: return null; val v = m.value.replace(',', '.').toDoubleOrNull() ?: return null; val apres = x.substring(m.range.last + 1).trimStart().lowercase(); return v * when { apres.startsWith("milliard") -> 1e9; apres.startsWith("million") -> 1e6; apres.startsWith("mille") -> 1e3; else -> 1.0 } }
    fun gagnants(q: QuestionManche, rep: Map<String, String>): List<String> = when (q.points) {
        "bonne_reponse" -> rep.filter { q.bonne != null && n(it.value) == n(q.bonne) }.keys.toList()
        "plus_proche" -> { val b = q.bonne?.let(::nombre); val e = rep.mapNotNull { (k, v) -> nombre(v)?.let { k to kotlin.math.abs(it - (b ?: 0.0)) } }; val m = e.minOfOrNull { it.second }; if (b == null || m == null) emptyList() else e.filter { it.second == m }.map { it.first } }
        "seul_a_le_dire" -> rep.filter { (k, v) -> rep.none { it.key != k && n(it.value) == n(v) } }.keys.toList()
        "comme_un_autre" -> rep.filter { (k, v) -> rep.any { it.key != k && n(it.value) == n(v) } }.keys.toList()
        else -> emptyList()
    }
    /** « 3 | sa réponse | ce qu'il dit » */
    fun lignes(s: String, max: Int): Map<Int, Pair<String, String>> = Regex("(?m)^[\\s*#-]*(\\d+)[\\s*]*\\|([^|\n]+)\\|(.+)$").findAll(s).map { it.groupValues }.filter { it[1].toInt() in 1..max }.associate { it[1].toInt() to (it[2].trim(' ', '*', '«', '»', '"').take(60) to it[3].trim(' ', '*', '«', '»', '"', '|').take(300)) }.filter { it.value.first.isNotEmpty() && it.value.second.isNotEmpty() }
    fun repliques(s: String, max: Int): Map<Int, String> = Regex("(?m)^[\\s*#-]*(\\d+)[\\s*]*\\|(.+)$").findAll(s).map { it.groupValues }.filter { it[1].toInt() in 1..max }.associate { it[1].toInt() to it[2].trim(' ', '*', '«', '»', '"', '|').take(300) }.filter { it.value.isNotEmpty() }
}
