package fr.leplateau.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.leplateau.*
import fr.leplateau.cerveau.Temps
import fr.leplateau.donnees.*
import kotlinx.coroutines.launch
import java.io.File

/** La refonte, vue par l'humain : lancer, regarder, donner son avis. Rien d'autre à faire. */
@Composable
fun PanneauRefonte(video: (String) -> Unit) { val s = S; val r = etat(); if (!r.suspendu) return
    val vs by remember { s.base.fluxVideos() }.collectAsStateWithLifecycle(emptyList()); val pilotes = vs.filter { it.pilote && it.etape != Etape.JETEE }
    Spacer(Modifier.height(14.dp))
    Panneau(fond = C.doux) {
        when (r.phase) {
            Phase.ATTENTE -> { Ligne("Prête à renaître", T.sousTitre); Ligne("Elle va trouver de vrais concepts de divertissement et la bande de personnages qui va avec, puis tout dessiner. Ensuite elle fabrique ses premières vidéos, en privé, et tu lui écris ce que tu en penses."); Spacer(Modifier.height(12.dp)); Bouton("Lancer sa renaissance", Modifier.fillMaxWidth(), couleur = C.accent) { s.regie.lancerRenaissance(); ServicePlateau.lancer(s.ctx) } }
            Phase.RENAISSANCE -> { val m = remember(r) { s.regie.manques() }; Ligne("Elle est en train de renaître", T.sousTitre); Ligne("Tu peux fermer l'app, elle continue seule.", couleur = C.discret); Spacer(Modifier.height(8.dp))
                listOf("Qui elle est" to "qui tu es", "Sa voix" to "ta voix", "Son visage" to "ton personnage", "Sa bande" to "ta bande", "Leur plateau" to "l'endroit").forEach { (l, k) -> val fait = m.none { it.startsWith(k) }; Ligne((if (fait) "Décidé : " else "À décider : ") + l.lowercase(), if (fait) T.gras else T.corps, if (fait) C.texte else C.discret) } }
            Phase.PILOTES -> { Ligne("Elle prépare ses premières vidéos", T.sousTitre); Ligne("Une courte qui présente la chaîne, puis un épisode de chaque concept. Rien n'est public.", couleur = C.discret); Concepts(r.identite); Pilotes(pilotes, video); Refuser() }
            Phase.AVIS -> { Ligne("Ses premières vidéos sont prêtes", T.sousTitre); Ligne("Regarde-les, puis écris-lui. Elle lira ta lettre et choisira elle-même la suite."); Pilotes(pilotes, video); Spacer(Modifier.height(12.dp)); Ecrire("Ce que tu en penses, franchement", "Envoyer et relancer les sorties", videPermis = true) { s.portee.launch { s.regie.donnerAvis(it); ServicePlateau.lancer(s.ctx) } } }
            Phase.SUITE -> { Ligne("Elle lit ta lettre", T.sousTitre); Ligne("Elle choisit les formats qu'elle garde et ce qui sortira.") }
            Phase.FINIE -> { Ligne("Sorties en pause", T.sousTitre) }
        }
    } }
/** Ses concepts et sa bande, dès qu'ils existent : on peut dire non avant qu'elle y passe du temps. */
@Composable
private fun Concepts(id: Identite?) { val fs = id?.personnalite?.formats.orEmpty().filter { it.arrete.isEmpty() }; if (fs.isEmpty()) return
    Spacer(Modifier.height(12.dp)); Ligne("Ses concepts", T.sousTitre); fs.forEach { f -> Spacer(Modifier.height(6.dp)); Ligne(f.nom + if (f.longue) ", vidéo longue" else ", short", T.gras); Ligne(f.principe) }
    if (id!!.bande.isNotEmpty()) { Spacer(Modifier.height(12.dp)); Ligne("Sa bande", T.sousTitre); id.bande.forEach { m -> Spacer(Modifier.height(6.dp)); Ligne(m.nom, T.gras); Ligne(m.caractere) } }; Spacer(Modifier.height(8.dp)) }
@Composable
private fun Refuser() { val s = S; var ouvert by rememberSaveable { mutableStateOf(false) }; Spacer(Modifier.height(12.dp))
    if (!ouvert) Bouton("Ses concepts ne me plaisent pas", Modifier.fillMaxWidth(), plein = false) { ouvert = true }
    else { Ligne("Dis-lui pourquoi. Elle met tout de côté et cherche autre chose, ce qui reprend du forfait.", T.petit, C.discret); Ecrire("Ce qui ne va pas", "Lui faire trouver autre chose") { x -> ouvert = false; s.regie.lancerRenaissance(x); ServicePlateau.lancer(s.ctx) } } }
@Composable
private fun Pilotes(l: List<Video>, ouvrir: (String) -> Unit) = Column { l.forEach { v -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { ouvrir(v.id) }.heightIn(min = 52.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Ligne(v.titre, T.gras, max = 2); Ligne(v.formule + ", " + if (v.fichier != null) "à regarder" else v.etape.libelle.lowercase(), T.petit, C.discret) } } } }

@Composable
fun Ecrire(invite: String, bouton: String, videPermis: Boolean = false, envoyer: (String) -> Unit) { var x by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(x, { x = it.take(4000) }, Modifier.fillMaxWidth(), label = { Text(invite) }, minLines = 3, shape = RoundedCornerShape(14.dp), colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = C.surface, unfocusedContainerColor = C.surface, focusedTextColor = C.texte, unfocusedTextColor = C.texte, focusedBorderColor = C.accent2, focusedLabelColor = C.accent2, unfocusedLabelColor = C.discret, cursorColor = C.accent2))
    Spacer(Modifier.height(10.dp)); Bouton(bouton, Modifier.fillMaxWidth(), actif = videPermis || x.isNotBlank()) { val y = x; x = ""; envoyer(y) } }

/** La boîte aux lettres : des avis, pas des ordres. */
@Composable
fun Lettres() { val s = S; val l by remember { s.base.fluxLettres() }.collectAsStateWithLifecycle(emptyList()); val nom = etat().identite?.nom?.ifEmpty { null } ?: "Elle"
    Column { Ligne("Elle lit tes lettres quand elle se réveille. Ce sont des avis : elle peut répondre, refuser ou ignorer. Seuls Pause, Annuler et les autorisations l'obligent.", T.petit, C.discret); Spacer(Modifier.height(10.dp))
        Ecrire("Lui écrire", "Glisser la lettre") { s.portee.launch { s.regie.ecrireLettre(it) } }; Spacer(Modifier.height(16.dp))
        l.forEach { x -> val moi = x.de == "humain"; Panneau(Modifier.padding(bottom = 10.dp, start = if (moi) 32.dp else 0.dp, end = if (moi) 0.dp else 32.dp), if (moi) C.surface else C.doux) { Ligne((if (moi) "Toi" else nom) + ", " + Temps.court(x.ts), T.petit, C.discret); Ligne(x.texte); if (moi) Ligne(when (x.etat) { "nouvelle" -> "Pas encore lue"; "ignoree" -> "Lue, et ignorée"; "repondue" -> "Lue"; else -> "Lue, sans réponse pour l'instant" }, T.petit, C.accent2) } } } }

@Composable
fun Votes() { val s = S; val qs by remember { s.base.fluxQuestions() }.collectAsStateWithLifecycle(emptyList()); val arcs by remember { s.base.fluxArcs() }.collectAsStateWithLifecycle(emptyList())
    Column { if (qs.isEmpty() && arcs.isEmpty()) Vide("Rien en cours", "Ses questions au public, ses votes et ses défis de plusieurs jours apparaîtront ici.")
        qs.filter { it.etat != "annulee" }.forEach { q -> Panneau(Modifier.padding(bottom = 10.dp)) { Ligne(q.texte, T.gras); Ligne(s.tournage.resume(q).substringAfter("» : "), T.petit, C.discret) } }
        arcs.forEach { a -> Panneau(Modifier.padding(bottom = 10.dp), C.doux) { Ligne(a.titre + if (a.fini) " (fini)" else "", T.gras); Ligne(a.enjeu); Ligne(a.etat, T.petit, C.discret) } } } }

/** Ses essais de voix, écoutables : elle, elle ne peut que lire leurs mesures. */
@Composable
fun EssaisVoix() { val s = S; val r = etat(); val l = remember(r.voixChoisieLe) { s.tournage.essais() }; var joue by remember { mutableStateOf<android.media.MediaPlayer?>(null) }; DisposableEffect(Unit) { onDispose { joue?.release() } }
    Column { Ligne("Elle ne peut pas entendre : elle a choisi sur des mesures. Toi, tu peux écouter.", T.petit, C.discret); Spacer(Modifier.height(10.dp)); if (l.isEmpty()) Vide("Pas encore d'essais", "Elle en fera au moins huit pendant sa renaissance.")
        l.forEach { e -> val choisie = r.identite?.voix == e.voix && r.voixChoisieLe > 0; Panneau(Modifier.padding(bottom = 10.dp), if (choisie) C.doux else C.surface) { Ligne("Essai ${e.numero}" + if (choisie) ", sa voix" else "", T.gras); Ligne(e.description, T.petit, C.discret); Spacer(Modifier.height(8.dp)); Bouton("Écouter", plein = false) { joue?.release(); joue = runCatching { android.media.MediaPlayer().apply { setDataSource(File(s.dossier, "identite/essais/${e.numero}.wav").path); prepare(); start() } }.getOrNull() } } } } }

/** Ses idées et leur sort, brutes. */
@Composable
fun Pitchs() { val s = S; val l by remember { s.base.fluxPitchs() }.collectAsStateWithLifecycle(emptyList())
    Column { if (l.isEmpty()) Vide("La table est vide", "Avant chaque tournage elle pose vingt idées ici. Presque toutes sont éliminées.")
        l.forEach { p -> Column(Modifier.padding(vertical = 8.dp)) { Ligne(p.titre, T.gras); Ligne(p.verdict.replaceFirstChar(Char::uppercase), T.petit, if (p.verdict == "tourné" || p.verdict == "cliqué") C.accent2 else C.discret) } } } }

/** Le journal brut du tournage. */
@Composable
fun Rushes(id: String) { val s = S; val l by remember(id) { s.base.fluxRushes(id) }.collectAsStateWithLifecycle(emptyList()); var ouvert by rememberSaveable { mutableStateOf(false) }; val vus = l.filter { it.genre != "etat_jeu" }; if (vus.isEmpty()) return
    EnTete("Rushes"); Bouton(if (ouvert) "Refermer" else "Lire les ${vus.size} rushes bruts", plein = false) { ouvert = !ouvert }
    if (ouvert) vus.take(400).forEach { x -> Row(Modifier.padding(vertical = 5.dp)) { Ligne(Temps.date(x.ts).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")), T.petit, C.discret, Modifier.width(66.dp)); Column(Modifier.weight(1f)) { Ligne(x.qui + when (x.genre) { "pensee", "confidence" -> ", face caméra"; "vote" -> ", vote"; "aparte" -> ", en tête-à-tête"; else -> "" }, T.petit, C.accent2); Ligne(x.texte) } } } }
