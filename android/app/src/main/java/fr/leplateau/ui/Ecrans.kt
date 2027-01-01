package fr.leplateau.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import fr.leplateau.*
import fr.leplateau.R
import fr.leplateau.cerveau.Temps
import fr.leplateau.donnees.*
import fr.leplateau.regie.Activite
import fr.leplateau.youtube.ErreurYoutube
import kotlinx.coroutines.*
import java.io.File

val LocalStudio = staticCompositionLocalOf<Studio> { error("studio") }
val S @Composable get() = LocalStudio.current
@Composable fun etat() = S.reglages.etat.collectAsStateWithLifecycle().value

/** Vrai quand le haut de l'écran est le plateau coloré. */
internal val haut = mutableStateOf(false)
internal val accueil = mutableStateOf(false)

@Composable
fun Racine(s: Studio, demande: MutableState<String?>) {
    val r by s.reglages.etat.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalStudio provides s) { PlateauTheme(r.identite?.palette ?: Palette()) {
        // Icônes système lisibles sur les couleurs de l'IA ; le haut de l'écran est parfois sombre.
        val hautSombre = (if (haut.value) C.accent2 else C.fond).luminance() < .4f; val vue = androidx.compose.ui.platform.LocalView.current; val fondClair = C.surface.luminance() > .4f
        SideEffect { (vue.context as? android.app.Activity)?.window?.let { w -> w.isNavigationBarContrastEnforced = false; androidx.core.view.WindowCompat.getInsetsController(w, vue).apply { isAppearanceLightStatusBars = !hautSombre; isAppearanceLightNavigationBars = fondClair && !accueil.value } } }
        Box(Modifier.fillMaxSize().background(C.fond)) {
            when {
                !r.installationFinie -> Installation()
                !r.identiteConfirmee -> Naissance()
                else -> Maison(demande)
            } } } }
}

private enum class Onglet(val nom: String, val icone: androidx.compose.ui.graphics.vector.ImageVector) { DIRECT("En direct", Icones.direct), VIDEOS("Vidéos", Icones.video), COMMUNAUTE("Communauté", Icones.bulle), CARNET("Carnet", Icones.carnet), CHIFFRES("Stats", Icones.chiffres) }

@Composable
private fun Maison(demande: MutableState<String?>) {
    var onglet by rememberSaveable { mutableStateOf(Onglet.DIRECT) }; var reglages by rememberSaveable { mutableStateOf(false) }; var video by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(demande.value) { demande.value?.takeIf { it.startsWith("video:") }?.let { reglages = false; video = it.removePrefix("video:") }; when (demande.value) { "videos" -> { onglet = Onglet.VIDEOS; reglages = false }; else -> {} }; demande.value = null }
    BackHandler(reglages || video != null || onglet != Onglet.DIRECT) { if (video != null) video = null else if (reglages) reglages = false else onglet = Onglet.DIRECT }
    if (reglages) { Reglage { reglages = false }; return }
    video?.let { UneVideo(it) { video = null }; return }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) { when (onglet) { Onglet.DIRECT -> Direct({ reglages = true }) { video = it }; Onglet.VIDEOS -> Videos { video = it }; Onglet.COMMUNAUTE -> Communaute(); Onglet.CARNET -> Carnet(); Onglet.CHIFFRES -> Chiffres() } }
        Row(Modifier.fillMaxWidth().background(C.surface).navigationBarsPadding().padding(horizontal = 6.dp)) {
            Onglet.entries.forEach { o -> val a = o == onglet; Column(Modifier.weight(1f).heightIn(min = 60.dp).clickable(role = Role.Tab) { onglet = o }.semantics { selected = a }.padding(top = 8.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(o.icone, null, Modifier.size(24.dp), if (a) C.accent2 else C.discret); Ligne(o.nom, T.petit.copy(fontSize = 12.sp, fontWeight = if (a) androidx.compose.ui.text.font.FontWeight.Bold else null), if (a) C.texte else C.discret, max = 1) } } }
    }
}

@Composable fun image(chemin: String?, version: Any? = null, reduction: Int = 1): ImageBitmap? = produceState<ImageBitmap?>(null, chemin, version) { value = chemin?.let { c -> withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(c, BitmapFactory.Options().apply { inSampleSize = reduction })?.asImageBitmap() }.getOrNull() } } }.value

/** Le personnage que l'IA s'est dessiné ; à défaut, une silhouette. */
@Composable
fun Personnage(humeur: String, taille: Dp, actif: Boolean, modifier: Modifier = Modifier) {
    val s = S; val r = etat(); val d = File(s.dossier, "identite"); val f = File(d, "avatar-$humeur.png").takeIf { it.exists() } ?: File(d, "avatar.png")
    val img = image(f.path, r.identite?.codeAvatar.hashCode()); val anime = android.provider.Settings.Global.getFloat(LocalContext.current.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0
    val b = if (actif && anime) rememberInfiniteTransition(label = "p").animateFloat(0f, 1f, infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p").value else 0f
    Box(modifier.size(taille).graphicsLayer { translationY = -b * 9.dp.toPx(); rotationZ = (b - .5f) * if (actif) 2.4f else 0f; scaleY = 1f + b * .015f }, Alignment.Center) {
        if (img != null) Image(img, "Personnage de l'IA", Modifier.fillMaxSize()) else Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_avant), null, Modifier.requiredSize(taille * 1.7f), Color.Unspecified) }
}

@Composable
private fun Direct(reglages: () -> Unit, video: (String) -> Unit) {
    val s = S; val r = etat(); val portee = rememberCoroutineScope(); val a by s.regie.activite.collectAsStateWithLifecycle(); val pensees by remember { s.base.fluxPensees(120) }.collectAsStateWithLifecycle(emptyList()); var decisions by rememberSaveable { mutableStateOf(false) }
    val vs by remember { s.base.fluxVideos() }.collectAsStateWithLifecycle(emptyList()); val prochaine = vs.filter { it.etape == Etape.PROGRAMMEE }.minByOrNull { it.publierLe ?: Long.MAX_VALUE }; val ds by remember { s.base.fluxDecisions() }.collectAsStateWithLifecycle(emptyList())
    val liste = androidx.compose.foundation.lazy.rememberLazyListState(); val enHaut by remember { derivedStateOf { liste.firstVisibleItemIndex == 0 } }; val glisse by remember { derivedStateOf { liste.firstVisibleItemIndex > 0 || liste.firstVisibleItemScrollOffset > 0 } }
    LaunchedEffect(enHaut) { haut.value = enHaut }
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), liste, contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Scene(a, pensees.firstOrNull { it.genre == "pensee" }, reglages) }
        item { Column(Modifier.padding(horizontal = 18.dp)) {
            Etats(r)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (r.pause) Bouton("Reprendre", Modifier.weight(1f), icone = Icones.lecture) { s.portee.launch { s.regie.reprendre(); ServicePlateau.lancer(s.ctx) } }
                else { Bouton("Pause", Modifier.weight(1f), couleur = C.accent, icone = Icones.pause) { s.portee.launch { s.regie.pause() } }; if (a == null && (!r.suspendu || r.phase in listOf(Phase.RENAISSANCE, Phase.PILOTES, Phase.SUITE))) Bouton("Continuer de travailler", Modifier.weight(1.5f), plein = false) { ServicePlateau.lancer(s.ctx, "maintenant") } } }
            PanneauRefonte(video)
            if (!r.suspendu) vs.filter { it.etape == Etape.A_POSTER }.forEach { v -> Spacer(Modifier.height(14.dp)); Panneau(Modifier.clickable { video(v.id) }) { Ligne("À toi de jouer", T.gras, C.accent2); Ligne(v.titre, T.sousTitre); Ligne("Elle est prête. Poste-la depuis l'app YouTube, je m'occupe du reste.", couleur = C.discret); Spacer(Modifier.height(10.dp)); Bouton("Voir comment") { video(v.id) } } }
            prochaine?.let { v -> Spacer(Modifier.height(14.dp)); Panneau(Modifier.clickable { video(v.id) }) { Ligne("Sort ${Temps.court(v.publierLe ?: 0)}", T.gras, C.accent2); Ligne(v.titre, T.sousTitre); Spacer(Modifier.height(10.dp)); Bouton("Annuler la sortie", plein = false) { portee.launch { s.regie.annuler(v.id) } } } }
            Spacer(Modifier.height(18.dp)); Choix("Son journal", listOf(false to "Coulisses", true to "Décisions"), decisions) { decisions = it }
        } }
        if (decisions) { if (ds.isEmpty()) item { Box(Modifier.padding(horizontal = 18.dp)) { Vide("Aucune décision", "Plusieurs fois par jour, elle choisit librement : publier, ouvrir la salle d'écriture, continuer, jeter, écrire un post, ou ne rien faire.") } }
            items(ds, { it.jour }) { d -> Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) { Column(Modifier.width(74.dp)) { val j = java.time.LocalDate.parse(d.jour.take(10)); Ligne(j.format(java.time.format.DateTimeFormatter.ofPattern("EEE d", java.util.Locale.FRANCE)), T.gras, C.accent2); Ligne(j.format(java.time.format.DateTimeFormatter.ofPattern("MMM", java.util.Locale.FRANCE)) + Temps.date(d.ts).format(java.time.format.DateTimeFormatter.ofPattern(", H:mm")), T.petit, C.discret) }
                Column(Modifier.weight(1f)) { Ligne(d.choix.replaceFirstChar { it.uppercase() } + (vs.find { it.id == d.videoId }?.let { " « ${it.titre} »" } ?: ""), T.gras); Ligne(d.raison, couleur = C.discret) } } }
        } else { if (pensees.isEmpty()) item { Box(Modifier.padding(horizontal = 18.dp)) { Vide("Silence sur le plateau", "Ce qu'elle fait et raconte s'écrit ici dès qu'elle se met au travail.") } }
            var jour = ""
            pensees.forEach { p -> val j = Temps.jour(p.ts); if (j != jour) { jour = j; item("j$j") { Ligne(java.time.LocalDate.parse(j).format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.FRANCE)), T.sousTitre, modifier = Modifier.padding(horizontal = 18.dp).padding(top = 14.dp, bottom = 4.dp)) } }
                item(p.id) { Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 5.dp)) { Ligne(Temps.date(p.ts).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")), T.petit, C.discret, Modifier.width(48.dp).padding(top = 3.dp))
                    if (p.genre == "pensee") Ligne(p.texte, T.corps, modifier = Modifier.weight(1f)) else Row(Modifier.weight(1f)) { Box(Modifier.padding(top = 8.dp, end = 9.dp).size(8.dp).background(C.accent, RoundedCornerShape(2.dp))); Ligne(p.texte, T.petit.copy(fontSize = 15.sp), C.discret) } } } }
        }
    }
    // Le texte ne passe jamais sous l'heure et les icônes du téléphone.
    if (glisse) Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(if (enHaut) C.accent2 else C.fond))
    }
}

/** Le plateau : le personnage pense tout haut, dans ses couleurs. */
@Composable
fun Scene(a: Activite?, p: Pensee?, reglages: (() -> Unit)?) {
    DisposableEffect(Unit) { haut.value = true; onDispose { haut.value = false } }
    val r = etat(); val c = C.sur(C.accent2); val au = a != null; val recente = p != null && System.currentTimeMillis() - p.ts < 6 * 3_600_000L
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)).background(C.accent2).statusBarsPadding().padding(start = 18.dp, end = 18.dp, top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Ligne(r.identite?.nom?.ifEmpty { null } ?: "Le Plateau", T.titre, c, max = 1) }
            if (r.cerveauDemo || r.mode == ModeYoutube.SIMULATION) Ligne(if (r.cerveauDemo) "Démo" else "Simulation", T.petit, C.sur(C.accent), Modifier.background(C.accent, RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 4.dp))
            reglages?.let { IconButton(it) { Icon(Icones.reglages, "Réglages", tint = c) } } ?: Spacer(Modifier.height(48.dp)) }
        val dit = when { r.pause -> "En pause. Rien ne part, rien ne sort."; r.suspendu && !au && !recente -> if (r.phase == Phase.ATTENTE) "Je peux tout recommencer. Il me manque juste le départ." else if (r.phase == Phase.AVIS) "J'attends ta lettre." else "Je reprends bientôt."; au && recente -> p!!.texte; au -> "Je m'installe…"; recente -> p!!.texte; else -> "Je me repose. Prochaine visite cette nuit, ou quand tu veux." }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().background(C.surface, RoundedCornerShape(22.dp, 22.dp, 22.dp, 4.dp)).padding(18.dp).animateContentSize().semantics { liveRegion = LiveRegionMode.Polite }) { AnimatedContent(dit, transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(150)) }, label = "dit") { Ligne(it, T.parole, C.texte, max = 9) } }
        Row(verticalAlignment = Alignment.Bottom) { Personnage(if (r.pause) "neutre" else if (au) "pensif" else "content", 158.dp, au && !r.pause, Modifier.padding(top = 6.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp, bottom = 26.dp)) { if (a != null) { Ligne(a.titre, T.gras, c); if (a.detail.isNotEmpty()) Ligne(a.detail, T.petit, c.copy(alpha = .85f), max = 2); a.avance?.let { Spacer(Modifier.height(10.dp)); Jauge(it, couleur = C.accent, piste = c.copy(alpha = .25f)); Ligne("${(it * 100).toInt()} %", T.petit, c) } } } }
    }
}

@Composable
private fun Etats(r: Etat) {
    val t = System.currentTimeMillis(); val s = S
    @Composable fun avis(x: String, bouton: String? = null, clic: () -> Unit = {}) { Spacer(Modifier.height(12.dp)); Panneau(fond = C.doux) { Ligne(x); bouton?.let { Spacer(Modifier.height(10.dp)); Bouton(it, clic = clic) } } }
    if (r.alerteDepense) avis("Tout est arrêté : Claude Code allait utiliser des crédits payants. Désactive l'usage supplémentaire dans ton compte Claude, puis relance.", "C'est désactivé, relancer") { s.reglages.changer { it.copy(alerteDepense = false) } }
    if (r.limiteJusqua > t) avis("Limite du forfait atteinte. Je reprends ${Temps.court(r.limiteJusqua)}.")
    if (r.quotaEpuiseJusqua > t) avis("Quota YouTube épuisé jusqu'à ${Temps.court(r.quotaEpuiseJusqua)}.") else if (r.youtubeErreur.isNotEmpty()) avis("YouTube : ${r.youtubeErreur}")
    if (r.echecsCerveau >= 2) avis("Je n'arrive pas à joindre Claude Code. Vérifie l'installation dans les réglages.")
    App.instance.erreurServeur?.let { avis(it) }
}

@Composable
private fun Videos(ouvrir: (String) -> Unit) { val s = S; val vs by remember { s.base.fluxVideos() }.collectAsStateWithLifecycle(emptyList())
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(18.dp, 0.dp, 18.dp, 24.dp)) { item { EnTete("Vidéos") }
        if (vs.isEmpty()) item { Vide("Encore rien en chantier", "Ses projets apparaîtront ici, de l'idée à la sortie.") }
        items(vs, { it.id }) { v -> Row(Modifier.fillMaxWidth().clickable { ouvrir(v.id) }.padding(vertical = 10.dp)) { Vignette(v, Modifier.width(132.dp)); Column(Modifier.padding(start = 14.dp).weight(1f)) { Ligne(v.titre, T.gras, max = 3); Ligne(quand(v), T.petit, C.discret); if (v.etape.enFabrication) { Spacer(Modifier.height(8.dp)); Jauge(avance(v)) } } } } } }
private fun avance(v: Video) = when (v.etape) { Etape.IDEE -> .02f; Etape.TOURNAGE -> .08f; Etape.DERUSHAGE -> .13f; Etape.MONTAGE -> .16f; Etape.SCRIPT -> .2f; Etape.SCENES -> .4f; Etape.APERCU -> .6f; Etape.FINITION -> .75f; Etape.RENDU -> .85f; else -> 1f }
private fun quand(v: Video) = when (v.etape) { Etape.PROGRAMMEE -> "Sort ${Temps.court(v.publierLe ?: 0)}"; Etape.PUBLIEE -> "Sortie ${Temps.court(v.publieeLe ?: 0)}"; else -> v.etape.libelle } + (v.erreur?.let { ", $it" } ?: "")
@Composable
private fun Vignette(v: Video, modifier: Modifier) { val i = image(v.miniature ?: v.apercu, v.majLe, 2); Box(modifier.aspectRatio(16f / 9).clip(RoundedCornerShape(12.dp)).background(C.doux), Alignment.Center) { if (i != null) Image(i, null, Modifier.fillMaxSize(), contentScale = if (v.miniature == null || v.format == "9:16") ContentScale.Fit else ContentScale.Crop) else Icon(Icones.video, null, tint = C.discret) } }

@Composable
private fun UneVideo(id: String, fermer: () -> Unit) { val s = S; val r = etat(); val ctx = LocalContext.current; val vs by remember { s.base.fluxVideos() }.collectAsStateWithLifecycle(null); val v = (vs ?: return).find { it.id == id } ?: return fermer(); val scenes by remember(id) { s.base.fluxScenes(id) }.collectAsStateWithLifecycle(emptyList())
    LazyColumn(Modifier.fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(18.dp, 0.dp, 18.dp, 30.dp)) {
        item { IconButton(fermer, Modifier.offset(x = (-12).dp)) { Icon(Icones.retour, "Retour") } }
        item { val f = v.fichier?.let(::File)?.takeIf { it.exists() }; if (f != null) Lecteur(f, v.format == "9:16") else Vignette(v, Modifier.fillMaxWidth()) }
        item { EnTete(v.titre); Ligne(quand(v), T.gras, C.accent2); Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (v.etape == Etape.A_POSTER && v.fichier != null) APoster(v)
                if (r.mode != ModeYoutube.SIMULATION && v.etape == Etape.PRIVEE) RendrePublique(v)
                if (r.mode != ModeYoutube.SIMULATION && v.fichier != null && (v.etape == Etape.PRETE || v.etape == Etape.GARDEE)) BoutonEnLigne(v, "Je l'ai déjà mise en ligne")
                if (v.etape in listOf(Etape.PROGRAMMEE, Etape.ENVOI, Etape.A_POSTER, Etape.SUSPENDUE)) Bouton("Annuler la sortie", couleur = C.accent) { s.portee.launch { s.regie.annuler(v.id) } }
                if (v.etape == Etape.PRIVEE && !v.pilote && !r.suspendu && r.mode != ModeYoutube.PRIVE && !r.pause) Bouton("Programmer la sortie") { s.portee.launch { s.regie.publierQuandMeme(v.id) } }
                v.youtubeId?.takeIf { !it.startsWith("sim") && v.etape != Etape.PRIVEE }?.let { y -> Bouton("Ouvrir dans YouTube Studio", plein = false) { ctx.ouvrir("https://studio.youtube.com/video/$y/edit") } }
                v.fichier?.let { f -> Bouton("Enregistrer dans la galerie", plein = false) { s.portee.launch(Dispatchers.IO) { val ok = Partage.galerie(ctx, File(f), v.id + ".mp4", "video/mp4") != null; withContext(Dispatchers.Main) { android.widget.Toast.makeText(ctx, if (ok) "Enregistrée dans Films/Le Plateau" else "Enregistrement impossible", android.widget.Toast.LENGTH_SHORT).show() } } } } } }
        if (v.fichier != null && v.etape != Etape.A_POSTER) item { val f = remember(v) { s.outillage.fiche(v.copy(pilote = false), "") }; Spacer(Modifier.height(10.dp)); Bouton("Copier le titre", plein = false) { ctx.copier("Titre", f.titre) }; Spacer(Modifier.height(10.dp)); Bouton("Copier la description", plein = false) { ctx.copier("Description", f.description) } }
        if (v.enjeu.isNotEmpty() || v.promesse.isNotEmpty()) item { EnTete("L'enjeu"); Ligne(v.enjeu.ifEmpty { v.promesse }); if (v.formule.isNotEmpty()) Ligne("Format : ${v.formule}", T.petit, C.discret); if (v.consequence.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Ligne("Ce que ça a changé : ${v.consequence}") } }
        s.tournage.compris(v.id)?.let { c -> item { EnTete("Ce qu'un inconnu en a compris"); Ligne(if (c.reussi) "Il a suivi l'histoire." else "Il n'a pas suivi : elle doit la remonter.", T.gras, if (c.reussi) C.texte else C.accent2); Ligne(c.recits.first()) } }
        item { Rushes(v.id) }
        if (scenes.isNotEmpty()) { item { EnTete("Scènes") }; items(scenes, { it.numero }) { x -> Row(Modifier.padding(vertical = 8.dp)) { Ligne("${x.numero}", T.sousTitre, if (x.code.isBlank()) C.discret else C.accent, Modifier.width(34.dp)); Column { Ligne(x.titre, T.gras); Ligne(x.intention, T.petit, C.discret, max = 3); x.probleme?.let { Ligne(it, T.petit, C.accent2, max = 3) } } } } }
        if (v.description.isNotEmpty()) item { EnTete("Description"); Ligne(v.description) }
    } }

@Composable
private fun APoster(v: Video) { val s = S; val f = s.outillage.fiche(v, "")
    Panneau { if (s.reglages.v.suspendu) Ligne("Refonte en cours : ne poste pas cette vidéo. Si elle est déjà en ligne, dis-le-moi.", T.gras) else { Ligne("Poste-la en deux gestes", T.sousTitre); Ligne("1. Touche le titre pour le copier, puis envoie la vidéo vers YouTube et colle-le tel quel. La description est copiée au moment de l'envoi."); Commande(f.titre); BoutonEnvoyer(v, f.description)
        Ligne("Dans YouTube, indique « contenu modifié ou généré : oui » et « non conçue pour les enfants ».", T.petit, C.discret, Modifier.padding(vertical = 10.dp)); Ligne("Elle est déjà sur ta chaîne en privé ? Passe-la plutôt en « Publique » dans YouTube Studio, sans la renvoyer.", T.petit, C.discret, Modifier.padding(bottom = 10.dp)) }; Ligne(if (s.reglages.v.suspendu) "" else "2. Une fois en ligne, dis-le-moi : j'ajoute la miniature et les sous-titres, et je lirai les commentaires."); Spacer(Modifier.height(10.dp)); BoutonEnLigne(v) } }

/** Une vidéo envoyée en privé : c'est l'humain qui peut la rendre publique, puis il le dit. */
@Composable
private fun RendrePublique(v: Video) { val s = S; val ctx = LocalContext.current; val f = remember(v) { s.outillage.fiche(v.copy(pilote = false), "") }; var verrouillee by rememberSaveable(v.id) { mutableStateOf(false) }
    Panneau { Ligne("La rendre publique", T.sousTitre); if (s.reglages.v.suspendu) Ligne("Elle choisira ce qui sort après ton avis. Si tu l'as déjà mise en ligne, dis-le-moi ici.", T.petit, C.discret); Spacer(Modifier.height(6.dp))
        v.youtubeId?.let { y -> Ligne("1. Ouvre-la dans YouTube Studio et passe la visibilité sur « Publique »." + if (v.pilote) " Enlève aussi « [Pilote] » du titre." else ""); Spacer(Modifier.height(10.dp)); Bouton("Ouvrir dans YouTube Studio", Modifier.fillMaxWidth()) { ctx.ouvrir("https://studio.youtube.com/video/$y/edit") } }
        Spacer(Modifier.height(12.dp)); Ligne("2. Une fois publique, dis-le-moi : je suivrai ses chiffres et ses commentaires."); Spacer(Modifier.height(10.dp)); BoutonEnLigne(v)
        if (v.fichier != null) { Spacer(Modifier.height(10.dp)); if (!verrouillee) Bouton("YouTube refuse de la rendre publique", Modifier.fillMaxWidth(), plein = false) { verrouillee = true }
            else { Ligne("YouTube verrouille parfois en privé les vidéos envoyées par une app. Dans ce cas, poste-la toi-même : touche le titre pour le copier, envoie la vidéo, puis touche « C'est en ligne ». Tu pourras supprimer la copie privée."); Commande(f.titre); BoutonEnvoyer(v, f.description); Ligne("Dans YouTube, indique « contenu modifié ou généré : oui » et « non conçue pour les enfants ».", T.petit, C.discret, Modifier.padding(top = 10.dp)) } } } }
@Composable
private fun BoutonEnvoyer(v: Video, description: String) { val ctx = LocalContext.current; val portee = rememberCoroutineScope(); var part by remember { mutableStateOf(false) }; Bouton(if (part) "Je prépare la vidéo…" else "Envoyer vers YouTube", Modifier.fillMaxWidth(), actif = !part) { part = true; portee.launch { try { ctx.partagerVideo(v, description) } finally { part = false } } } }
@Composable
private fun BoutonEnLigne(v: Video, nom: String = "C'est en ligne") { val s = S; val portee = rememberCoroutineScope(); var m by remember { mutableStateOf<String?>(null) }; var occupe by remember { mutableStateOf(false) }
    Column { Bouton(if (occupe) "Je la cherche…" else nom, Modifier.fillMaxWidth(), plein = false, actif = !occupe) { occupe = true; portee.launch { m = withContext(Dispatchers.Default) { s.publieur.posteeALaMain(v.id) }; occupe = false } }; m?.let { Ligne(it, T.petit, modifier = Modifier.padding(top = 8.dp)) } } }

@Composable
fun Lecteur(f: File, vertical: Boolean = false) { val ctx = LocalContext.current; val p = remember(f.path, f.lastModified()) { ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(f))); prepare() } }; DisposableEffect(p) { onDispose { p.release() } }
    AndroidView({ PlayerView(it).apply { setShowNextButton(false); setShowPreviousButton(false) } }, Modifier.fillMaxWidth().aspectRatio(if (vertical) 9f / 12 else 16f / 9).clip(RoundedCornerShape(16.dp)), update = { it.player = p }) }

@Composable
private fun Actualiser() { val s = S; val portee = rememberCoroutineScope(); var m by remember { mutableStateOf<String?>(null) }; var occupe by remember { mutableStateOf(false) }
    Bouton(if (occupe) "Je regarde…" else "Actualiser", plein = false, actif = !occupe) { occupe = true; portee.launch { m = withContext(Dispatchers.Default) { s.regie.actualiser() }; occupe = false } }
    m?.let { Ligne(it, T.petit, C.discret, Modifier.padding(top = 8.dp)) }; Spacer(Modifier.height(14.dp)) }

@Composable
private fun Communaute() { var quoi by rememberSaveable { mutableIntStateOf(0) }; val s = S; val r = etat(); val ctx = LocalContext.current; val portee = rememberCoroutineScope(); val cs by remember { s.base.fluxCommentaires() }.collectAsStateWithLifecycle(emptyList()); val vs by remember { s.base.fluxVideos() }.collectAsStateWithLifecycle(emptyList()); val idees by remember { s.base.fluxIdees() }.collectAsStateWithLifecycle(emptyList()); val posts by remember { s.base.fluxPosts() }.collectAsStateWithLifecycle(emptyList()); var erreur by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(18.dp, 0.dp, 18.dp, 24.dp)) { item { EnTete("Communauté"); Choix("Voir", listOf(0 to "Commentaires", 1 to "Boîte aux lettres", 2 to "Votes et défis"), quoi) { quoi = it }; Spacer(Modifier.height(10.dp)); when (quoi) { 1 -> Lettres(); 2 -> Votes(); else -> { Actualiser(); erreur?.let { Ligne(it, couleur = C.accent2) } } } }
        if (quoi != 0) return@LazyColumn
        items(posts.filter { it.etat == "pret" }, { "p${it.id}" }) { p -> Panneau(Modifier.padding(bottom = 12.dp), C.doux) { Ligne("Un post t'attend", T.gras, C.accent2); Ligne(p.texte); image(p.image, null, 2)?.let { Spacer(Modifier.height(8.dp)); Image(it, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))) }; Spacer(Modifier.height(10.dp)); Bouton("Copier et ouvrir YouTube", icone = Icones.copier) { portee.launch { (ctx as MainActivity).publierPost(p.id) } } } }
        if (cs.isEmpty()) item { Vide("Personne n'a encore écrit", "Les commentaires et ses réponses arriveront ici. Tu pourras supprimer une réponse d'un geste.") }
        items(cs, { it.id }) { c -> Column(Modifier.padding(vertical = 10.dp)) { Row { Ligne(c.auteur, T.gras, modifier = Modifier.weight(1f)); Ligne(Temps.court(c.publieLe).substringBefore(" à"), T.petit, C.discret) }; vs.find { it.youtubeId == c.videoYt }?.let { Ligne(it.titre, T.petit, C.discret, max = 1) }; Ligne(c.texte)
            when (c.etat) { "repondu", "envoi" -> Panneau(Modifier.padding(top = 8.dp, start = 22.dp)) { Ligne(c.reponse.orEmpty()); if (c.reponseId != null) Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { portee.launch { erreur = try { s.youtube.supprimer(c.reponseId); s.base.mettre(c.copy(etat = "supprime")); null } catch (e: ErreurYoutube) { "Suppression impossible : ${e.message}" } } }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Ligne("Supprimer cette réponse", T.gras, C.accent2) } else Ligne("Envoi non confirmé par YouTube", T.petit, C.discret) }
                "supprime" -> Ligne("Réponse supprimée", T.petit, C.discret); "masque" -> Ligne("Masqué : ${c.note.orEmpty()}", T.petit, C.discret); "ignore" -> Ligne("Laissé sans réponse" + (c.note?.let { " : $it" } ?: ""), T.petit, C.discret); else -> Ligne("À lire", T.petit, C.accent2) } }; HorizontalDivider(color = C.doux) }
        if (idees.isNotEmpty()) { item { EnTete("Idées glanées") }; items(idees.take(40), { "i${it.id}" }) { Ligne(it.texte, modifier = Modifier.padding(vertical = 6.dp)) } }
    } }

@Composable
private fun Carnet() { var quoi by rememberSaveable { mutableIntStateOf(0) }; val s = S; val ps by remember { s.base.fluxPages() }.collectAsStateWithLifecycle(emptyList()); var nom by rememberSaveable { mutableStateOf<String?>(null) }; val p = ps.find { it.nom == nom } ?: ps.firstOrNull()
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(18.dp, 0.dp, 18.dp, 24.dp)) { item { EnTete("Son carnet"); Choix("Voir", listOf(0 to "Pages", 1 to "Ses idées", 2 to "Sa voix"), quoi) { quoi = it }; Spacer(Modifier.height(6.dp)); if (quoi == 1) Pitchs() else if (quoi == 2) EssaisVoix() }
        if (quoi != 0) return@LazyColumn
        if (p == null) item { Vide("Pages blanches", "Elle y note ses choix, ses leçons, ses blagues et ses promesses.") } else { item { Choix("Pages", ps.map { it.nom to it.nom.replaceFirstChar(Char::uppercase) }, p.nom) { nom = it }; Ligne("Écrit ${Temps.court(p.maj)}", T.petit, C.discret); Spacer(Modifier.height(10.dp)) }; item(p.nom) { Panneau { Markdown(p.contenu) } } } } }

@Composable
fun Markdown(x: String) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { x.lines().filter { it.isNotBlank() }.forEach { l -> val t = l.trim()
    fun riche(s: String) = androidx.compose.ui.text.buildAnnotatedString { s.split("**").forEachIndexed { i, m -> if (i % 2 == 1) { pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)); append(m); pop() } else append(m) } }
    when { t.startsWith("#") -> Text(riche(t.trimStart('#', ' ')), style = T.sousTitre, modifier = Modifier.padding(top = 6.dp)); t.startsWith("- ") || t.startsWith("* ") -> Row { Text("•", Modifier.width(18.dp), color = C.accent2); Text(riche(t.drop(2))) }; else -> Text(riche(t)) } } }

@Composable
private fun Chiffres() { val s = S; val r = etat(); val ms by remember { s.base.fluxMesures() }.collectAsStateWithLifecycle(emptyList()); val vs by remember { s.base.fluxVideos() }.collectAsStateWithLifecycle(emptyList()); val ses by remember { s.base.fluxSessions() }.collectAsStateWithLifecycle(emptyList()); val jour = Temps.jour(System.currentTimeMillis()); val du = ses.filter { it.jour == jour && it.role != "ESSAI" && it.role != "COPIE" }
    val der = ms.groupBy { it.videoId }.mapValues { it.value.maxBy { m -> m.jour } }; val max = der.values.maxOfOrNull { it.vues }?.coerceAtLeast(1) ?: 1; val n = java.text.NumberFormat.getIntegerInstance(java.util.Locale.FRANCE)
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(18.dp, 0.dp, 18.dp, 24.dp)) { item { EnTete("Sa quête"); Actualiser(); Panneau { val a = r.abonnes; val q = r.identite?.personnalite; Ligne(q?.quete ?: "Elle la choisira à sa renaissance.", T.sousTitre); q?.let { Ligne(it.queteMesure, couleur = C.discret) }; Spacer(Modifier.height(10.dp)); Ligne(if (a >= 0) "${n.format(a)} abonné${if (a > 1) "s" else ""} en ce moment" else "Le compteur d'abonnés arrivera après sa première sortie.", T.petit, C.discret) } }
        item { EnTete("Sa part du forfait"); Panneau { Ligne("${du.size} sessions aujourd'hui" + if (r.sansLimite) ", sans limite" else " sur ${r.sessionsMax} au plus", T.gras); if (!r.sansLimite) { Spacer(Modifier.height(6.dp)); Jauge(du.size / r.sessionsMax.toFloat()) }; Spacer(Modifier.height(14.dp)); Ligne("${du.sumOf { it.tours }} tours" + if (r.sansLimite) "" else " sur ${r.toursMax} au plus", T.gras); if (!r.sansLimite) { Spacer(Modifier.height(6.dp)); Jauge(du.sumOf { it.tours } / r.toursMax.toFloat()) }; Spacer(Modifier.height(14.dp))
            Ligne(if (r.cerveauDemo) "La démo n'utilise pas ton forfait." else if (r.utilisation >= 0) "Dernière mesure donnée par Claude : ${(r.utilisation * 100).toInt()} % de la fenêtre ${if ("seven" in r.limiteType) "de la semaine" else "de cinq heures"} (tout ton usage compris)." else "Claude n'a pas encore communiqué l'état de ton forfait.", T.petit, C.discret); if (r.partPartie >= 0) Ligne("Sa dernière partie entre copies a pris environ ${Math.round(r.partPartie * 100)} % de la fenêtre de cinq heures. Plafond : ${r.prisesMax} prises de parole par partie.", T.petit, C.discret) } }
        item { EnTete("Vues par vidéo") }; if (der.isEmpty()) item { Vide("Pas encore de chiffres", "Ils arriveront après sa première sortie, puis toutes les heures environ.") }
        items(der.entries.sortedByDescending { it.value.vues }, { it.key }) { (id, m) -> Column(Modifier.padding(vertical = 10.dp).semantics(true) {}) { Row { Ligne(vs.find { it.id == id }?.titre ?: "Vidéo", T.gras, modifier = Modifier.weight(1f).padding(end = 10.dp), max = 2); Ligne(n.format(m.vues), T.gras) }; Spacer(Modifier.height(6.dp)); Jauge(m.vues / max.toFloat(), couleur = C.accent2); Spacer(Modifier.height(4.dp)); Ligne("${n.format(m.jaimes)} j'aime, ${n.format(m.commentaires)} commentaires" + if (m.retention > 0) ", regardée à ${m.retention.toInt()} %" else "", T.petit, C.discret) } }
        if (ses.isNotEmpty()) { item { EnTete("Dernières sessions") }; items(ses.take(20), { it.id }) { x -> Row(Modifier.padding(vertical = 6.dp)) { Column(Modifier.weight(1f)) { Ligne(runCatching { fr.leplateau.cerveau.Role.valueOf(x.role).libelle }.getOrDefault(x.role)); Ligne(Temps.court(x.debut) + if (x.etat != "fini") ", ${etatSession(x.etat)}" else "", T.petit, C.discret) }; Ligne("${x.tours} tours", T.petit, C.discret) } } }
    } }
private fun etatSession(e: String) = when (e) { "limite" -> "limite du forfait"; "depense" -> "arrêtée, usage payant"; "echec" -> "échec"; "interrompu", "interrompue" -> "interrompue"; "tours" -> "nombre de tours atteint"; else -> e }
