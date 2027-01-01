package fr.leplateau.regie

import fr.leplateau.cerveau.Temps
import fr.leplateau.coeur.*
import fr.leplateau.donnees.*
import fr.leplateau.youtube.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** Mène une vidéo prête jusqu'à sa sortie. Chaque pas est noté avant d'être fait, donc reprenable sans doublon. */
class Publieur(private val base: Acces, private val reglages: Reglages, private val outillage: Outillage, private val yt: () -> YouTube, private val humain: Humain, private val horloge: Horloge) {
    private val t get() = horloge.maintenant()
    private val verrou = Mutex()
    private val A_LA_MAIN = setOf(Etape.A_POSTER, Etape.PRIVEE, Etape.PRETE, Etape.GARDEE)

    suspend fun envoyer(v0: Video, avance: suspend (Float) -> Unit) {
        val f = File(v0.fichier ?: throw ErreurYoutube(Panne.REFUS, "fichier vidéo absent")); if (!f.exists()) throw ErreurYoutube(Panne.REFUS, "fichier vidéo absent")
        var e = base.envoi(v0.id) ?: Envoi(v0.id, "plateau-" + Reglages.aleatoire(6), null, f.length(), etat = "reserve", ts = t).also { base.mettre(it) }
        suspend fun noter(n: Envoi) { e = n; base.mettre(n) }
        if (e.youtubeId == null) {
            var uri = e.uriChiffree?.let { Coffre.ouvrir(it) ?: it.takeIf { u -> u.startsWith("sim:") } }; var depuis = 0L; var id: String? = null
            if (uri != null) when (val r = yt().etatEnvoi(uri, e.taille)) { is Reprise.Terminee -> id = r.videoId; is Reprise.Octets -> depuis = r.n; Reprise.Expiree -> uri = null }
            // Un envoi a déjà commencé mais on a perdu sa trace : on cherche la vidéo avant d'en renvoyer une.
            if (uri == null && id == null && e.etat != "reserve") id = yt().chercherParMarque(e.marque)
            if (id == null) {
                if (uri == null) { noter(e.copy(etat = "ouverture")); uri = yt().ouvrirEnvoi(outillage.fiche(v0, e.marque), f.length()); depuis = 0; noter(e.copy(uriChiffree = if (uri.startsWith("sim:")) uri else Coffre.fermer(uri), etat = "televersement", taille = f.length())) }
                id = yt().envoyer(uri, f, depuis) { n -> avance(n.toFloat() / f.length()) }
            }
            noter(e.copy(youtubeId = id, etat = "envoye")); base.video(v0.id)?.let { base.mettre(it.copy(youtubeId = id, majLe = t)) }
        }
        val id = e.youtubeId!!; val v = base.video(v0.id)!!
        if (v.etape != Etape.ENVOI) return // annulée pendant l'envoi : elle reste privée
        habiller(v, id, e)
        if (v.pilote || reglages.v.mode == ModeYoutube.PRIVE) { base.mettre(v.copy(etape = Etape.PRIVEE, youtubeId = id, majLe = t)); humain.prevenir(if (v.pilote) "Un pilote est sur YouTube, en privé" else "Vidéo envoyée en privé", "« ${v.titre} » est sur YouTube, visible par toi seul.", v.id) } else programmer(v.copy(youtubeId = id))
    }
    /** Miniature, sous-titres, playlist : chaque pas est noté, donc jamais refait. */
    private suspend fun habiller(v: Video, id: String, depart: Envoi) {
        var e = depart; suspend fun noter(n: Envoi) { e = n; base.mettre(n) }
        if (e.etat == "envoye") { v.miniature?.let { doux { yt().miniature(id, File(it).readBytes()) } }; noter(e.copy(etat = "miniature")) }
        if (e.etat == "miniature") { val p = outillage.projet(v).phrasesAbsolues(); if (p.isNotEmpty()) doux { yt().sousTitres(id, SousTitres.srt(p.map { Triple(it.debutMs, it.finMs, it.texte) })) }; noter(e.copy(etat = "soustitres")) }
        if (e.etat == "soustitres") { if (v.playlist.isNotBlank()) doux { yt().playlist(v.playlist, id) }; noter(e.copy(etat = "complet")) }
    }
    /** L'humain l'a mise en ligne lui-même, en la postant ou en la passant en publique dans Studio : on la retrouve et on finit le travail. Renvoie un message en cas d'échec. */
    suspend fun posteeALaMain(id: String): String? = verrou.withLock {
        val v = base.video(id)?.takeIf { it.etape in A_LA_MAIN } ?: return@withLock null
        try {
            // D'abord celle que l'app a envoyée, puis celles qui portent son titre. Une copie privée ne compte pas.
            val ids = (listOfNotNull(v.youtubeId) + memeTitre(v, yt().titres())).distinct(); val p = publiques(ids); val y = ids.firstOrNull { it in p }
                ?: return@withLock if (ids.isEmpty()) "Je ne trouve pas encore « ${v.titre} » sur la chaîne. Garde bien ce titre exact, attends une minute et réessaie." else "Je la trouve, mais YouTube dit qu'elle n'est pas encore publique. Passe-la en « Publique » dans YouTube Studio, puis réessaie. Si YouTube refuse, elle est verrouillée : poste-la toi-même depuis cette page."
            enLigne(v, y); null
        } catch (x: ErreurYoutube) { x.message }
    }
    private fun cle(s: String) = YouTubeReel.titreSur(s).lowercase().filter { it.isLetterOrDigit() }
    private fun memeTitre(v: Video, l: List<Pair<String, String>>): List<String> { val k = setOf(cle(v.titre), cle("[Pilote] " + v.titre)); return l.filter { cle(it.second) in k }.map { it.first } }
    private suspend fun publiques(ids: List<String>) = if (ids.isEmpty()) emptySet() else yt().etats(ids).filter { it.visibilite == "public" }.map { it.id }.toSet()
    private suspend fun enLigne(v: Video, y: String) {
        val e = base.envoi(v.id)?.takeIf { it.youtubeId == y } ?: Envoi(v.id, "main", null, 0, youtubeId = y, etat = "envoye", ts = t).also { base.mettre(it) }
        // Elle ne l'avait pas choisie : elle l'apprendra à sa prochaine décision.
        if (v.etape != Etape.A_POSTER) base.mettre(Compteur(PAR_HUMAIN + v.id, t))
        habiller(v, y, e); base.mettre(v.copy(etape = Etape.PUBLIEE, youtubeId = y, publieeLe = t, publierLe = null, erreur = null, majLe = t)); reglages.changer { it.copy(derniereStats = 0, aDeprogrammer = it.aDeprogrammer - y) }
    }
    /** L'humain a rendu une vidéo publique sans passer par l'app : on s'en aperçoit tout seul, une fois par heure. Renvoie faux si rien n'a été demandé à YouTube. */
    suspend fun constater(maintenant: Boolean = false): Boolean = verrou.withLock {
        val vs = base.videos(); val l = vs.filter { it.etape == Etape.PRIVEE || it.etape == Etape.PRETE || it.etape == Etape.A_POSTER }
        if (l.isEmpty() || !maintenant && t - (base.compteur("constat") ?: 0) < 3_600_000L) return@withLock false
        // Les vidéos déjà connues de l'app gardent leur fiche ; les autres se reconnaissent à leur titre.
        val prises = vs.mapNotNull { it.youtubeId }.toSet(); val chaine = if (l.any { it.youtubeId == null }) yt().titres().filter { it.first !in prises } else emptyList()
        val ids = l.associateWith { v -> v.youtubeId?.let { listOf(it) } ?: memeTitre(v, chaine) }; val p = publiques(ids.values.flatten().distinct().filter { it !in reglages.v.aDeprogrammer })
        for ((v, x) in ids) { val y = x.firstOrNull { it in p } ?: continue; enLigne(v, y); humain.prevenir("En ligne", "J'ai vu que « ${v.titre} » est publique. Je vais suivre ses chiffres et ses commentaires.", v.id) }
        base.mettre(Compteur("constat", t)); true
    }
    /** Une miniature refusée (chaîne non vérifiée par téléphone…) ne bloque pas la vidéo ; un quota épuisé, si. */
    private suspend fun doux(b: suspend () -> Unit) { try { b() } catch (e: ErreurYoutube) { if (e.panne != Panne.REFUS && e.panne != Panne.INTROUVABLE) throw e; humain.prevenir("Détail refusé par YouTube", e.message.orEmpty(), "detail") } }

    suspend fun heureDeSortie(sauf: String): Long {
        val autres = base.videos().filter { it.id != sauf && (it.etape == Etape.PUBLIEE || it.etape == Etape.PROGRAMMEE || it.etape == Etape.SUSPENDUE) }
        // Autant de sorties qu'elle veut. Ce délai ne sert qu'à laisser le temps d'annuler.
        return t + (if (autres.size < 3) 24L else 3L) * 3_600_000L
    }

    suspend fun programmer(v: Video) = verrou.withLock {
        if (reglages.v.suspendu) { if (v.etape == Etape.ENVOI) base.mettre(v.copy(etape = Etape.PRIVEE, erreur = "suspendue pendant la refonte", majLe = t)); return@withLock }
        if (base.video(v.id)?.etape.let { it != Etape.ENVOI && it != Etape.SUSPENDUE && it != Etape.PRIVEE }) return@withLock
        if (reglages.v.pause || reglages.v.mode == ModeYoutube.PRIVE) { base.mettre(v.copy(etape = if (reglages.v.pause) Etape.SUSPENDUE else Etape.PRIVEE, majLe = t)); return@withLock }
        if (reglages.v.mode == ModeYoutube.PUBLIC && reglages.v.accords.publier == null) { base.mettre(v.copy(etape = Etape.PRIVEE, erreur = "publication non autorisée", majLe = t)); return@withLock }
        val y = v.youtubeId!!
        // Sortie pendant une pause hors ligne ? On le constate au lieu de reprogrammer.
        if (v.etape == Etape.SUSPENDUE && yt().etats(listOf(y)).firstOrNull()?.visibilite == "public") { base.mettre(v.copy(etape = Etape.PUBLIEE, publieeLe = v.publierLe ?: t, erreur = null, majLe = t)); reglages.changer { it.copy(aDeprogrammer = it.aDeprogrammer - y) }; return@withLock }
        val h = heureDeSortie(v.id); yt().programmer(y, h); reglages.changer { it.copy(aDeprogrammer = it.aDeprogrammer - y) }
        val n = v.copy(etape = Etape.PROGRAMMEE, publierLe = h, erreur = null, majLe = t); base.mettre(n); humain.programmee(n)
    }

    /** Annulation par l'humain : noté tout de suite, exécuté dès que possible. */
    suspend fun annuler(id: String) {
        val v = base.video(id) ?: return
        when (v.etape) {
            Etape.PROGRAMMEE, Etape.SUSPENDUE -> { base.mettre(v.copy(etape = Etape.PRIVEE, publierLe = null, erreur = "annulée par toi", majLe = t)); v.youtubeId?.let { y -> reglages.changer { it.copy(aDeprogrammer = (it.aDeprogrammer + y).distinct()) } } }
            Etape.ENVOI, Etape.A_POSTER -> base.mettre(v.copy(etape = Etape.PRETE, erreur = "envoi annulé par toi", majLe = t))
            else -> return
        }
        deprogrammer()
    }
    /** Repasser en privé : tout ce qui devait sortir reste sur la chaîne, invisible. */
    suspend fun retirer() { suspendre(); base.videosA(Etape.SUSPENDUE).forEach { base.mettre(it.copy(etape = Etape.PRIVEE, publierLe = null, majLe = t)) } }
    /** Elle retire une ancienne vidéo : elle devient privée, jamais supprimée. */
    suspend fun cacher(v: Video) { yt().programmer(v.youtubeId!!, null); base.mettre(v.copy(etape = Etape.PRIVEE, erreur = "retirée par elle à sa renaissance", majLe = t)); humain.prevenir("Elle a retiré une vidéo", "« ${v.titre} » passe en privé : c'est son choix. Rien n'est effacé, tu peux la remettre dans YouTube Studio.", v.id) }
    suspend fun suspendre() {
        verrou.withLock {
            // Une programmation a pu partir juste avant la coupure : on retire aussi celles qui étaient sur le point d'aboutir.
            val limites = base.videosA(Etape.PROGRAMMEE) + base.videosA(Etape.ENVOI).filter { base.envoi(it.id)?.etat == "complet" }
            limites.forEach { v -> if (v.etape == Etape.PROGRAMMEE) base.mettre(v.copy(etape = Etape.SUSPENDUE, majLe = t)); v.youtubeId?.let { y -> reglages.changer { it.copy(aDeprogrammer = (it.aDeprogrammer + y).distinct()) } } }
        }
        deprogrammer()
    }

    /** Renvoie vrai quand plus rien ne peut sortir. */
    suspend fun deprogrammer(): Boolean = verrou.withLock {
        for (y in reglages.v.aDeprogrammer) try {
            // Pause arrivée trop tard (téléphone hors ligne) : la vidéo est déjà publique, on le dit plutôt que de la retirer.
            val v = base.videosA(Etape.SUSPENDUE).find { it.youtubeId == y }
            if (v != null && yt().etats(listOf(y)).firstOrNull()?.visibilite == "public") { base.mettre(v.copy(etape = Etape.PUBLIEE, publieeLe = v.publierLe ?: t, majLe = t)); humain.prevenir("Déjà sortie", "« ${v.titre} » est sortie avant que la pause n'atteigne YouTube.", v.id) } else yt().programmer(y, null)
            reglages.changer { it.copy(aDeprogrammer = it.aDeprogrammer - y) } }
        catch (e: ErreurYoutube) { if (e.panne == Panne.INTROUVABLE) reglages.changer { it.copy(aDeprogrammer = it.aDeprogrammer - y) } else return@withLock false }
        true
    }

    suspend fun verifierSorties(): Boolean {
        val l = base.videosA(Etape.PROGRAMMEE).filter { (it.publierLe ?: Long.MAX_VALUE) <= t }; if (l.isEmpty()) return false
        val e = yt().etats(l.mapNotNull { it.youtubeId }).associateBy { it.id }
        l.forEach { v -> val x = e[v.youtubeId]; if (x == null) { base.mettre(v.copy(etape = Etape.PRIVEE, erreur = "introuvable sur YouTube", majLe = t)); humain.prevenir("Vidéo introuvable", "« ${v.titre} » n'est plus sur YouTube.", v.id) }
            else if (x.visibilite != "public" && t > (v.publierLe ?: t) + 3 * 3_600_000L) {
                // Signature d'un projet Google non audité : YouTube garde l'envoi en privé, quoi qu'on demande.
                base.mettre(v.copy(etape = Etape.PRIVEE, erreur = "gardée privée par YouTube", majLe = t)); reglages.changer { it.copy(posterMoiMeme = true) }
                humain.prevenir("YouTube a gardé la vidéo privée", "« ${v.titre} » n'est pas sortie : ton projet Google n'a sans doute pas passé l'audit de YouTube. Les prochaines te seront confiées pour que tu les postes toi-même.", v.id) }
            else if (x.visibilite == "public") { base.mettre(v.copy(etape = Etape.PUBLIEE, publieeLe = v.publierLe, majLe = t)); humain.prevenir("En ligne", "« ${v.titre} » vient de sortir.", v.id) } }
        return true
    }
    companion object { /** Sorties faites par l'humain sans qu'elle les ait choisies. */ const val PAR_HUMAIN = "parhumain:" }
}
