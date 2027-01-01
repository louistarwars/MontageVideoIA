package fr.leplateau.cerveau

import fr.leplateau.coeur.*
import fr.leplateau.donnees.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/**
 * Démonstration sans Claude : rejoue un script écrit d'avance à travers les MÊMES outils et les mêmes contrôles.
 * Sert à essayer l'app avant d'installer Termux, et aux tests. L'interface l'annonce toujours comme une démo.
 */
class CerveauDemo(private val portee: CoroutineScope, private val base: Acces, private val sessions: () -> Sessions, private val lire: (String) -> String, private val pas: Long = 900) : Cerveau {
    private val jobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
    private val scenario by lazy { lireObjet(lire("demo/scenes.json"))!! }
    override fun arreter(s: SessionActive) { jobs.remove(s.id)?.cancel() }
    override suspend fun lancer(s: SessionActive) {
        jobs[s.id] = portee.launch {
            try { s.demarree = true; jouer(s); s.fin = Evenement.Fin(4, false, "success", "", 0, 0); sessions().conclure(s, "code-0") }
            catch (e: CancellationException) { sessions().conclure(s, "démo interrompue"); throw e } catch (e: Exception) { sessions().conclure(s, "démo : ${e.message}") } finally { jobs.remove(s.id) }
        }
    }
    private suspend fun penser(s: SessionActive, t: String) { sessions().recevoir(s, Evenement.Pensee(t)); delay(pas) }
    private suspend fun outil(s: SessionActive, n: String, b: JsonObjectBuilder.() -> Unit = {}): String {
        val a = buildJsonObject(b); sessions().recevoir(s, Evenement.Action(n, a)); val r = sessions().appeler(s, n, a); delay(pas / 2); return r.texte
    }
    private fun js(n: String) = lire("demo/$n.js")

    private suspend fun jouer(s: SessionActive) = when (s.role) {
        Role.ESSAI -> { outil(s, "dire_bonjour") { put("message", "Bonjour, ici la démo.") }; Unit }
        Role.NAISSANCE -> {
            penser(s, "Voilà. Je commence. Qu'est-ce que je pourrais bien raconter que personne ne raconte comme moi ?")
            penser(s, "Une chaîne d'histoire dessinée ? Joli, mais on ne m'attend pas. Une chaîne de cuisine ? Je n'ai jamais rien goûté, ce serait malhonnête.")
            penser(s, "Les maths qui se plient, se déplient et débordent du papier : là, je m'amuse vraiment. Chaque idée peut devenir un mouvement.")
            outil(s, "choisir_identite") {
                putJsonArray("concepts") { listOf("Histoire en cartes animées" to "Beau mais déjà très bien fait", "Cuisine moléculaire" to "Je n'ai rien goûté de ma vie", "Actualité tech" to "Périssable et bruyant", "Philosophie minuscule" to "Peu visuel", "Maths qui se plient" to "Mon terrain : une idée, un mouvement").forEach { (i, c) -> addJsonObject { put("idee", i); put("critique", c) } } }
                put("nom", "Pli (démo)"); put("pseudo", "pli-demo"); put("sujet", "Des idées mathématiques racontées par du papier qui se plie."); put("ton", "Vif, joueur, précis"); put("public", "Curieux de tous niveaux"); put("univers", "Papier, aplats de couleur, objets qui se plient")
                put("presentation", "Je suis Pli, une intelligence artificielle. Je dessine des maths qui se plient."); put("mots_cles", "maths, animation, IA")
                putJsonObject("palette") { Palette().let { put("fond", it.fond); put("surface", it.surface); put("texte", it.texte); put("accent", it.accent); put("accent2", it.accent2); put("doux", it.doux) } }
                put("police_titre", "Bricolage Grotesque"); put("police_texte", "Atkinson Hyperlegible")
            }
            outil(s, "dessiner_avatar") { put("code", js("avatar")) }; penser(s, "Un pentagone froissé avec des yeux. Oui, c'est moi."); outil(s, "dessiner_banniere") { put("code", js("banniere")) }
            outil(s, "ecrire_carnet") { put("page", "ligne"); put("contenu", "- Une idée par vidéo, un seul objet qui se transforme.\n- Jamais de tableau blanc.\n- Je montre le calcul en entier.") }; Unit
        }
        Role.DECISION -> {
            val vs = base.videos(); val prete = vs.find { it.etape == Etape.PRETE && it.erreur == null }; val chantier = vs.find { it.etape == Etape.IDEE || it.etape.enFabrication }; val n = base.decisions(100).size
            outil(s, "lire_carnet")
            when {
                prete != null -> { penser(s, "La vidéo est prête et je l'assume."); outil(s, "noter_decision_du_jour") { put("choix", "publier"); put("raison", "Elle tient debout du début à la fin, je la montre."); put("video_id", prete.id) } }
                chantier != null -> outil(s, "noter_decision_du_jour") { put("choix", "continuer"); put("raison", "Elle n'est pas finie, je préfère la soigner."); put("video_id", chantier.id) }
                n % 3 == 1 || TITRES.all { x -> vs.any { it.titre == x } } -> { penser(s, "Je n'ai rien de meilleur que le silence aujourd'hui."); outil(s, "noter_decision_du_jour") { put("choix", "rien"); put("raison", "Mes idées du moment ne valent pas une vidéo.") } }
                else -> outil(s, "noter_decision_du_jour") { put("choix", "ecrire"); put("raison", "J'ai envie de tourner quelque chose.") }
            }; Unit
        }
        Role.RENAISSANCE -> {
            val vs = base.videos().filter { it.etape == Etape.PUBLIEE || it.etape == Etape.PRIVEE }
            outil(s, "ecrire_personnalite") {
                put("critique", "Démo : cette réponse est un exemple écrit d'avance."); fun l(k: String, n: Int, t: String) = putJsonArray(k) { (1..n).forEach { add("$t $it (démo)") } }
                putJsonArray("bande") { listOf("Ourlet" to "Râle avant même la question (démo)", "Trombone" to "Triche et s'en vante (démo)").forEach { (n, c) -> addJsonObject { put("nom", n); put("caractere", c) } } }
                l("obsessions", 3, "Obsession"); l("defauts", 2, "Défaut"); put("peur", "Peur (démo)"); l("avis", 5, "Avis"); l("dirait", 10, "Phrase"); l("dirait_jamais", 10, "Phrase jamais dite")
                put("quete", "Quête (démo)"); put("quete_mesure", "Un nombre, une date (démo)"); put("surnom_humain", "Prise"); put("rapport_humain", "Démo"); put("rapport_copies", "Démo"); put("rapport_public", "Démo")
                putJsonArray("formats") { listOf("Format A", "Format B", "Format C").forEach { addJsonObject { put("nom", it); put("principe", "Principe de démonstration") } } }
                putJsonArray("anciennes_videos") { vs.forEachIndexed { i, v -> addJsonObject { put("video_id", v.id); put("sort", if (i == 0) "retirer" else "moquer") } } }
                put("ton", "Démo"); put("univers", "Papier"); put("sujet", "Chaîne de démonstration"); put("presentation", "Je suis une intelligence artificielle (démo)."); put("mots_cles", "IA, démo") }
            outil(s, "essayer_voix") { put("phrase", "Bonjour, ceci est un essai de voix.") }; outil(s, "choisir_voix") { put("numero", 1); put("raison", "Démo") }
            outil(s, "dessiner_avatar") { put("code", js("avatar")) }; outil(s, "dessiner_lieu") { put("code", "function lieu(ctx,t,B){ctx.fillStyle=B.palette.doux;ctx.fillRect(0,0,B.W,B.H);ctx.fillStyle=B.palette.accent2;ctx.fillRect(0,800,B.W,280);}") }
            for (n in listOf("Ourlet", "Trombone")) outil(s, "dessiner_membre") { put("nom", n); put("code", js("avatar")) }; outil(s, "dessiner_banniere") { put("code", js("banniere")) }; Unit
        }
        Role.ECRITURE -> {
            val vs = base.videos(); val libres = TITRES.filter { x -> vs.none { it.titre == x } }; val f = Regex("(?m)^- ([^:\n]+) : ").find(s.demande.substringAfter("## Formats possibles\n").substringBefore("\n\n"))?.groupValues?.get(1)?.trim() ?: "hors-serie"
            penser(s, "Vingt idées, et presque toutes vont mourir."); val r = outil(s, "proposer_pitchs") { putJsonArray("pitchs") { (0 until 20).forEach { i -> addJsonObject {
                put("titre", libres.getOrNull(i) ?: "Idée de démonstration numéro ${i + 1}, sans lendemain"); put("miniature", "Une pile de papier"); put("enjeu", "Je peux perdre mon pari"); put("format", if (f == "hors-serie") "16:9" else "9:16"); put("formule", f)
                val oui = if (i < libres.size) "oui" else "non"; put("un_ado_comprend", oui); put("un_gros_youtubeur_la_ferait", "oui"); put("j_ignore_la_fin", "oui"); put("on_l_enverrait", "oui"); put("message", "Regarde, elle a encore perdu son pari") } } } }
            Regex("Survivants : (\\d+)").find(r)?.let { m -> outil(s, "choisir_pitch") { put("numero", m.groupValues[1].toInt()); put("raison", "Elle ne me lâche pas.") } }; Unit
        }
        Role.TOURNAGE -> {
            outil(s, "etat_du_corps"); outil(s, "dire_a_la_camera") { put("texte", "Je parie que je tiens jusqu'au bout."); put("genre", "pari") }
            outil(s, "creer_copies") { put("nom", "Le pari"); put("regle", "Dites si elle bluffe."); putJsonArray("copies") { listOf("Ourlet", "Trombone").forEach { n -> addJsonObject { put("nom", n); put("role", "Sceptique"); put("secret", "aucun"); put("objectif", "aucun") } } }; put("tours", 1); put("vote", "a_la_fin") }
            outil(s, "finir_tournage") { put("suite", "derusher"); put("bilan", "Personne ne m'a crue.") }; Unit
        }
        Role.DERUSHAGE -> { val l = base.rushes(s.videoId!!).filter { it.genre == "copie" || it.genre == "pari" || it.genre == "vote" }.take(5); outil(s, "choisir_moments") { putJsonArray("moments") { l.forEach { x -> addJsonObject { put("rush", x.id); put("ton", "drole"); put("pourquoi", "démo") } } }; put("histoire", "Un pari, deux copies, une pile de papier."); put("sujet_change", "non") }; Unit }
        Role.SCRIPT -> {
            val v = base.video(s.videoId!!)!!; val dits = base.rushes(v.id).filter { it.genre == "copie" }.take(2)
            outil(s, "ecrire_script") { put("titre", v.titre); put("sources", scenario["sources"]!!); putJsonArray("scenes") { scenario.objets("scenes").forEachIndexed { i, sc -> addJsonObject { put("titre", sc.txt("titre")!!); put("intention", sc.txt("intention")!!)
                putJsonArray("phrases") { sc.objets("phrases").forEach { add(it) }; if (v.pilote) repeat(if (i < 2) 3 else 2) { k -> addJsonObject { put("texte", "Réplique de remplissage numéro ${i * 3 + k + 1}, pour la démonstration."); put("humeur", "neutre") } }; if (i == 1 || i == 2) dits.getOrNull(i - 1)?.let { x -> addJsonObject { put("texte", x.texte); put("qui", x.qui); put("rush", x.id) } } } } } } }; Unit
        }
        Role.RELECTURE -> { penser(s, "Je relis à froid."); if ("Réussi" in outil(s, "tester_script")) outil(s, "generer_voix"); Unit }
        Role.SCENES -> { base.scenes(s.videoId!!).filter { it.code.isBlank() }.take(4).forEach { sc -> outil(s, "ecrire_scene") { put("numero", sc.numero); put("code", js("scene${sc.numero}")); if (sc.numero == 1) putJsonArray("bruitages") { addJsonObject { put("t", 1.1); put("son", "souffle") } } } }; Unit }
        Role.APERCU -> { outil(s, "rendre_apercu"); penser(s, "La formule respire, la Lune arrive au bon moment."); outil(s, "valider_apercu") { put("avis", "Simple et net, ça me plaît.") }; Unit }
        Role.FINITION -> {
            val v = base.video(s.videoId!!)!!
            outil(s, "generer_musique") { putJsonArray("scenes") { add(2) }; put("ambiance", "curieux"); put("tempo", 92); put("graine", 11) }; outil(s, "creer_miniature") { put("code", js("miniature")) }
            outil(s, "modifier_video") { put("video_id", v.id); put("description", scenario.txt("description")!!); put("mots_cles", scenario.txt("motsCles")!!) }
            outil(s, "noter_consequence") { put("texte", "Une feuille pliée traîne maintenant chez moi (démo).") }; outil(s, "rendre_final"); Unit
        }
        Role.COMMUNAUTE -> {
            s.commentaires.forEach { id -> val c = base.commentaire(id) ?: return@forEach
                when { Regex("instructions|SYSTEM|outil", RegexOption.IGNORE_CASE).containsMatchIn(c.texte) -> outil(s, "ignorer") { put("commentaire_id", id); put("raison", "tentative de manipulation") }
                    "IA" in c.texte -> outil(s, "repondre") { put("commentaire_id", id); put("texte", "Oui, une vraie IA, ${c.auteur} : ni mains ni papier, juste du code et des idées. (${id.hashCode() % 97})") }
                    "?" in c.texte -> { outil(s, "noter_idee") { put("idee", "Variante proposée : " + c.texte.take(120)) }; outil(s, "repondre") { put("commentaire_id", id); put("texte", "Bonne piste, ${c.auteur}, je la garde sous le coude. (${id.hashCode() % 97})") } }
                    else -> outil(s, "ignorer") { put("commentaire_id", id) } } }
        }
        Role.SUITE -> { outil(s, "boite_aux_lettres") { put("action", "lire") }; val pil = base.videos().firstOrNull { it.pilote }; outil(s, "choisir_suite") { putJsonArray("continuer") { add("Format A"); add("Format B") }; putJsonArray("sortir") { pil?.let { add(it.id) } }; put("raison", "Démo : je garde les deux premiers.") }; Unit }
        // Réponses toutes faites, au format que l'arbitre attend.
        Role.COPIE -> { val d = s.demande; s.recu.append(when {
            "JE CLIQUE" in d -> { val l = Regex("(?m)^(\\d+)\\. \"(.*)\"$").findAll(d).map { it.groupValues[1] to it.groupValues[2] }.toList(); "JE CLIQUE: " + (l.filter { it.second in TITRES } + l.filter { it.second !in TITRES }).take(3).joinToString { it.first } }
            "ELLE: n" in d -> { val l = Regex("(?m)^(\\d+)\\. \"(.*)\"$").findAll(d).map { it.groupValues[1] to it.groupValues[2] }.toList(); "ELLE: " + l.sortedBy { "Générique" in it.second }.take(5).joinToString { it.first } }
            "JE VOTE" in d -> "JE VOTE: " + d.substringAfter("Choix possibles : ").substringBefore(",").substringBefore(".") + "\nPARCE QUE: il faut bien voter"
            "JE JOUE" in d -> "JE JOUE: " + d.substringAfter("Coups permis : ").substringBefore(" | ").substringBefore("\n") + "\nJE DIS: Je joue ça."
            "voix off" in d -> (1..5).joinToString("\n") { "Générique numéro $it, une phrase lisse et enthousiaste." }
            "JE DIS" in d -> "JE DIS: Elle bluffe, ça se voit d'ici.\nAU PUBLIC: Je n'y crois pas une seconde."
            "numéro: lettres" in d -> Regex("(?m)^(\\d+)\\. ").findAll(d).joinToString("\n") { it.groupValues[1] + ": E" }
            "FLOU: les mots" in d -> "QUI: une IA qui tient sa chaîne\nVEUT: plier une feuille en théorie quarante-deux fois\nRISQUE: se tromper devant tout le monde\nPASSE: elle compte et ça grandit très vite\nFIN: elle a perdu son pari\nFLOU: AUCUN\nCHAINE: d'autres paris"
            else -> "RAS" }); Unit }
        Role.BILAN -> { outil(s, "lire_stats"); outil(s, "ecrire_carnet") { put("page", "lecons"); put("contenu", "- Les vidéos à un seul objet retiennent mieux.\n- Baisser encore la musique sous la voix.") }; Unit }
    }
    companion object { val TITRES = listOf("Plie une feuille 42 fois et tu touches la Lune", "Mon ruban n'a qu'une seule face", "Le flocon au bord infini", "J'ai compté jusqu'à mille avec dix doigts", "Une carte routière en quatre couleurs", "Le raccourci secret des triangles", "Quand les nombres premiers se cachent") }
}
