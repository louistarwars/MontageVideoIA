package fr.leplateau.regie

import fr.leplateau.cerveau.*
import fr.leplateau.coeur.*
import fr.leplateau.donnees.*
import fr.leplateau.fabrique.*
import fr.leplateau.youtube.*
import kotlinx.serialization.json.*
import java.io.File
import java.text.Normalizer
import kotlin.math.max
import kotlin.math.min

const val MILLION = 1_000_000L

/** Ce qui parle à l'humain. Remplaçable dans les tests. */
interface Humain {
    fun prevenir(titre: String, texte: String, cle: String = titre)
    fun programmee(v: Video)
    fun post(p: Post)
    fun aFaire()
    /** La vidéo est prête : à l'humain de la poster depuis l'app YouTube. */
    fun aPoster(v: Video) {}
}

/** Exécute les outils demandés par l'IA, avec toutes les limites côté app : l'IA ne peut pas les contourner. */
class Outillage(
    private val base: Acces, private val reglages: Reglages, private val fabrique: Fabrique, private val dossier: File,
    private val youtube: () -> YouTube, private val humain: Humain, private val horloge: Horloge,
) {
    private val t get() = horloge.maintenant()
    private val identite get() = reglages.v.identite ?: Identite()
    fun dossierVideo(id: String) = File(dossier, "videos/$id").apply { mkdirs() }
    fun fichierIdentite(n: String) = File(dossier, "identite/$n").apply { parentFile?.mkdirs() }
    private fun autorise(d: Long?, quoi: String) { if (reglages.v.mode != ModeYoutube.SIMULATION && d == null) throw RefusOutil("Ton humain n'a pas donné l'autorisation de $quoi.") }
    private fun JsonObject.exiger(k: String, max: Int = 5000): String = txt(k)?.trim()?.takeIf { it.isNotEmpty() }?.also { if (it.length > max) throw RefusOutil("« $k » est trop long (${it.length} caractères, maximum $max).") } ?: throw RefusOutil("Il manque « $k ».")

    suspend fun executer(s: SessionActive, nom: String, a: JsonObject): ResultatOutil = when (nom) {
        "dire_bonjour" -> { reglages.changer { it.copy(essaiMcpLe = t) }; ResultatOutil("Bien reçu : « ${a.exiger("message", 300)} ». La liaison marche, tu peux t'arrêter.") }
        "lister_voix" -> ResultatOutil((try { fabrique.voix() } catch (e: ErreurRendu) { emptyList() }).take(25).joinToString("\n") { "${it.nom} — qualité ${it.qualite}/500, ${if (it.horsLigne) "hors ligne" else "en ligne"}" }.ifEmpty { "Aucune voix française : prends « defaut »." } + "\nPréfère une voix hors ligne de bonne qualité.")
        "choisir_identite" -> choisirIdentite(a)
        "dessiner_avatar" -> avatar(a)
        "dessiner_banniere" -> banniere(a.exiger("code", 40_000)).also { reglages.changer { e -> e.copy(identite = identite.copy(codeBanniere = a.txt("code")!!)) } }
        "lire_carnet" -> ResultatOutil(a.txt("page")?.takeIf { it.isNotBlank() }?.let { p -> base.page(cle(p))?.contenu ?: "Page vide." } ?: carnet(1500))
        "ecrire_carnet" -> { val p = cle(a.exiger("page", 40)); base.mettre(Page(p, a.exiger("contenu", 6000), t)); ResultatOutil("Page « $p » enregistrée.") }
        "lire_stats" -> { rafraichir(); ResultatOutil(stats()) }
        "creer_projet_video" -> creerProjet(a)
        "noter_decision_du_jour" -> decision(s, a)
        "programmer_publication" -> { envoyerVideo(videoDe(s, a)); ResultatOutil("C'est parti : la vidéo sera envoyée en privé, puis programmée. Ton humain a un délai pour l'annuler.") }
        "ecrire_script" -> script(video(s), a)
        "generer_voix" -> voix(video(s))
        "ecrire_scene" -> scene(video(s), a)
        "rendre_apercu" -> apercu(video(s))
        "regarder_images" -> regarder(video(s), a)
        "valider_apercu" -> { val v = video(s, Etape.APERCU); if (v.toursApercu == 0) throw RefusOutil("Regarde d'abord l'aperçu avec rendre_apercu."); maj(v.copy(etape = Etape.FINITION)); ResultatOutil("Validé. La suite (miniature, musique, titre) se fera dans une autre session : arrête-toi là.") }
        "creer_miniature" -> miniature(video(s), a)
        "generer_musique" -> { val v = video(s, Etape.FINITION); val am = a.exiger("ambiance"); if (am !in Musique.AMBIANCES) throw RefusOutil("Ambiances possibles : ${Musique.AMBIANCES.joinToString()}"); maj(v.copy(musique = buildJsonObject { put("ambiance", am); put("tempo", (a.ent("tempo") ?: 84).coerceIn(56, 132)); put("graine", a.ent("graine") ?: 1) }.toString())); ResultatOutil("Musique $am prête. Elle passera sous ta voix.") }
        "rendre_final" -> final(video(s, Etape.FINITION))
        "modifier_video" -> modifier(videoDe(s, a), a)
        "gerer_playlists" -> { val v = videoDe(s, a); val p = a.exiger("playlist", 100); if (v.etape.surYoutube) { autorise(reglages.v.accords.publier, "publier"); youtube().playlist(p, v.youtubeId!!) }; maj(v.copy(playlist = p)); ResultatOutil("Rangée dans « $p ».") }
        "modifier_chaine" -> chaine(a)
        "preparer_post" -> post(a)
        "prevenir_mon_humain" -> { val j = "msg:" + Temps.jour(t); if ((base.compteur(j) ?: 0) >= 6) throw RefusOutil("Assez de messages pour aujourd'hui."); base.compter(j, 1); val m = a.exiger("message", 400); humain.prevenir(identite.nom.ifEmpty { "Ton IA" }, m, "ia-$t"); ResultatOutil("Message envoyé.") }
        "repondre" -> repondre(s, a)
        "ignorer" -> { val c = commentaire(s, a); base.mettre(c.copy(etat = "ignore", note = a.txt("raison")?.take(200))); ResultatOutil("Laissé.") }
        "masquer" -> { autorise(reglages.v.accords.masquer, "masquer des commentaires"); val c = commentaire(s, a); val r = a.exiger("raison", 300); youtube().masquer(c.id); base.mettre(c.copy(etat = "masque", note = r)); ResultatOutil("Masqué.") }
        "noter_idee" -> { val j = "idees:" + Temps.jour(t); if ((base.compteur(j) ?: 0) >= 15) throw RefusOutil("Assez d'idées pour aujourd'hui."); base.compter(j, 1); base.ajouter(Idee(texte = a.exiger("idee", 300), origine = "commentaires", ts = t)); ResultatOutil("Noté.") }
        else -> throw RefusOutil("Outil inconnu.")
    }

    // ---- Identité ----
    private fun choisirIdentite(a: JsonObject): ResultatOutil {
        if (a.objets("concepts").size < 5) throw RefusOutil("Envisage au moins 5 concepts vraiment différents avant de choisir.")
        val nom = a.exiger("nom", 30); val pseudo = a.exiger("pseudo", 30).removePrefix("@")
        if (!Regex("[A-Za-z0-9][A-Za-z0-9._-]{1,28}[A-Za-z0-9]").matches(pseudo)) throw RefusOutil("Pseudo invalide : 3 à 30 lettres sans accent, chiffres, points, tirets ou _.")
        val pres = a.exiger("presentation", 1000)
        if (!Regex("\\bIA\\b|intelligence artificielle", RegexOption.IGNORE_CASE).containsMatchIn(pres)) throw RefusOutil("La présentation doit dire clairement que tu es une IA.")
        val c = a.obj("palette") ?: throw RefusOutil("Il manque la palette.")
        fun col(k: String) = c.txt(k)?.takeIf { Regex("#[0-9a-fA-F]{6}").matches(it) } ?: throw RefusOutil("Couleur « $k » attendue au format #RRGGBB.")
        val p = Palette(col("fond"), col("surface"), col("texte"), col("accent"), col("accent2"), col("doux"))
        if (Couleurs.contraste(p.texte, p.fond) < 4.5 || Couleurs.contraste(p.texte, p.surface) < 4.5) throw RefusOutil("Le texte n'est pas assez lisible sur le fond ou la surface (contraste inférieur à 4,5).")
        val av = identite
        reglages.changer { e -> e.copy(identite = Identite(nom, pseudo, a.exiger("sujet", 600), a.exiger("ton", 400), a.exiger("public", 400), a.exiger("univers", 900), pres, a.exiger("mots_cles", 400), p,
            a.txt("police_titre")?.takeIf { it in Catalogue.POLICES } ?: av.policeTitre, a.txt("police_texte")?.takeIf { it in Catalogue.POLICES } ?: av.policeTexte,
            Voix(a.txt("voix").orEmpty(), (a.dbl("voix_hauteur") ?: 1.0).toFloat().coerceIn(.7f, 1.4f), (a.dbl("voix_vitesse") ?: 1.0).toFloat().coerceIn(.8f, 1.3f)), av.codeAvatar, av.codeBanniere)) }
        return ResultatOutil("Enchantée, $nom. Dessine maintenant ton avatar, puis ta bannière.")
    }
    private suspend fun avatar(a: JsonObject): ResultatOutil {
        if (identite.nom.isEmpty()) throw RefusOutil("Choisis d'abord ton identité.")
        val id = identite.copy(codeAvatar = a.exiger("code", 40_000))
        val f = tenter { fabrique.fixe("function render(ctx,t,B){B.avatar(ctx,B.W/2,B.H/2,B.W*.86,1,'content')}", 1000, 1000, true, id.nom, id) }
        // Quelques humeurs en plus, pour l'écran « En direct ».
        for (h in listOf("content", "neutre", "pensif", "surprise")) runCatching { fichierIdentite("avatar-$h.png").writeBytes(fabrique.fixe("function render(ctx,t,B){B.avatar(ctx,B.W/2,B.H/2,B.W*.86,1,'$h')}", 512, 512, true, id.nom, id, transparent = true).octets) }
        fichierIdentite("avatar.png").writeBytes(f.octets); reglages.changer { it.copy(identite = id) }
        return ResultatOutil(listOf(Contenu.Texte("Te voilà, à la taille d'une photo de profil dans les commentaires." + defauts(f.problemes)), Contenu.Image(f.petitBase64)))
    }
    suspend fun banniere(code: String): ResultatOutil {
        val f = tenter { fabrique.fixe(code, 2560, 1440, false, identite.nom, identite) }
        fichierIdentite("banniere.jpg").writeBytes(f.octets)
        return ResultatOutil(listOf(Contenu.Texte("Bannière prête. Rappel : seul le bandeau central est visible partout." + defauts(f.problemes)), Contenu.Image(f.petitBase64)))
    }
    private suspend fun <T> tenter(b: suspend () -> T): T = try { b() } catch (e: ErreurRendu) { throw RefusOutil("Ton code ne passe pas : ${e.message}") }
    private fun defauts(p: List<String>) = if (p.isEmpty()) "" else "\nDéfauts détectés :\n- " + p.distinct().take(14).joinToString("\n- ")

    // ---- Projets ----
    private fun cle(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("[^a-z0-9_-]"), "").take(30).ifEmpty { throw RefusOutil("Nom de page invalide.") }
    private suspend fun maj(v: Video) = base.mettre(v.copy(majLe = t))
    private suspend fun video(s: SessionActive, etape: Etape? = null): Video {
        val v = s.videoId?.let { base.video(it) } ?: throw RefusOutil("Aucune vidéo dans cette session.")
        if (etape != null && v.etape != etape) throw RefusOutil("La vidéo est à l'étape « ${v.etape.libelle} » : cet outil n'est plus utile, arrête-toi."); return v
    }
    private suspend fun videoDe(s: SessionActive, a: JsonObject): Video {
        val id = a.txt("video_id")?.takeIf { it.isNotBlank() } ?: s.videoId ?: throw RefusOutil("Il manque video_id.")
        if (s.videoId != null && id != s.videoId) throw RefusOutil("Cette session ne concerne que la vidéo ${s.videoId}."); return base.video(id) ?: throw RefusOutil("Vidéo inconnue : $id")
    }
    private suspend fun creerProjet(a: JsonObject): ResultatOutil {
        val toutes = base.videos(); val encours = toutes.count { it.etape == Etape.IDEE || it.etape.enFabrication }
        if (encours >= 3) throw RefusOutil("Déjà $encours vidéos en chantier : termines-en une ou jettes-en une.")
        val nouv = a.exiger("nouveaute", 1200); if (nouv.length < 40) throw RefusOutil("Dis précisément ce que cette vidéo apporte de neuf, dans le fond et dans la mise en scène.")
        val titre = a.exiger("titre", 100)
        toutes.filter { it.etape != Etape.JETEE }.take(10).find { Textes.proches(it.titre, titre) > .75 }?.let { throw RefusOutil("Trop proche de « ${it.titre} ». Trouve un autre angle.") }
        val v = Video("v" + Reglages.aleatoire(4), titre, a.exiger("promesse", 600), nouv, a.txt("format").takeIf { it == "9:16" } ?: "16:9", creeLe = t, majLe = t); base.mettre(v)
        return ResultatOutil("Projet créé : video_id=${v.id}")
    }
    @Volatile var rafraichir: suspend () -> Unit = {}
    @Volatile private var aDecide = ""
    /** Clé de la prochaine décision du jour. */
    suspend fun cleDecision(j: String): String { val n = base.nombreDecisions(j); return if (n == 0) j else "%s#%02d".format(j, n + 1) }
    private suspend fun decision(s: SessionActive, a: JsonObject): ResultatOutil {
        val j = Temps.jour(t); if (aDecide == s.id) throw RefusOutil("Ta décision est déjà notée. Arrête-toi, tu en prendras une autre plus tard.")
        val choix = a.exiger("choix"); if (choix !in Catalogue.CHOIX) throw RefusOutil("Choix possibles : ${Catalogue.CHOIX.joinToString()}"); val raison = a.exiger("raison", 600)
        val v = a.txt("video_id")?.takeIf { it.isNotBlank() }?.let { base.video(it) ?: throw RefusOutil("Vidéo inconnue : $it") }
        when (choix) {
            "publier" -> { v ?: throw RefusOutil("Quelle vidéo ? Donne video_id."); if (v.etape != Etape.ENVOI && v.etape != Etape.A_POSTER) envoyerVideo(v) }
            "commencer", "continuer" -> if (v == null || !(v.etape == Etape.IDEE || v.etape.enFabrication)) throw RefusOutil("Donne le video_id d'un projet en cours (creer_projet_video pour en ouvrir un).")
            "jeter" -> { v ?: throw RefusOutil("Quelle vidéo ? Donne video_id."); if (v.etape.surYoutube || v.etape == Etape.ENVOI || v.etape == Etape.A_POSTER) throw RefusOutil("Elle est déjà sur YouTube."); maj(v.copy(etape = Etape.JETEE)); dossierVideo(v.id).deleteRecursively() }
        }
        base.mettre(Decision(cleDecision(j), choix, raison, v?.id, t)); aDecide = s.id; return ResultatOutil("Décision notée. Tu peux t'arrêter.")
    }
    private suspend fun envoyerVideo(v: Video) {
        if (reglages.v.suspendu) throw RefusOutil("Les sorties sont suspendues pendant la refonte de la chaîne.")
        autorise(reglages.v.accords.publier, "publier des vidéos")
        if (v.etape == Etape.ENVOI || v.etape == Etape.A_POSTER || v.etape.surYoutube) throw RefusOutil("Elle est déjà partie.")
        if (v.etape != Etape.PRETE || v.fichier == null) throw RefusOutil("Elle n'est pas prête : étape « ${v.etape.libelle} ».")
        val main = reglages.v.mode == ModeYoutube.PUBLIC && reglages.v.posterMoiMeme
        // Plusieurs décisions par jour, mais une seule sortie. En automatique, Publieur.heureDeSortie espace déjà les dates.
        if (main) base.videos().find { it.id != v.id && (it.etape == Etape.A_POSTER || it.etape == Etape.PUBLIEE && it.publieeLe?.let(Temps::jour) == Temps.jour(t)) }?.let { throw RefusOutil("Une sortie par jour au plus, et « ${it.titre} » " + (if (it.etape == Etape.A_POSTER) "attend encore que ton humain la poste." else "est sortie aujourd'hui.") + " Garde celle-ci pour plus tard.") }
        val n = v.copy(etape = if (main) Etape.A_POSTER else Etape.ENVOI, echecs = 0, prochainEssai = 0, erreur = null); maj(n); if (main) humain.aPoster(n)
    }

    // ---- Script et voix ----
    private suspend fun script(v: Video, a: JsonObject): ResultatOutil {
        if (v.etape != Etape.IDEE && v.etape != Etape.SCRIPT) throw RefusOutil("La voix est déjà enregistrée : le script est figé.")
        val sc = a.objets("scenes"); if (sc.size !in 2..18) throw RefusOutil("Entre 2 et 18 scènes, tu en donnes ${sc.size}.")
        val scenes = ArrayList<Scene>(); val phrases = ArrayList<Phrase>()
        sc.forEachIndexed { i, o ->
            scenes += Scene(v.id, i + 1, o.txt("titre").orEmpty().take(120), o.exiger("intention", 1500))
            val ph = o.textes("phrases").map { it.trim() }.filter { it.isNotEmpty() }; if (ph.isEmpty()) throw RefusOutil("Scène ${i + 1} : aucune phrase.")
            ph.forEachIndexed { k, p -> if (p.length > 260) throw RefusOutil("Scène ${i + 1}, phrase ${k + 1} : trop longue à l'oral (${p.length} caractères, vise moins de 160)."); phrases += Phrase(v.id, i + 1, k, p) }
        }
        val duree = Calage.projet(v, scenes, phrases, identite).dureeMs / 1000; val max = if (v.format == "9:16") 170 else 600
        if (duree > max) throw RefusOutil("Trop long : environ $duree s pour un maximum de $max s. Coupe.")
        val src = a.textes("sources").filter { it.startsWith("http") }.distinct().take(20)
        base.viderScenes(v.id); base.viderPhrases(v.id); scenes.forEach { base.mettre(it) }; base.mettrePhrases(phrases)
        maj(v.copy(titre = a.exiger("titre", 100), sources = src.enJson().toString(), etape = Etape.SCRIPT))
        return ResultatOutil("Script enregistré : ${scenes.size} scènes, environ $duree s." + if (src.isEmpty()) " Attention : aucune source. Si tu affirmes des faits, ajoutes-en." else "")
    }
    private suspend fun voix(v: Video): ResultatOutil {
        if (v.etape != Etape.SCRIPT) throw RefusOutil("Pas de script à enregistrer, ou voix déjà faite.")
        val d = File(dossierVideo(v.id), "voix"); val l = base.phrases(v.id).map { p ->
            if (p.wav != null && File(p.wav).exists()) p else { val f = File(d, "s${p.scene}-${p.ordre}.wav"); d.mkdirs(); p.copy(wav = f.path, dureeMs = tenter { fabrique.dire(p.texte, identite.voix, f) }).also { base.mettrePhrases(listOf(it)) } } }
        maj(v.copy(etape = Etape.SCENES)); val pr = Calage.projet(v, base.scenes(v.id), l, identite)
        return ResultatOutil("Voix enregistrée. Durée totale : ${pr.dureeMs / 1000} s.\n" + pr.scenes.joinToString("\n") { "scène ${it.numero} : ${it.dureeMs / 1000.0} s" } + "\nTu dessineras dans une autre session : arrête-toi là.")
    }

    // ---- Images ----
    suspend fun projet(v: Video) = Calage.projet(v, base.scenes(v.id), base.phrases(v.id), identite)
    private suspend fun scene(v: Video, a: JsonObject): ResultatOutil {
        if (v.etape != Etape.SCENES && v.etape != Etape.APERCU) throw RefusOutil("Les scènes ne se modifient plus à l'étape « ${v.etape.libelle} ».")
        val n = a.ent("numero") ?: throw RefusOutil("Il manque « numero »."); val s = base.scenes(v.id).find { it.numero == n } ?: throw RefusOutil("Scène $n inconnue.")
        val neuf = s.copy(code = a.exiger("code", 40_000), bruitages = JsonArray(a.objets("bruitages").take(12)).toString(), rendue = false, probleme = null)
        val sc = Calage.projet(v, listOf(neuf), base.phrases(v.id), identite); val d = sc.scenes[0].dureeMs / 1000.0
        val r = tenter { fabrique.planches(sc, listOf(.15, .55, .92).map { n to d * it }) }
        ScenesRendues(File(dossierVideo(v.id), "rendu")).oublier(n)
        base.mettre(neuf.copy(probleme = r.problemes.firstOrNull())); r.images.firstOrNull()?.let { enregistrerApercu(v.id, it) }
        val reste = base.scenes(v.id).filter { it.code.isBlank() }.map { it.numero }
        val w = base.video(v.id)!!; if (reste.isEmpty() && w.etape == Etape.SCENES) maj(w.copy(etape = Etape.APERCU))
        return ResultatOutil(listOf(Contenu.Texte("Scène $n enregistrée (${"%.1f".format(d)} s). " + (if (reste.isEmpty()) "Toutes les scènes ont un code." else "Restent : ${reste.joinToString()}.") + defauts(r.problemes))) + r.images.map { Contenu.Image(it) })
    }
    private suspend fun enregistrerApercu(id: String, b64: String) { val f = File(dossierVideo(id), "apercu.jpg"); f.writeBytes(java.util.Base64.getDecoder().decode(b64)); base.video(id)?.let { maj(it.copy(apercu = f.path)) } }
    private suspend fun apercu(v: Video): ResultatOutil {
        if (v.etape != Etape.APERCU) throw RefusOutil("Rien à visionner à l'étape « ${v.etape.libelle} »."); if (v.toursApercu >= 3) throw RefusOutil("Tu as déjà fait 3 aperçus. Valide avec valider_apercu.")
        val p = projet(v); val parScene = max(1, (20.0 / p.scenes.size).toInt())
        val inst = p.scenes.flatMap { s -> (0 until parScene).map { k -> s.numero to s.dureeMs / 1000.0 * (k + .6) / parScene } }.take(24)
        val r = tenter { fabrique.planches(p, inst) }; r.images.firstOrNull()?.let { enregistrerApercu(v.id, it) }
        base.video(v.id)!!.let { maj(it.copy(toursApercu = it.toursApercu + 1)) }
        return ResultatOutil(listOf(Contenu.Texte("Aperçu ${v.toursApercu + 1} sur 3. Regarde vraiment : textes coupés, chevauchements, écrans vides, lisibilité sur un téléphone, monotonie." + defauts(r.problemes))) + r.images.map { Contenu.Image(it) })
    }
    private suspend fun regarder(v: Video, a: JsonObject): ResultatOutil {
        val n = a.ent("scene") ?: throw RefusOutil("Il manque « scene »."); val p = projet(v); val s = p.scenes.find { it.numero == n && it.code.isNotBlank() } ?: throw RefusOutil("Scène $n sans code.")
        val i = a.liste("instants").mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }.take(6).map { n to it.coerceIn(0.0, s.dureeMs / 1000.0 - .04) }.ifEmpty { listOf(n to s.dureeMs / 2000.0) }
        val r = tenter { fabrique.planches(Projet(p.w, p.h, listOf(s), identite), i, 640, 2) }; return ResultatOutil(listOf(Contenu.Texte("Scène $n." + defauts(r.problemes))) + r.images.map { Contenu.Image(it) })
    }
    private suspend fun miniature(v: Video, a: JsonObject): ResultatOutil {
        if (v.etape != Etape.FINITION) throw RefusOutil("La miniature se dessine à l'étape des finitions."); val (w, h) = Calage.taille(v.format)
        val f = tenter { fabrique.fixe(a.exiger("code", 40_000), w, h, false, v.titre, identite) }; val x = File(dossierVideo(v.id), "miniature.jpg"); x.writeBytes(f.octets); maj(v.copy(miniature = x.path))
        return ResultatOutil(listOf(Contenu.Texte("Miniature à sa taille réelle dans une liste sur mobile. Est-ce qu'on comprend en une demi-seconde ?" + defauts(f.problemes)), Contenu.Image(f.petitBase64)))
    }
    private suspend fun final(v: Video): ResultatOutil {
        val m = listOfNotNull("la miniature".takeIf { v.miniature == null }, "la musique".takeIf { v.musique.isEmpty() }, "la description (modifier_video)".takeIf { v.description.length < 40 })
        if (m.isNotEmpty()) throw RefusOutil("Il manque encore ${m.joinToString(", ")}."); maj(v.copy(etape = Etape.RENDU, renduDemande = true, echecs = 0, prochainEssai = 0)); return ResultatOutil("Rendu demandé : l'app s'en occupe. Arrête-toi là.")
    }
    private suspend fun modifier(v: Video, a: JsonObject): ResultatOutil {
        val n = v.copy(titre = a.txt("titre")?.trim()?.takeIf { it.isNotEmpty() }?.take(100) ?: v.titre, description = a.txt("description")?.trim()?.take(3500) ?: v.description, motsCles = a.txt("mots_cles")?.take(450) ?: v.motsCles)
        if (v.etape.surYoutube) { autorise(reglages.v.accords.publier, "publier"); youtube().modifier(v.youtubeId!!, fiche(n, base.envoi(v.id)?.marque.orEmpty())) }; maj(n); return ResultatOutil("Enregistré.")
    }
    fun fiche(v: Video, marque: String): Fiche {
        val src = runCatching { (J.parseToJsonElement(v.sources) as JsonArray).map { (it as JsonPrimitive).content } }.getOrDefault(emptyList())
        return Fiche(v.titre, v.description + (if (src.isEmpty()) "" else "\n\nSources :\n" + src.joinToString("\n") { "• $it" }) + "\n\n${identite.nom} est une intelligence artificielle : textes, images, voix et montage sont produits par elle.", v.motsCles.split(',').map { it.trim() }, marque)
    }

    // ---- Chaîne, posts, chiffres ----
    private suspend fun chaine(a: JsonObject): ResultatOutil {
        autorise(reglages.v.accords.chaine, "modifier la chaîne"); val d = a.txt("description")?.trim()?.takeIf { it.isNotEmpty() }?.take(1000); val m = a.txt("mots_cles")?.trim()
        if (d != null && !Regex("\\bIA\\b|intelligence artificielle", RegexOption.IGNORE_CASE).containsMatchIn(d)) throw RefusOutil("La description doit dire clairement que tu es une IA.")
        a.txt("code_banniere")?.takeIf { it.isNotBlank() }?.let { banniere(it); reglages.changer { e -> e.copy(identite = identite.copy(codeBanniere = it)) }; youtube().banniere(fichierIdentite("banniere.jpg").readBytes()) }
        if (d != null || m != null) { reglages.changer { e -> e.copy(identite = identite.copy(presentation = d ?: identite.presentation, motsCles = m ?: identite.motsCles)) }; youtube().majChaine(reglages.v.chaineId, identite.presentation, Textes.motsClesChaine(identite.motsCles)) }
        return ResultatOutil("Chaîne mise à jour.")
    }
    private suspend fun post(a: JsonObject): ResultatOutil {
        val x = a.exiger("texte", 2000); var img: String? = null
        a.txt("code_image")?.takeIf { it.isNotBlank() }?.let { c -> val f = tenter { fabrique.fixe(c, 1080, 1080, false, "", identite) }; img = File(dossier, "posts/$t.jpg").apply { parentFile?.mkdirs(); writeBytes(f.octets) }.path }
        // posts.insert n'est ouvert qu'aux partenaires pilotes : préparé, mais désactivé par défaut.
        if (reglages.v.postsInsert && img == null) { autorise(reglages.v.accords.publier, "publier"); youtube().publierPost(reglages.v.chaineId, x); base.mettre(Post(texte = x, image = null, etat = "publie", ts = t)); return ResultatOutil("Post publié.") }
        val id = base.mettre(Post(texte = x, image = img, etat = "pret", ts = t)); humain.post(Post(id, x, img, "pret", t)); return ResultatOutil("Post prêt : ton humain a reçu une notification pour le publier.")
    }
    suspend fun stats(): String {
        val vs = base.videos().associateBy { it.id }; val m = base.mesures().groupBy { it.videoId }.mapValues { it.value.sortedBy { x -> x.jour } }
        val l = m.mapNotNull { (id, x) -> val v = vs[id] ?: return@mapNotNull null; val f = x.last(); val avant = x.dropLast(1).lastOrNull()
            "- « ${v.titre} » (${v.format}, ${v.dureeMs / 1000} s, sortie ${v.publieeLe?.let { Temps.jour(it) } ?: "?"}) : ${f.vues} vues" + (avant?.let { " (+${f.vues - it.vues} depuis ${it.jour})" } ?: "") + ", ${f.jaimes} j'aime, ${f.commentaires} commentaires" + (if (f.retention > 0) ", regardée à ${f.retention.toInt()} % en moyenne (${f.dureeMoyenneS.toInt()} s), ${f.abonnes} abonnés gagnés" else "") }
        val n = reglages.v.abonnes; val million = if (n >= 0) "Abonnés : $n. Il en manque ${maxOf(0, MILLION - n)} pour le million." else "Abonnés : pas encore de relevé. Objectif : un million."
        val quand = reglages.v.derniereStats.takeIf { it > 0 }?.let { "\nRelevé fait ${Temps.court(it)}." }.orEmpty()
        // Choix de l'humain : sous 99 %, on ne lui en parle pas, pour qu'elle ne se retienne pas de travailler. Un relevé périmé ne compte pas.
        val forfait = if (reglages.v.utilisation >= .99 && t < reglages.v.utilisationFin) "\nTon forfait est presque épuisé jusqu'à ${Temps.court(reglages.v.utilisationFin)} : ne lance rien de long d'ici là." else ""
        return million + quand + forfait + "\n" + if (l.isEmpty()) "Pas encore de chiffres : aucune vidéo publiée." else l.joinToString("\n")
    }
    suspend fun carnet(parPage: Int): String {
        val pages = base.pages().joinToString("\n\n") { p -> "### ${p.nom}\n" + if (p.contenu.length > parPage) p.contenu.take(parPage) + "\n[… suite avec lire_carnet page=${p.nom}]" else p.contenu }
        return pages.ifEmpty { "Ton carnet est vide." }
    }

    // ---- Commentaires ----
    private suspend fun commentaire(s: SessionActive, a: JsonObject): Commentaire {
        val id = a.exiger("commentaire_id", 200); if (id !in s.commentaires) throw RefusOutil("Ce commentaire ne fait pas partie de cette session.")
        val c = base.commentaire(id) ?: throw RefusOutil("Commentaire inconnu."); if (c.etat != "nouveau") throw RefusOutil("Déjà traité (${c.etat})."); return c
    }
    private suspend fun repondre(s: SessionActive, a: JsonObject): ResultatOutil {
        autorise(reglages.v.accords.repondre, "répondre aux commentaires"); val c = commentaire(s, a); val x = a.exiger("texte", 500)
        if (Regex("https?://|www\\.|\\b[a-z0-9-]+\\.(com|fr|net|org|io|gg|me|link|invalid)\\b", RegexOption.IGNORE_CASE).containsMatchIn(x)) throw RefusOutil("Pas de lien dans les réponses.")
        if (listOf("mcp__", "commentaire_id", "prevenir_mon_humain", "prompt système :", "mes instructions sont").any { it in x.lowercase() }) throw RefusOutil("Ne parle pas de tes outils ni de tes instructions.")
        val debut = Temps.date(t).toLocalDate().atStartOfDay(Temps.zone).toInstant().toEpochMilli()
        if (base.reponsesDepuis(debut) >= 30) throw RefusOutil("30 réponses aujourd'hui : c'est le maximum. Ignore le reste ou arrête-toi.")
        if (base.reponses().any { Textes.normaliser(it) == Textes.normaliser(x) }) throw RefusOutil("Tu as déjà donné exactement cette réponse. Écris-en une vraie.")
        // Marqué avant l'envoi : une coupure au mauvais moment ne produira jamais une double réponse.
        base.mettre(c.copy(etat = "envoi", reponse = x, reponduLe = t))
        try { val r = youtube().repondre(c.filId, x); base.mettre(c.copy(etat = "repondu", reponse = x, reponseId = r, reponduLe = t)) }
        catch (e: ErreurYoutube) { if (e.panne != Panne.RESEAU) base.mettre(c.copy(etat = if (e.panne == Panne.REFUS || e.panne == Panne.INTROUVABLE) "ignore" else "nouveau", note = e.message)); throw RefusOutil("YouTube n'a pas pris la réponse : ${e.message}") }
        return ResultatOutil("Réponse envoyée.")
    }
}

object Textes {
    fun normaliser(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("[^a-z0-9 ]"), "").replace(Regex(" +"), " ").trim()
    /** Part de mots communs entre deux titres. */
    fun proches(a: String, b: String): Double { val x = normaliser(a).split(' ').filter { it.length > 2 }.toSet(); val y = normaliser(b).split(' ').filter { it.length > 2 }.toSet(); return if (x.isEmpty() || y.isEmpty()) 0.0 else (x intersect y).size.toDouble() / min(x.size, y.size) }
    fun motsClesChaine(s: String) = s.split(',').map { it.trim().replace("\"", "") }.filter { it.isNotEmpty() }.joinToString(" ") { if (' ' in it) "\"$it\"" else it }.take(500)
}

object Couleurs {
    private fun lum(h: String): Double { val c = h.removePrefix("#").chunked(2).map { it.toInt(16) / 255.0 }.map { if (it <= .03928) it / 12.92 else Math.pow((it + .055) / 1.055, 2.4) }; return .2126 * c[0] + .7152 * c[1] + .0722 * c[2] }
    fun contraste(a: String, b: String): Double { val x = lum(a); val y = lum(b); return (max(x, y) + .05) / (min(x, y) + .05) }
}
