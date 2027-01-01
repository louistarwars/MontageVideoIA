package fr.leplateau.cerveau

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import fr.leplateau.BuildConfig
import fr.leplateau.coeur.*
import fr.leplateau.donnees.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.util.concurrent.ConcurrentHashMap

enum class Motif { FINI, TOURS, LIMITE, DEPENSE, ECHEC, REFUS, INTERROMPU }
class Issue(val motif: Motif, val detail: String = "", val tours: Int = 0)

class SessionActive(
    val id: String, val role: Role, val videoId: String?, val modele: String, val tours: Int,
    val systeme: String, val demande: String,
    /** Commentaires autorisés dans cette session. */
    val commentaires: Set<String> = emptySet(),
) {
    /** Jeton propre à la session : il n'ouvre que les outils de ce rôle, et meurt avec elle. */
    val jeton = Reglages.aleatoire()
    val outils = Catalogue.pour(role)
    val issue = CompletableDeferred<Issue>()
    @Volatile var dernierSigne = 0L
    @Volatile var demarree = false
    @Volatile var outilsEnCours = 0
    @Volatile var fin: Evenement.Fin? = null
    @Volatile var limite: Evenement.Limite? = null
    val ouverte: Boolean get() = !issue.isCompleted
    /** Ce qu'une copie a répondu. */
    val recu = StringBuffer()
}

/** Ce qui fait tourner une session : le vrai Claude Code dans Termux, ou la démo. */
interface Cerveau { suspend fun lancer(s: SessionActive); fun arreter(s: SessionActive) }

/** Demande à Termux de lancer Claude Code, par l'intent officiel RUN_COMMAND. */
class PontTermux(private val ctx: Context) : Cerveau {
    fun installe(): String? = runCatching { ctx.packageManager.getPackageInfo("com.termux", 0).versionName }.getOrNull()
    fun autorise() = ctx.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun commande(vararg args: String) {
        if (installe() == null) throw IllegalStateException("Termux n'est pas installé")
        if (!autorise()) throw IllegalStateException("l'autorisation « exécuter des commandes dans Termux » manque")
        val i = Intent("com.termux.RUN_COMMAND").setClassName("com.termux", "com.termux.app.RunCommandService")
            .putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/plateau")
            .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", args)
            .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            .putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", "Le Plateau")
        ctx.startForegroundService(i)
    }
    override suspend fun lancer(s: SessionActive) = commande("session", s.id)
    override fun arreter(s: SessionActive) { runCatching { commande("arret", s.id) } }
    companion object { const val PERMISSION = "com.termux.permission.RUN_COMMAND" }
}

/** Registre des sessions + routes du serveur local. */
class Sessions(
    private val ctx: Context, private val base: Acces, private val reglages: Reglages, private val horloge: Horloge,
    private val portee: CoroutineScope, private val executer: suspend (SessionActive, String, JsonObject) -> ResultatOutil,
    port: Int = PORT,
) {
    val serveur = ServeurHttp(port, ::router)
    val url get() = "http://127.0.0.1:${serveur.portReel}"
    private val actives = ConcurrentHashMap<String, SessionActive>()
    @Volatile private var code: Pair<String, Long>? = null
    val enCours: SessionActive? get() = actives.values.firstOrNull { it.ouverte && it.role != Role.COPIE }

    fun codeAppairage(): String { val c = Reglages.aleatoire(5); code = c to horloge.maintenant() + 15 * 60_000; return c }

    suspend fun mener(s: SessionActive, cerveau: Cerveau, demarrageMs: Long = 150_000): Issue {
        s.dernierSigne = horloge.maintenant(); actives[s.id] = s
        base.mettre(SessionIA(s.id, s.role.name, s.videoId, s.modele, horloge.maintenant(), jour = Temps.jour(horloge.maintenant())))
        val issue = try {
            cerveau.lancer(s)
            withTimeoutOrNull(3 * 3_600_000L) {
                val garde = launch { val t0 = System.nanoTime(); while (true) { delay(5000)
                    if (!s.demarree && (System.nanoTime() - t0) / 1_000_000 > demarrageMs) s.issue.complete(Issue(Motif.ECHEC, "Termux n'a pas répondu"))
                    if (s.demarree && s.outilsEnCours == 0 && horloge.maintenant() - s.dernierSigne > 12 * 60_000) s.issue.complete(Issue(Motif.ECHEC, "Claude Code ne donne plus signe de vie")) } }
                val r = s.issue.await(); garde.cancel(); r
            } ?: Issue(Motif.ECHEC, "session trop longue")
        } catch (e: CancellationException) { s.issue.complete(Issue(Motif.INTERROMPU)); cerveau.arreter(s); cloturer(s, Issue(Motif.INTERROMPU)); throw e }
        catch (e: Exception) { Issue(Motif.ECHEC, e.message ?: "démarrage impossible") }
        s.issue.complete(issue)
        if (issue.motif != Motif.FINI) cerveau.arreter(s)
        cloturer(s, issue); return issue
    }

    private suspend fun cloturer(s: SessionActive, i: Issue) = withContext(NonCancellable) {
        actives.remove(s.id); val f = s.fin
        base.session(s.id)?.let { base.mettre(it.copy(fin = horloge.maintenant(), etat = i.motif.name.lowercase(), tours = f?.tours ?: i.tours, jetonsEntree = f?.jetonsEntree ?: 0, jetonsSortie = f?.jetonsSortie ?: 0)) }
    }

    fun interrompre() = actives.values.forEach { it.issue.complete(Issue(Motif.INTERROMPU)) }

    fun recevoir(s: SessionActive, e: Evenement) {
        s.dernierSigne = horloge.maintenant(); s.demarree = true
        when (e) {
            is Evenement.Pensee -> if (s.role == Role.COPIE) s.recu.append(e.texte).append('\n') else dire(s, "pensee", e.texte)
            is Evenement.Fenetres -> reglages.changer { it.copy(forfait5h = e.cinqHeures ?: it.forfait5h, forfaitSemaine = e.semaine ?: it.forfaitSemaine) }
            is Evenement.Action -> dire(s, "action", Phrases.action(e.outil, e.arguments))
            is Evenement.Limite -> {
                if (e.utilisation != null) reglages.changer { it.copy(utilisation = e.utilisation, utilisationFin = (e.resetEpoch ?: 0) * 1000, limiteType = e.type ?: it.limiteType) }
                if (e.atteinte) { val f = s.limite; s.limite = Evenement.Limite(true, e.depense || f?.depense == true, e.resetEpoch ?: f?.resetEpoch, e.type ?: f?.type, e.utilisation)
                    // Un usage payant s'annonce : on coupe tout de suite, sans attendre la fin.
                    if (e.depense) s.issue.complete(Issue(Motif.DEPENSE)) }
            }
            is Evenement.Fin -> s.fin = e
            is Evenement.Compte -> if (e.methode.isNotEmpty()) reglages.changer { it.copy(diag = it.diag + ("methode" to e.methode) + ("forfait" to e.forfait)) }
            is Evenement.Diagnostic -> dire(s, "systeme", Phrases.refus(e.texte) ?: e.texte)
        }
    }
    fun dire(s: SessionActive, genre: String, t: String) { portee.launch { base.ajouter(Pensee(session = s.id, ts = horloge.maintenant(), genre = genre, texte = t.take(1500))) } }

    fun conclure(s: SessionActive, code: String) {
        val f = s.fin; val l = s.limite
        val i = when {
            l?.depense == true -> Issue(Motif.DEPENSE)
            // Une alerte passagère n'arrête pas une session qui s'est bien finie.
            f != null && !f.erreur -> Issue(Motif.FINI, tours = f.tours)
            l != null -> Issue(Motif.LIMITE, l.type.orEmpty())
            f?.motif == "error_max_turns" -> Issue(Motif.TOURS, tours = f.tours)
            code == "claude-absent" -> Issue(Motif.ECHEC, "Claude Code n'est pas installé dans Ubuntu")
            code == "claude-deconnecte" -> Issue(Motif.ECHEC, "Claude Code n'est plus connecté à ton compte")
            code == "connexion-payante" -> Issue(Motif.DEPENSE, "Claude Code est connecté avec une clé facturée, pas avec ton forfait")
            f != null && Phrases.refus(f.texte) != null -> Issue(Motif.REFUS, Phrases.refus(f.texte)!!)
            else -> Issue(Motif.ECHEC, (f?.texte?.takeIf { it.isNotBlank() } ?: code).take(300))
        }
        s.issue.complete(i)
    }

    suspend fun appeler(s: SessionActive, nom: String, args: JsonObject): ResultatOutil {
        if (!s.ouverte || reglages.v.pause) throw RefusOutil("La session est terminée : arrête-toi maintenant.")
        if (s.outils.none { it.nom == nom }) throw RefusOutil("Outil non autorisé dans cette session.")
        s.outilsEnCours++; try { return executer(s, nom, args) } finally { s.outilsEnCours--; s.dernierSigne = horloge.maintenant() }
    }

    private fun router(r: Requete): Reponse {
        val c = r.chemin.trim('/').split('/')
        if (c[0] == "i" && c.size == 2 && r.methode == "GET") {
            val v = code; if (v == null || v.first != c[1] || v.second < horloge.maintenant()) return Reponse.texte("echo 'Code expiré : reprends la commande affichée dans l’app.'\n", 200)
            code = null; return Reponse.texte(actif("termux/appairage.sh").replace("__URL__", url).replace("__JETON__", reglages.jetonLocal))
        }
        if (c[0] == "mcp") {
            val s = actives.values.find { it.id == c.getOrNull(1) && Memes.egal(it.jeton, r.jeton) } ?: return Reponse.texte("interdit", 401)
            if (r.methode != "POST") return Reponse(405)
            val corps = r.texte(); s.demarree = true
            return Mcp.traiter(corps, s.outils.filter { it.nom !in Catalogue.RANGES }) { n, a -> runBlocking { appeler(s, n, a) } }
        }
        if (!Memes.egal(reglages.jetonLocal, r.jeton)) return Reponse.texte("interdit", 401)
        return when (c[0]) {
            "termux" -> if (c.getOrNull(1) in setOf("run.sh", "plateau")) Reponse.texte(actif("termux/${c[1]}")) else Reponse(404)
            "diag" -> { val o = lireObjet(r.texte(20_000)) ?: return Reponse(400); val m = o.keys.associateWith { o.txt(it).orEmpty().take(60) }; reglages.changer { it.copy(diag = it.diag + m, diagLe = horloge.maintenant()) }; Reponse.texte("ok") }
            "session" -> {
                val s = actives[c.getOrNull(1).orEmpty()]?.takeIf { it.ouverte } ?: return Reponse(410)
                when (c.getOrNull(2)) {
                    "mcp.json" -> if (s.outils.isEmpty()) Reponse.json("{\"mcpServers\":{}}") else Reponse.json(buildJsonObject { putJsonObject("mcpServers") { putJsonObject("plateau") { put("type", "http"); put("url", "$url/mcp/${s.id}"); putJsonObject("headers") { put("Authorization", "Bearer ${s.jeton}") }; put("timeout", 1_500_000); put("alwaysLoad", true) } } }.toString())
                    "systeme.txt" -> Reponse.texte(s.systeme)
                    "demande.txt" -> Reponse.texte(s.demande)
                    "reglage.txt" -> Reponse.texte("${s.modele}\n${s.tours}\n${if (s.role.web) "WebSearch,WebFetch" else "-"}\n${((if (s.role.web) listOf("WebSearch", "WebFetch") else emptyList()) + s.outils.filter { it.nom !in Catalogue.RANGES }.map { "mcp__plateau__${it.nom}" }).joinToString(",")}\n")
                    "flux" -> { s.demarree = true; r.corps.bufferedReader().use { b -> while (s.ouverte) { val l = b.readLine() ?: break; FluxClaude.lire(l).forEach { recevoir(s, it) } } }
                        // Session coupée de notre côté : fermer la connexion arrête aussi Claude Code.
                        if (s.ouverte) Reponse.texte("ok") else Reponse(410) }
                    "fin" -> { conclure(s, r.texte(4000)); Reponse.texte("ok") }
                    else -> Reponse(404)
                }
            }
            else -> Reponse(404)
        }
    }
    private fun actif(n: String) = ctx.assets.open(n).bufferedReader().use { it.readText() }
    companion object { const val PORT = 47821 }
}

object Memes { fun egal(a: String, b: String?) = b != null && java.security.MessageDigest.isEqual(a.toByteArray(), b.toByteArray()) }

object Temps {
    var zone: java.time.ZoneId = java.time.ZoneId.systemDefault()
    fun date(t: Long): java.time.ZonedDateTime = java.time.Instant.ofEpochMilli(t).atZone(zone)
    fun jour(t: Long): String = date(t).toLocalDate().toString()
    fun heure(t: Long) = date(t).hour
    /** Le quota YouTube se remet à zéro à minuit, heure du Pacifique. */
    private val pacifique = java.time.ZoneId.of("America/Los_Angeles")
    fun jourQuota(t: Long): String = java.time.Instant.ofEpochMilli(t).atZone(pacifique).toLocalDate().toString()
    fun prochainQuota(t: Long): Long = java.time.Instant.ofEpochMilli(t).atZone(pacifique).toLocalDate().plusDays(1).atStartOfDay(pacifique).toInstant().toEpochMilli() + 5 * 60_000
    fun court(t: Long): String = date(t).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM à HH:mm", java.util.Locale.FRANCE))
}

object Phrases {
    /** Claude a refusé un message : dit en français, sans numéro ni lien. */
    fun refus(x: String): String? = when { "reasoning_extraction" in x || "internal reasoning" in x -> "Claude a refusé ce passage : il a cru qu'on lui demandait son raisonnement interne. Rien n'est perdu, je réessaie plus tard dans une session neuve"
        "safeguards flagged" in x || "Usage Policy" in x || "legal/aup" in x -> "Claude a refusé ce passage. Rien n'est perdu, je réessaie plus tard dans une session neuve"; else -> null }
    /** Coupe entre deux mots. */
    fun court(x: String, max: Int): String = if (x.length <= max) x else x.take(max).substringBeforeLast(' ').trimEnd(',', ';', ':', ' ') + "…"
    fun action(o: String, a: JsonObject) = when (o) {
        "lire_carnet" -> "Je relis mon carnet"; "ecrire_carnet" -> "J'écris dans mon carnet : ${a.txt("page")}"; "WebSearch" -> "Je cherche : ${a.txt("query")}"; "WebFetch" -> "Je lis ${a.txt("url")}"
        "ecrire_script" -> "Je monte « ${a.txt("titre")} »"; "generer_voix" -> "J'enregistre ma voix"; "ecrire_scene" -> "Je dessine la scène ${a.txt("numero")}"
        "rendre_apercu" -> "Je me projette l'aperçu"; "regarder_images" -> "Je regarde la scène ${a.txt("scene")} de près"; "valider_apercu" -> "Je valide : ${a.txt("avis")}"; "creer_miniature" -> "Je dessine la miniature"; "generer_musique" -> "Je compose une musique ${a.txt("ambiance")}"
        "rendre_final" -> "Je lance le rendu final"; "programmer_publication" -> "Je l'envoie sur YouTube"; "modifier_video" -> "Je peaufine le titre et la description"; "gerer_playlists" -> "Je range mes vidéos"; "modifier_chaine" -> "Je retouche ma chaîne"; "lire_stats" -> "Je regarde mes chiffres"
        "preparer_post" -> "Je prépare un post"; "prevenir_mon_humain" -> "Je préviens mon humain"; "repondre" -> "Je réponds : ${a.txt("texte")}"; "ignorer" -> "Je laisse passer un commentaire"; "masquer" -> "Je masque un commentaire"; "noter_idee" -> "Je note une idée : ${a.txt("idee")}"
        "noter_decision_du_jour" -> "Décision : ${a.txt("choix")}. ${a.txt("raison")}"; "choisir_identite" -> "Je m'appellerai ${a.txt("nom")}"; "dessiner_avatar" -> "Je me dessine"; "dessiner_banniere" -> "Je dessine ma bannière"; "dire_bonjour" -> "Je dis bonjour"
        "proposer_pitchs" -> "Salle d'écriture : vingt idées sur la table"; "choisir_pitch" -> "Je tourne le pitch ${a.txt("numero")} : ${a.txt("raison")}"; "etat_du_corps" -> "Je prends mes constantes"; "dire_a_la_camera" -> "À la caméra : ${a.txt("texte")}"
        "creer_copies" -> "J'ouvre une partie : ${a.txt("nom")}"; "parler_a_copie" -> "À ${a.txt("copie")} : ${a.txt("message")}"; "fabriquer_jeu" -> "Je fabrique un jeu : ${a.txt("nom")}"; "jouer_coup" -> "Je joue : ${a.txt("coup")}"; "faire_jouer_copies" -> "Je fais jouer mes copies"
        "demander_au_public" -> "Question pour le public : ${a.txt("texte")}"; "lire_reponses" -> "Je lis les réponses du public"; "voir_images" -> "Je regarde ce que les gens ont dessiné"; "arc_long" -> "Mon histoire en cours : ${a.txt("titre") ?: a.txt("action")}"; "boite_aux_lettres" -> if (a.txt("action") == "lire") "J'ouvre la boîte aux lettres" else "Boîte aux lettres : je choisis de ${a.txt("action")}"
        "boite_noire" -> "J'ouvre ma boîte noire"; "finir_tournage" -> "Coupez ! ${a.txt("bilan")}"; "jeter_tournage" -> "Je jette : ${a.txt("raison")}"; "lire_rushes" -> "Je relis les rushes"; "choisir_moments" -> "Je garde ${a.objets("moments").size} moments"; "tester_script" -> "Je fais tester le montage à l'aveugle"
        "noter_consequence" -> "Ce que ça change : ${a.txt("texte")}"; "arreter_format" -> "J'arrête « ${a.txt("nom")} »"; "ecrire_personnalite" -> "J'écris qui je suis"; "essayer_voix" -> "Je fabrique des voix"; "choisir_voix" -> "Ma voix : ${a.txt("raison")}"; "dessiner_lieu" -> "Je dessine l'endroit où je vis"; "choisir_suite" -> "La suite : ${a.txt("raison")}"
        "sceller" -> "Je scelle une enveloppe : ${a.txt("nom")}"; "desceller" -> "J'ouvre l'enveloppe : ${a.txt("nom")}"
        else -> o
    }.let { court(it, 900) }
}
