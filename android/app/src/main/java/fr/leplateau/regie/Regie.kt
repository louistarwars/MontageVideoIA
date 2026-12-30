package fr.leplateau.regie

import fr.leplateau.cerveau.*
import fr.leplateau.coeur.*
import fr.leplateau.donnees.*
import fr.leplateau.fabrique.*
import fr.leplateau.youtube.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import java.io.File

interface Telephone { fun enCharge(): Boolean; fun batterie(): Int; fun enLigne(): Boolean; fun garder(f: File, titre: String) {} }
class Activite(val titre: String, val detail: String = "", val avance: Float? = null, val videoId: String? = null)

/** Le chef d'orchestre. `battement()` regarde ce qui est dû et le fait ; on peut le tuer n'importe quand, il reprend. */
class Regie(
    private val base: Acces, val reglages: Reglages, private val fabrique: Fabrique, val outillage: Outillage, val publieur: Publieur,
    private val sessions: () -> Sessions, private val demandes: Demandes, private val cerveau: () -> Cerveau, private val yt: () -> YouTube,
    private val humain: Humain, private val tel: Telephone, private val horloge: Horloge,
) {
    val activite = MutableStateFlow<Activite?>(null)
    // Quand l'IA demande ses chiffres, on va les chercher au lieu de lui resservir les anciens.
    init { outillage.rafraichir = { if (t - r.derniereStats > H(1) / 12) youtube { observer() } } }
    private val verrou = Mutex()
    @Volatile private var travail: Job? = null
    private val t get() = horloge.maintenant()
    private val r get() = reglages.v
    private fun H(n: Number) = (n.toDouble() * 3_600_000).toLong()

    /** Renvoie faux si un battement est déjà en cours. */
    @Volatile private var maintenant = false
    suspend fun battement(sansAttendre: Boolean = false): Boolean {
        if (!verrou.tryLock()) return false
        maintenant = sansAttendre
        try {
            coroutineScope {
                val j = launch { tour() }; travail = j; j.join()
            }
        } finally { travail = null; activite.value = null; verrou.unlock() }
        return true
    }

    private suspend fun tour() {
        reglages.changer { it.copy(dernierBattement = t) }
        base.fermerSessions(t); base.purgerPensees(t - H(24 * 30))
        if (r.aDeprogrammer.isNotEmpty() && !publieur.deprogrammer()) humain.prevenir("Annulation en attente", "YouTube est injoignable : la vidéo sera déprogrammée dès que possible.", "deprog")
        if (r.pause) return
        youtube { publieur.verifierSorties() }
        if (r.suspendu) {
            val n = base.videosA(Etape.PROGRAMMEE).size; publieur.suspendre()
            if (n > 0) humain.prevenir("Sortie suspendue", "Refonte en cours : plus rien ne sort. La vidéo prévue reste sur YouTube, invisible.", "refonte")
            // Une fois YouTube prévenu, elles redeviennent de simples vidéos privées : rien ne repartira tout seul à la fin de la refonte.
            if (r.aDeprogrammer.isEmpty()) base.videosA(Etape.SUSPENDUE).forEach { base.mettre(it.copy(etape = Etape.PRIVEE, publierLe = null, erreur = "suspendue pendant la refonte", majLe = t)) }
            if (r.identiteConfirmee && t - r.derniereStats > H(1)) youtube { observer() }
            return
        }
        // Les sorties suspendues repartent avec un nouveau délai d'annulation complet, même si la reprise s'est faite hors ligne.
        for (v in base.videosA(Etape.SUSPENDUE)) youtube { publieur.programmer(v) }
        envois(); if (r.pause) return
        intelligence(); if (r.pause) return
        rendus(); if (r.pause) return
        envois()
    }

    // ---------- YouTube ----------
    /** `false` renvoyé par le bloc = aucun appel fait : ça ne prouve pas que YouTube va mieux. */
    private suspend fun youtube(b: suspend () -> Any?): Boolean {
        if (t < r.youtubePasAvant || t < r.quotaEpuiseJusqua) return false
        return try { if (b() == false) return true; if (r.youtubeErreur.isNotEmpty()) reglages.changer { it.copy(youtubeErreur = "", youtubePasAvant = 0) }; base.mettre(Compteur("yt-echecs", 0)); true }
        catch (e: ErreurYoutube) { panneYoutube(e); false }
    }
    private suspend fun panneYoutube(e: ErreurYoutube) {
        base.compter("yt-echecs", 1); val n = (base.compteur("yt-echecs") ?: 1).toInt()
        when (e.panne) {
            Panne.QUOTA -> { reglages.changer { it.copy(quotaEpuiseJusqua = Temps.prochainQuota(t), youtubeErreur = e.message.orEmpty()) }; humain.prevenir("Quota YouTube épuisé", "Je reprends ${Temps.court(Temps.prochainQuota(t))}.", "quota") }
            Panne.JETON -> { reglages.changer { it.copy(youtubePasAvant = t + H(6), youtubeErreur = e.message.orEmpty(), connexionYoutube = false) }; humain.prevenir("Reconnecte YouTube", e.message.orEmpty(), "jeton") }
            else -> { reglages.changer { it.copy(youtubePasAvant = t + minOf(H(4), 5 * 60_000L shl minOf(n, 6)), youtubeErreur = e.message.orEmpty()) }; if (n == 4) humain.prevenir("YouTube ne répond pas", "${e.message}. Je réessaie tout seul, de plus en plus espacé.", "reseau") }
        }
    }
    private suspend fun envois() {
        for (v in base.videosA(Etape.ENVOI)) {
            if (r.mode != ModeYoutube.SIMULATION && (r.accords.publier == null || !r.identiteConfirmee)) continue
            if (t < v.prochainEssai) continue
            activite.value = Activite("J'envoie « ${v.titre} » sur YouTube", videoId = v.id, avance = 0f)
            youtube {
                try { publieur.envoyer(v) { p -> activite.value = Activite("J'envoie « ${v.titre} » sur YouTube", videoId = v.id, avance = p) } }
                catch (e: ErreurYoutube) { if (e.panne != Panne.REFUS && e.panne != Panne.INTROUVABLE) throw e
                    val w = base.video(v.id)!!; val n = w.echecs + 1; base.mettre(w.copy(echecs = n, prochainEssai = t + H(n * 2), erreur = e.message, etape = if (n >= 4) Etape.PRETE else w.etape)); humain.prevenir("Envoi refusé", "« ${v.titre} » : ${e.message}", v.id) }
            }
        }
    }

    // ---------- Claude ----------
    private fun cerveauLibre(): Boolean = !r.alerteDepense && t >= r.limiteJusqua && t >= r.cerveauPasAvant
    private suspend fun resteDuJour(): Int { if (r.sansLimite) return Int.MAX_VALUE; val s = base.sessionsDu(Temps.jour(t)).filter { it.role != Role.ESSAI.name && it.role != Role.NAISSANCE.name }; return if (s.sumOf { it.tours } >= r.toursMax) 0 else r.sessionsMax - s.size }

    /** Une nouvelle décision dès que le travail précédent est fini, sinon trois heures plus tard. */
    private suspend fun peutDecider(jour: String): Boolean {
        if (maintenant) return true // l'humain propose de continuer : elle fait le point, puis tranche, même au milieu d'une vidéo
        val d = base.decision(jour) ?: return true
        val v = if (d.choix == "commencer" || d.choix == "continuer") d.videoId?.let { base.video(it) } else null
        val coincee = v != null && v.echecs >= 3 && v.prochainEssai > t
        if (v != null && !coincee && (v.etape == Etape.IDEE || v.etape.enFabrication)) return false
        return base.nombreDecisions(jour) < r.decisionsMax && (v != null && !coincee || t - d.ts >= H(3))
    }

    private suspend fun intelligence() {
        if (r.identite == null || !r.identiteConfirmee) return
        if (maintenant || t - r.derniereStats > H(1)) youtube { observer() }
        communaute()
        val d = Temps.date(t)
        if (!cerveauLibre()) return
        val jour = Temps.jour(t)
        val semaine = "${d.get(java.time.temporal.IsoFields.WEEK_BASED_YEAR)}-${d.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
        if (d.dayOfWeek.value == r.jourBilan && d.hour >= r.heureTravail && r.dernierBilan != semaine && base.mesures().isNotEmpty() && resteDuJour() > 1) if (session(Role.BILAN, null)?.motif == Motif.FINI) reglages.changer { it.copy(dernierBilan = semaine) }
        if ((maintenant || d.hour >= r.heureTravail) && peutDecider(jour) && cerveauLibre() && resteDuJour() > 0) {
            val avant = base.nombreDecisions(jour); val i = try { demandes.point = maintenant; session(Role.DECISION, null) } finally { demandes.point = false }
            if (base.nombreDecisions(jour) == avant && i?.motif == Motif.FINI) base.mettre(Decision(outillage.cleDecision(jour), "rien", "Je n'ai pas tranché cette fois.", null, t))
        }
        val dec = base.decision(jour) ?: return
        if (dec.choix !in setOf("commencer", "continuer") || (!maintenant && t > dec.ts + H(r.dureeTravail))) return
        while (currentCoroutineContext().isActive && !r.pause && cerveauLibre() && resteDuJour() > 0) if (!avancer(dec.videoId ?: return)) break
    }

    private fun roleDe(e: Etape) = when (e) { Etape.IDEE -> Role.SCRIPT; Etape.SCRIPT -> Role.RELECTURE; Etape.SCENES -> Role.SCENES; Etape.APERCU -> Role.APERCU; Etape.FINITION -> Role.FINITION; else -> null }

    /** Une session de fabrication. Renvoie vrai s'il faut enchaîner. */
    private suspend fun avancer(id: String): Boolean {
        val v = base.video(id) ?: return false; val role = roleDe(v.etape) ?: return false
        if (t < v.prochainEssai) return false
        suspend fun etat(w: Video) = Triple(w.etape, w.toursApercu, base.scenes(id).count { it.code.isNotBlank() })
        val avant = etat(v); val i = session(role, v) ?: return false
        val w = base.video(id) ?: return false
        if (etat(w) != avant) { base.mettre(w.copy(echecs = 0, erreur = null)); return i.motif != Motif.LIMITE && i.motif != Motif.INTERROMPU }
        if (i.motif == Motif.LIMITE || i.motif == Motif.DEPENSE || i.motif == Motif.INTERROMPU) return false
        val n = w.echecs + 1
        base.mettre(w.copy(echecs = n, prochainEssai = if (n >= 3) t + H(12) else 0, erreur = "bloquée à « ${w.etape.libelle} » : ${i.detail.ifEmpty { "la session s'est terminée sans avancer" }}"))
        if (n == 3) humain.prevenir("Une vidéo coince", "« ${w.titre} » n'avance plus à l'étape « ${w.etape.libelle} ».", w.id)
        return i.motif == Motif.FINI && n < 3
    }

    suspend fun session(role: Role, v: Video?, coms: List<Commentaire> = emptyList()): Issue? {
        if (r.pause || !cerveauLibre()) return null
        if (r.suspendu && role != Role.ESSAI && role != Role.NAISSANCE) return null
        var modele = when (role) { Role.COMMUNAUTE, Role.ESSAI -> r.modeleCommentaires; Role.NAISSANCE, Role.SCRIPT, Role.RELECTURE -> r.modeleScripts; else -> r.modele }
        if (modele == "opus" && t < r.opusIndisponibleJusqua) modele = "sonnet"
        demandes.preparer(v)
        activite.value = Activite(role.libelle, v?.titre.orEmpty(), videoId = v?.id)
        val s = SessionActive("s-" + Reglages.aleatoire(6), role, v?.id, modele, role.tours, demandes.systeme(role), demandes.demande(role, v, coms), coms.map { it.id }.toSet())
        val i = sessions().mener(s, cerveau())
        when (i.motif) {
            Motif.FINI, Motif.TOURS -> reglages.changer { it.copy(echecsCerveau = 0, cerveauPasAvant = 0) }
            Motif.LIMITE -> {
                val reset = s.limite?.resetEpoch?.let { it * 1000 }?.takeIf { it > t && it < t + H(24 * 8) } ?: (t + H(1))
                if (s.limite?.type.orEmpty().contains("opus")) reglages.changer { it.copy(opusIndisponibleJusqua = reset) }
                else { reglages.changer { it.copy(limiteJusqua = reset, limiteType = s.limite?.type.orEmpty()) }; humain.prevenir("Limite du forfait atteinte", "Je m'arrête et je reprends ${Temps.court(reset)}.", "limite") }
            }
            Motif.DEPENSE -> { reglages.changer { it.copy(alerteDepense = true) }; humain.prevenir("Arrêt : usage payant détecté", i.detail.ifEmpty { "Claude Code allait consommer des crédits payants. J'ai tout coupé. Désactive « Usage credits » sur claude.ai, puis réactive-moi dans les réglages." }, "depense") }
            Motif.ECHEC -> {
                sessions().dire(s, "action", "Je m'arrête là : ${i.detail.take(300)}")
                if (modele == "opus" && (s.fin?.tours ?: 0) <= 1 && Regex("model|opus", RegexOption.IGNORE_CASE).containsMatchIn(i.detail)) { reglages.changer { it.copy(opusIndisponibleJusqua = t + H(24 * 7)) }; return session(role, v, coms) }
                val n = r.echecsCerveau + 1; reglages.changer { it.copy(echecsCerveau = n, cerveauPasAvant = t + minOf(H(6), 5 * 60_000L shl minOf(n, 7))) }
                if (n == 3 || n == 8) humain.prevenir("Je n'arrive pas à réfléchir", "${i.detail}. Ouvre l'assistant d'installation pour voir ce qui bloque.", "cerveau")
            }
            Motif.INTERROMPU -> {}
        }
        return i
    }

    private suspend fun communaute() {
        if (!maintenant) {
            val d = Temps.date(t); val creneau = r.heuresCommunaute.filter { it <= d.hour }.maxOrNull() ?: return
            val debut = d.toLocalDate().atTime(creneau, 0).atZone(Temps.zone).toInstant().toEpochMilli()
            if (r.derniereCommunaute >= debut) return
        }
        // L'app regarde elle-même ; l'IA n'est réveillée que s'il y a du nouveau.
        if (r.chaineId.isEmpty() && r.mode != ModeYoutube.SIMULATION) return
        if (!youtube { base.decouvrir(yt().commentaires(r.chaineId)) }) return
        val n = base.nouveaux(25)
        if (n.isNotEmpty()) {
            if (!cerveauLibre() || resteDuJour() <= 0) return
            val i = session(Role.COMMUNAUTE, null, n) ?: return
            if (i.motif == Motif.LIMITE || i.motif == Motif.ECHEC || i.motif == Motif.INTERROMPU) return
            n.forEach { c -> base.commentaire(c.id)?.takeIf { it.etat == "nouveau" }?.let { base.mettre(it.copy(tentatives = it.tentatives + 1, etat = if (it.tentatives >= 1) "ignore" else "nouveau", note = if (it.tentatives >= 1) "laissé de côté" else it.note)) } }
        }
        reglages.changer { it.copy(derniereCommunaute = t) }
    }

    /** Chiffres et commentaires, sans réveiller l'IA : quelques unités de quota par heure. Faux si rien n'est encore en ligne. */
    private suspend fun observer(): Boolean {
        if (!mesurer()) return false
        if (r.chaineId.isNotEmpty() || r.mode == ModeYoutube.SIMULATION) base.decouvrir(yt().commentaires(r.chaineId))
        reglages.changer { it.copy(derniereStats = t) }; return true
    }
    /** À la demande de l'humain. Renvoie ce qu'il doit savoir. */
    suspend fun actualiser(): String = try { if (observer()) "À jour. YouTube met parfois un moment à compter un abonné ou à montrer un commentaire." else "Aucune vidéo n'est notée en ligne. Si tu en as posté une, ouvre sa page et touche « C'est en ligne »." } catch (e: ErreurYoutube) { "YouTube : ${e.message}" }

    private suspend fun mesurer(): Boolean {
        val vs = base.videosA(Etape.PUBLIEE); if (vs.isEmpty()) return false
        yt().chaine().abonnes.let { n -> reglages.changer { it.copy(abonnes = n) } }
        val e = yt().etats(vs.mapNotNull { it.youtubeId }).associateBy { it.id }
        val a = try { yt().analyses(Temps.jour(t - H(24 * 90)), Temps.jour(t)) } catch (x: ErreurYoutube) { if (x.panne == Panne.JETON) throw x; emptyMap() }
        vs.forEach { v -> val x = e[v.youtubeId] ?: return@forEach; val y = a[v.youtubeId]; base.mettre(Mesure(v.id, Temps.jour(t), x.vues, x.jaimes, x.commentaires, y?.dureeMoyenneS ?: 0.0, y?.retention ?: 0.0, y?.abonnes ?: 0)) }
        return true
    }

    // ---------- Rendu ----------
    private suspend fun rendus() {
        for (v in base.videosA(Etape.RENDU)) {
            if (t < v.prochainEssai) continue
            // On préfère la charge, sans attendre plus de 20 h ; jamais sous 25 % de batterie sans chargeur.
            if (!maintenant && !tel.enCharge() && (tel.batterie() < 25 || (r.rendreEnCharge && t - v.majLe < H(20)))) continue
            try { rendre(v) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                val w = base.video(v.id) ?: continue; val n = w.echecs + 1
                val scene = Regex("scène (\\d+)").find(e.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
                // Une scène qui casse au rendu retourne au dessin : l'IA verra l'erreur.
                if (e is ErreurRendu && n >= 2 && scene != null) { base.mettre(w.copy(etape = Etape.APERCU, toursApercu = minOf(w.toursApercu, 2), echecs = 0, erreur = e.message, majLe = t)); continue }
                base.mettre(w.copy(echecs = n, prochainEssai = t + minOf(H(12), 10 * 60_000L shl minOf(n, 6)), erreur = "rendu : ${e.message}")); if (n == 3) humain.prevenir("Le rendu échoue", "« ${v.titre} » : ${e.message}", v.id)
            }
        }
    }

    suspend fun rendre(v: Video) {
        val p = outillage.projet(v); val d = File(outillage.dossierVideo(v.id), "rendu"); val rendues = ScenesRendues(d)
        var moteur = v.moteur.ifEmpty { r.moteur }; val total = p.scenes.sumOf { it.images }.toFloat(); var fait = 0; var faites = 0
        for (s in p.scenes) {
            currentCoroutineContext().ensureActive()
            if (!rendues.prete(s.numero, s.images)) {
                val f = fait
                val m = fabrique.rendreScene(p, s, d, moteur) { a -> activite.value = Activite("Rendu final de « ${v.titre} »", "scène ${s.numero} sur ${p.scenes.size}", (f + a * s.images) / total * .95f, v.id) }
                if (m != moteur) { moteur = m; base.video(v.id)?.let { base.mettre(it.copy(moteur = m)) } }
            }
            fait += s.images; faites++; base.scenes(v.id).find { it.numero == s.numero && !it.rendue }?.let { base.mettre(it.copy(rendue = true)) }; base.video(v.id)?.let { base.mettre(it.copy(renduFait = faites)) }
        }
        val sortie = File(outillage.dossierVideo(v.id), "video.mp4")
        val c = try { fabrique.monter(p, d, v.musique, sortie) { a -> activite.value = Activite("Montage de « ${v.titre} »", "son, musique, assemblage", .95f + .05f * a, v.id) } }
        catch (e: MoteursMelanges) { d.deleteRecursively(); base.video(v.id)?.let { base.mettre(it.copy(moteur = "", renduFait = 0)) }; throw ErreurRendu("réglages d'encodage différents : je recommence le rendu") }
        if (!c.ok) throw ErreurRendu("contrôle final : ${c.remarques.joinToString()}")
        base.mettre(base.video(v.id)!!.copy(etape = Etape.PRETE, fichier = sortie.path, dureeMs = c.dureeMs, erreur = null, echecs = 0, majLe = t))
        d.deleteRecursively(); runCatching { tel.garder(sortie, v.titre) }; humain.prevenir("Vidéo prête", "« ${v.titre} » est rendue. Elle décidera demain si elle la publie.", v.id)
    }

    // ---------- Commandes de l'humain ----------
    /** Tout s'arrête, tout de suite. */
    suspend fun pause() { reglages.changer { it.copy(pause = true) }; sessions().interrompre(); travail?.cancel(); publieur.suspendre() }
    suspend fun reprendre() {
        publieur.deprogrammer(); reglages.changer { it.copy(pause = false, cerveauPasAvant = 0, echecsCerveau = 0) }
        if (!r.suspendu) for (v in base.videosA(Etape.SUSPENDUE)) youtube { publieur.programmer(v) }
    }
    suspend fun annuler(id: String) { if (activite.value?.videoId == id && base.video(id)?.etape == Etape.ENVOI) { publieur.annuler(id); travail?.cancel() } else publieur.annuler(id) }
    suspend fun publierQuandMeme(id: String) { base.video(id)?.takeIf { it.youtubeId != null }?.let { v -> youtube { publieur.programmer(v) } } }

    /** Simulation et réalité ne se mélangent pas : on oublie les fausses vidéos en ligne, on garde les créations. */
    suspend fun changerMode(m: ModeYoutube) {
        val avant = r.mode; if (m == avant) return
        if (r.cerveauDemo && m != ModeYoutube.SIMULATION) return // la démo ne touche jamais au vrai YouTube
        if (avant != ModeYoutube.SIMULATION && m != ModeYoutube.PUBLIC) publieur.retirer()
        if (avant == ModeYoutube.SIMULATION || m == ModeYoutube.SIMULATION) reglages.changer { it.copy(abonnes = -1) }
        if (avant == ModeYoutube.SIMULATION || m == ModeYoutube.SIMULATION) {
            for (v in base.videos()) if (v.etape.surYoutube || v.etape == Etape.ENVOI || v.youtubeId != null) {
                if (avant == ModeYoutube.SIMULATION) { base.oublierEnvoi(v.id); base.mettre(v.copy(youtubeId = null, publierLe = null, publieeLe = null, erreur = null, etape = if (v.fichier != null) Etape.PRETE else v.etape)) }
                else if (v.etape == Etape.ENVOI) base.mettre(v.copy(etape = Etape.PRETE))
            }
            base.viderCommentaires(); base.viderMesures()
            reglages.changer { it.copy(chaineId = "", chaineTitre = "", chaineAppliquee = false, identiteConfirmee = false, aDeprogrammer = emptyList(), derniereCommunaute = 0, derniereStats = 0) }
        }
        reglages.changer { it.copy(mode = m, youtubePasAvant = 0, quotaEpuiseJusqua = 0, youtubeErreur = "") }
    }

    suspend fun naitre(): Issue? {
        val i = session(Role.NAISSANCE, null)
        val id = r.identite; if (id != null && id.nom.isNotEmpty() && id.codeAvatar.isNotEmpty() && id.codeBanniere.isNotEmpty()) {
            base.mettre(Page("identite", "# ${id.nom} (@${id.pseudo})\n\n**Sujet.** ${id.sujet}\n\n**Ton.** ${id.ton}\n\n**Public.** ${id.public}\n\n**Univers.** ${id.univers}", t)); humain.aFaire() }
        return i
    }
    /** Après les deux gestes de l'humain : on vérifie le titre, puis on applique le reste. */
    suspend fun confirmerIdentite(forcer: Boolean): String? {
        val id = r.identite ?: return "L'IA n'est pas encore née."
        try {
            val c = yt().chaine(); if (r.mode != ModeYoutube.SIMULATION && !forcer && !c.titre.trim().equals(id.nom.trim(), true)) return "Sur YouTube, la chaîne s'appelle encore « ${c.titre} ». YouTube met parfois quelques minutes à se mettre à jour."
            reglages.changer { it.copy(chaineId = c.id, chaineTitre = c.titre) }
            if (r.mode == ModeYoutube.SIMULATION || r.accords.chaine != null) { yt().majChaine(c.id, id.presentation, Textes.motsClesChaine(id.motsCles)); outillage.fichierIdentite("banniere.jpg").takeIf { it.exists() }?.let { yt().banniere(it.readBytes()) }; reglages.changer { it.copy(chaineAppliquee = true) } }
        } catch (e: ErreurYoutube) { return e.message }
        reglages.changer { it.copy(identiteConfirmee = true) }; return null
    }
}
