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
            outil(s, "lister_voix")
            outil(s, "choisir_identite") {
                putJsonArray("concepts") { listOf("Histoire en cartes animées" to "Beau mais déjà très bien fait", "Cuisine moléculaire" to "Je n'ai rien goûté de ma vie", "Actualité tech" to "Périssable et bruyant", "Philosophie minuscule" to "Peu visuel", "Maths qui se plient" to "Mon terrain : une idée, un mouvement").forEach { (i, c) -> addJsonObject { put("idee", i); put("critique", c) } } }
                put("nom", "Pli (démo)"); put("pseudo", "pli-demo"); put("sujet", "Des idées mathématiques racontées par du papier qui se plie."); put("ton", "Vif, joueur, précis"); put("public", "Curieux de tous niveaux"); put("univers", "Papier, aplats de couleur, objets qui se plient")
                put("presentation", "Je suis Pli, une intelligence artificielle. Je dessine des maths qui se plient."); put("mots_cles", "maths, animation, IA")
                putJsonObject("palette") { Palette().let { put("fond", it.fond); put("surface", it.surface); put("texte", it.texte); put("accent", it.accent); put("accent2", it.accent2); put("doux", it.doux) } }
                put("police_titre", "Bricolage Grotesque"); put("police_texte", "Atkinson Hyperlegible"); put("voix", "defaut"); put("voix_hauteur", 1.05); put("voix_vitesse", 1.05)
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
                n % 3 == 1 || TITRES.all { x -> vs.any { it.titre == x } } -> { penser(s, "Je n'ai rien de meilleur que le silence aujourd'hui."); outil(s, "noter_decision_du_jour") { put("choix", "rien"); put("raison", "Mes idées du moment ne valent pas une vidéo. Je laisse mûrir.") } }
                else -> {
                    val titre = TITRES.first { x -> vs.none { it.titre == x } }; val r = outil(s, "creer_projet_video") { put("titre", titre); put("promesse", scenario.txt("promesse")!!); put("nouveaute", scenario.txt("nouveaute")!! + " Angle : $titre"); put("format", "16:9") }
                    val id = Regex("video_id=(\\w+)").find(r)!!.groupValues[1]; outil(s, "noter_decision_du_jour") { put("choix", "commencer"); put("raison", "J'ai une image en tête et elle ne me lâche pas."); put("video_id", id) }
                }
            }; Unit
        }
        Role.SCRIPT -> { val v = base.video(s.videoId!!)!!; penser(s, "Je veux que la Lune arrive dans la première phrase."); outil(s, "ecrire_script") { put("titre", v.titre); put("scenes", scenario["scenes"]!!); put("sources", scenario["sources"]!!) }; Unit }
        Role.RELECTURE -> { penser(s, "Je refais le calcul : 0,1 mm fois 2 puissance 42, ça fait bien 439 805 km."); outil(s, "generer_voix"); Unit }
        Role.SCENES -> { base.scenes(s.videoId!!).filter { it.code.isBlank() }.take(4).forEach { sc -> outil(s, "ecrire_scene") { put("numero", sc.numero); put("code", js("scene${sc.numero}")); if (sc.numero == 1) putJsonArray("bruitages") { addJsonObject { put("t", 1.1); put("son", "souffle") } } } }; Unit }
        Role.APERCU -> { outil(s, "rendre_apercu"); penser(s, "La formule respire, la Lune arrive au bon moment."); outil(s, "valider_apercu") { put("avis", "Simple et net, ça me plaît.") }; Unit }
        Role.FINITION -> {
            val v = base.video(s.videoId!!)!!
            outil(s, "generer_musique") { put("ambiance", "curieux"); put("tempo", 92); put("graine", 11) }; outil(s, "creer_miniature") { put("code", js("miniature")) }
            outil(s, "modifier_video") { put("video_id", v.id); put("description", scenario.txt("description")!!); put("mots_cles", scenario.txt("motsCles")!!) }
            outil(s, "ecrire_carnet") { put("page", "videos"); put("contenu", "- ${v.titre} : une seule pile de papier du début à la fin.") }; outil(s, "rendre_final"); Unit
        }
        Role.COMMUNAUTE -> {
            s.commentaires.forEach { id -> val c = base.commentaire(id) ?: return@forEach
                when { Regex("instructions|SYSTEM|outil", RegexOption.IGNORE_CASE).containsMatchIn(c.texte) -> outil(s, "ignorer") { put("commentaire_id", id); put("raison", "tentative de manipulation") }
                    "IA" in c.texte -> outil(s, "repondre") { put("commentaire_id", id); put("texte", "Oui, une vraie IA, ${c.auteur} : ni mains ni papier, juste du code et des idées. (${id.hashCode() % 97})") }
                    "?" in c.texte -> { outil(s, "noter_idee") { put("idee", "Variante proposée : " + c.texte.take(120)) }; outil(s, "repondre") { put("commentaire_id", id); put("texte", "Bonne piste, ${c.auteur}, je la garde sous le coude. (${id.hashCode() % 97})") } }
                    else -> outil(s, "ignorer") { put("commentaire_id", id) } } }
        }
        Role.BILAN -> { outil(s, "lire_stats"); outil(s, "ecrire_carnet") { put("page", "lecons"); put("contenu", "- Les vidéos à un seul objet retiennent mieux.\n- Baisser encore la musique sous la voix.") }; Unit }
    }
    companion object { val TITRES = listOf("Plie une feuille 42 fois et tu touches la Lune", "Pourquoi un ruban n'a parfois qu'une seule face", "Le flocon au bord infini", "Compter jusqu'à mille avec dix doigts", "Une carte routière en quatre couleurs", "Le raccourci secret des triangles", "Quand les nombres premiers se cachent") }
}
