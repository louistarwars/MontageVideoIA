package fr.leplateau.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.*
import fr.leplateau.*
import fr.leplateau.cerveau.PontTermux
import fr.leplateau.donnees.*
import fr.leplateau.youtube.ErreurYoutube
import kotlinx.coroutines.*
import java.io.File

fun empreinte(c: Context): String = runCatching { val i = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_SIGNING_CERTIFICATES); java.security.MessageDigest.getInstance("SHA-1").digest(i.signingInfo!!.apkContentsSigners[0].toByteArray()).joinToString(":") { "%02X".format(it) } }.getOrDefault("indisponible")

/** Se recalcule à chaque retour dans l'app : l'humain fait des allers-retours vers Termux et les réglages. */
@Composable private fun retours(): Int { var n by remember { mutableIntStateOf(0) }; LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { n++ }; return n }

@Composable
fun Commande(c: String) { val ctx = LocalContext.current; Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(12.dp)).background(C.texte).clickable(role = Role.Button, onClickLabel = "Copier") { ctx.copier("Commande", c); if (Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(ctx, "Copié", android.widget.Toast.LENGTH_SHORT).show() }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(c, Modifier.weight(1f), C.fond, style = T.petit.copy(fontFamily = FontFamily.Monospace)); Icon(Icones.copier, "Copier", tint = C.fond) } }

@Composable
fun Installation(fermer: (() -> Unit)? = null) {
    val s = S; val r = etat(); val portee = rememberCoroutineScope(); var guide by rememberSaveable { mutableStateOf(fermer != null) }
    if (!guide) return Accueil({ guide = true }) { portee.launch { withContext(Dispatchers.Default) { s.recommencer(demo = true) }; s.reglages.changer { it.copy(installationFinie = true) }; ServicePlateau.lancer(s.ctx, "naissance") } }
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        fermer?.let { IconButton(it, Modifier.offset(x = (-12).dp)) { Icon(Icones.retour, "Retour") } }
        Ligne("Installation", T.affiche, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp).semantics { heading() }); Ligne("À faire une fois, avec le téléphone branché et en Wi-Fi. Chaque étape a son test : vert, c'est bon.", couleur = C.discret); Spacer(Modifier.height(18.dp))
        Etapes(r)
        if (fermer == null) { Spacer(Modifier.height(20.dp)); val pret = r.essaiMcpLe > 0
            Bouton(if (pret) "Passer à la naissance" else "La liaison avec Claude n'est pas encore prête", Modifier.fillMaxWidth(), actif = pret) { portee.launch { if (r.cerveauDemo) s.recommencer(false); s.reglages.changer { it.copy(installationFinie = true) } } } }
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun Accueil(installer: () -> Unit, demo: () -> Unit) = Column(Modifier.fillMaxSize().background(C.accent2).systemBarsPadding().padding(24.dp)) { val c = C.sur(C.accent2); DisposableEffect(Unit) { haut.value = true; accueil.value = true; onDispose { haut.value = false; accueil.value = false } }
    Spacer(Modifier.weight(1f)); Personnage("content", 170.dp, true); Spacer(Modifier.height(26.dp))
    Ligne("Une IA va tenir sa propre chaîne YouTube, ici, dans ton téléphone.", T.affiche, c); Spacer(Modifier.height(14.dp)); Ligne("Elle choisit son nom, son visage et ses idées. Toi, tu regardes, et tu gardes la main sur le bouton pause.", T.parole, c); Spacer(Modifier.weight(1f))
    Bouton("Installer pour de vrai", Modifier.fillMaxWidth(), couleur = C.accent, clic = installer); Spacer(Modifier.height(10.dp)); Box(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(14.dp)).border(1.5.dp, c.copy(alpha = .6f), RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = demo), Alignment.Center) { Ligne("Voir une démonstration", T.gras, c) } }

@Composable
private fun Etape(n: Int, titre: String, etat: String?, ok: Boolean, ouverte: Boolean, basculer: () -> Unit, contenu: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(18.dp)).background(C.surface)) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = basculer).semantics { stateDescription = if (ok) "réussi" else "à faire" }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        val vert = androidx.compose.ui.graphics.Color(0xFF1E7D45); Box(Modifier.size(34.dp).clip(CircleShape).background(if (ok) vert else C.doux), Alignment.Center) { if (ok) Icon(Icones.coche, null, Modifier.size(20.dp), androidx.compose.ui.graphics.Color.White) else Ligne("$n", T.gras, C.texte) }
        Column(Modifier.padding(start = 14.dp).weight(1f)) { Ligne(titre, T.gras); etat?.let { Ligne(it, T.petit, if (ok) C.discret else androidx.compose.ui.graphics.Color(0xFFB3261E)) } } }
    if (ouverte) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), content = contenu) }

@SuppressLint("BatteryLife")
@Composable
private fun Etapes(r: Etat) {
    val s = S; val ctx = LocalContext.current; val n = retours(); val portee = rememberCoroutineScope(); var ouverte by rememberSaveable { mutableIntStateOf(-1) }; var local by remember { mutableIntStateOf(0) }; var message by remember { mutableStateOf<String?>(null) }; var attente by remember { mutableStateOf(false) }
    val demander = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { local++ }
    val notif = remember(n, local) { Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }; val batterie = remember(n, local) { ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }
    val termux = remember(n) { s.termux.installe() }; val permis = remember(n, local) { s.termux.autorise() }; val d = r.diag; val relie = d["appairage"] == "oui"; val u = d["ubuntu"] == "oui"; val cl = d["claude"] == "oui"; val co = d["methode"] in setOf("claude.ai", "oauth_token") && d["cle"] != "oui"
    val a by s.regie.activite.collectAsStateWithLifecycle(); val code = remember(n, relie) { s.sessions.codeAppairage() }
    fun tester() { if (attente) return; val avant = r.diagLe; attente = true; message = null; portee.launch { message = try { s.termux.commande("diag"); if (withTimeoutOrNull(60_000) { while (s.reglages.v.diagLe <= avant) delay(300); true } == null) "Termux n'a pas répondu. Ouvre-le une fois, puis réessaie." else null } catch (e: Exception) { e.message }; attente = false } }
    @Composable fun Test() { Spacer(Modifier.height(8.dp)); Bouton(if (attente) "Je vérifie…" else "Tester", actif = !attente && termux != null) { tester() }; message?.let { Ligne(it, T.petit, modifier = Modifier.padding(top = 8.dp)) } }
    @Composable fun Termux() = Bouton("Ouvrir Termux", plein = false) { ctx.packageManager.getLaunchIntentForPackage("com.termux")?.let(ctx::startActivity) }
    val oks = listOf(notif && batterie, termux != null, relie && permis, u, cl, co, r.mesures["enfants"] == "ok" || Build.VERSION.SDK_INT < 31, r.essaiMcpLe > 0, r.mesures["voix"] == "ok" && (r.mesures["controleA"] == "ok" || r.mesures["controleB"] == "ok"), r.connexionYoutube, r.accords.publier != null)
    val courante = if (ouverte >= 0) ouverte else oks.indexOf(false).coerceAtLeast(0)
    @Composable fun E(i: Int, t: String, e: String?, c: @Composable ColumnScope.() -> Unit) = Etape(i + 1, t, e, oks[i], courante == i, { ouverte = if (courante == i) 99 else i }, c)

    E(0, "Notifications et batterie", if (oks[0]) null else "Sans ça, Android l'endort") { Ligne("Elle a besoin de te prévenir avant chaque sortie, et de travailler la nuit."); Spacer(Modifier.height(10.dp)); if (!notif && Build.VERSION.SDK_INT >= 33) Bouton("Autoriser les notifications") { demander.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }; Spacer(Modifier.height(8.dp))
        if (!batterie) Bouton("Retirer la limite de batterie") { runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))) } }; Ligne("Sur Samsung, Xiaomi, Oppo et quelques autres, retire aussi Le Plateau et Termux de la liste des « apps en veille ».", T.petit, C.discret, Modifier.padding(top = 10.dp)) }
    E(1, "Installer Termux", termux?.let { "Version $it" } ?: "Pas trouvé") { Ligne("Un terminal libre et gratuit, dans lequel tournera Claude Code. Prends la version de F-Droid : télécharge l'APK en bas de la page et ouvre-le."); Spacer(Modifier.height(10.dp)); Bouton("Ouvrir la page F-Droid") { ctx.ouvrir("https://f-droid.org/packages/com.termux/") }; Ligne("Puis ouvre Termux une fois et attends la fin de sa préparation. Retire-lui aussi la limite de batterie.", modifier = Modifier.padding(vertical = 10.dp)); if (termux != null) Bouton("Réglages de Termux", plein = false) { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:com.termux"))) } }
    E(2, "Relier Termux à l'app", when { !relie -> "Pas encore relié"; !permis -> "Autorisation à donner"; else -> null }) { Ligne("Copie cette commande, colle-la dans Termux (appui long) et valide. Elle est valable 15 minutes et ne sert qu'une fois."); Commande("curl -fsSL ${s.sessions.url}/i/$code | bash"); Termux(); Ligne("Ensuite, autorise Le Plateau à lancer des commandes dans Termux.", modifier = Modifier.padding(vertical = 10.dp)); if (!permis) { Bouton("Donner l'autorisation", actif = termux != null) { demander.launch(arrayOf(PontTermux.PERMISSION)) }
            Ligne("Rien ne s'affiche ? Réglages de l'app, Autorisations, Autorisations supplémentaires. Si elle n'y est pas, réinstalle Le Plateau après Termux.", T.petit, C.discret, Modifier.padding(vertical = 8.dp)); Bouton("Réglages de l'app", plein = false) { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) } } }
    E(3, "Installer Ubuntu dans Termux", if (u) null else "Pas trouvé au dernier test") { Ligne("Claude Code a besoin d'un vrai Linux. Compte quelques minutes et environ 1 Go."); Commande("plateau ubuntu"); Termux(); Test() }
    E(4, "Installer Claude Code", if (cl) "Version ${d["version"].orEmpty()}" else "Pas trouvé au dernier test") { Ligne("C'est l'installateur officiel d'Anthropic, sans modification."); Commande("plateau claude"); Termux(); Test() }
    E(5, "Se connecter à ton compte Claude", when { d["cle"] == "oui" -> "Une clé API est définie dans Ubuntu : retire-la, elle serait facturée"; co -> "Connecté" + (d["forfait"]?.takeIf { it.isNotEmpty() }?.let { ", forfait $it" } ?: ""); else -> "Pas connecté au dernier test" }) { Ligne("Claude Code s'ouvre et te guide : choisis la connexion avec ton abonnement. L'app ne voit jamais tes identifiants."); Commande("plateau connexion"); Termux(); Ligne("Vérifie ensuite que l'usage supplémentaire payant est désactivé : c'est la seule façon d'être sûr de ne rien payer en plus.", modifier = Modifier.padding(vertical = 10.dp)); Bouton("Ouvrir les réglages d'usage", plein = false) { ctx.ouvrir("https://claude.ai/settings/usage") }; Test() }
    E(6, "Empêcher Android de couper Termux", if (oks[6]) null else "À faire à la main") { Ligne("Depuis Android 12, le système peut tuer les processus de Termux. Dans les options pour les développeurs, active « Désactiver les restrictions de processus enfants »."); Ligne("Pour voir ces options : Réglages, À propos du téléphone, sept appuis sur « Numéro de build ». Si la ligne n'existe pas (Android 12 et 13), le README donne la commande à envoyer depuis un ordinateur.", T.petit, C.discret, Modifier.padding(vertical = 8.dp)); Bouton("Options pour les développeurs") { runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }.onFailure { ctx.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) } }; Spacer(Modifier.height(8.dp)); Bouton("C'est fait", plein = false) { s.reglages.changer { it.copy(mesures = it.mesures + ("enfants" to "ok")) } } }
    E(7, "Essayer la liaison", if (r.essaiMcpLe > 0) "Réussi ${fr.leplateau.cerveau.Temps.court(r.essaiMcpLe)}" else "Pas encore essayé") { Ligne("L'app lance Claude Code et lui demande de dire bonjour. Ça utilise un tout petit peu de ton forfait."); Spacer(Modifier.height(10.dp)); Bouton(if (a != null) "En cours…" else "Lancer l'essai", actif = a == null && co) { s.reglages.changer { it.copy(cerveauPasAvant = 0, cerveauDemo = false) }; ServicePlateau.lancer(ctx, "essai") }
        val ses by remember { s.base.fluxSessions() }.collectAsStateWithLifecycle(emptyList()); ses.firstOrNull { it.role == "ESSAI" && it.fin != null }?.let { Ligne(if (it.etat == "fini") "Dernier essai : terminé en ${((it.fin ?: 0) - it.debut) / 1000} s." else "Dernier essai : ${it.etat}. Relance le test de l'étape 6.", T.petit, modifier = Modifier.padding(top = 8.dp)) } }
    E(8, "Mesurer la voix et le rendu", when { r.mesures["voix"] == null -> "Pas encore mesuré"; r.mesures["voix"] != "ok" -> "Voix : ${r.mesures["voix"]}"; oks[8] -> "Moteur ${r.moteur} retenu"; else -> "Rendu en échec" }) { Ligne("Fabrique dix secondes de vidéo en 1080p, avec voix et sous-titres, par deux méthodes, et garde la plus rapide."); Spacer(Modifier.height(10.dp)); Bouton(a?.let { "${it.titre} ${it.avance?.let { x -> "${(x * 100).toInt()} %" } ?: ""}" } ?: "Lancer la mesure", actif = a == null) { ServicePlateau.lancer(ctx, "proto") }
        listOf("A" to "WebCodecs", "B" to "Écran virtuel").forEach { (m, x) -> r.mesures[m]?.let { t -> Ligne("$x : " + (t.toDoubleOrNull()?.let { "$t s pour 10 s de vidéo" } ?: t) + (r.mesures["controle$m"]?.takeIf { it != "ok" }?.let { ", $it" } ?: ""), T.petit, modifier = Modifier.padding(top = 8.dp)) } }
        listOf("A", "B").map { File(s.dossier, "proto/proto-$it.mp4") }.firstOrNull { it.exists() && a == null }?.let { Spacer(Modifier.height(10.dp)); Lecteur(it) }; if (r.mesures["voix"].let { it != null && it != "ok" }) { Spacer(Modifier.height(8.dp)); Bouton("Réglages de synthèse vocale", plein = false) { runCatching { ctx.startActivity(Intent("com.android.settings.TTS_SETTINGS")) } } } }
    E(9, "Connecter YouTube", if (r.connexionYoutube && r.compteChaineId.isNotEmpty()) null else "Facultatif au début : la simulation marche sans") { ConnexionYoutube() }
    E(10, "Ce que tu l'autorises à faire", if (r.accords.publier != null) null else "Rien n'est autorisé pour l'instant") { Autorisations() }
}

@Composable
fun ConnexionYoutube() { val s = S; val r = etat(); val ctx = LocalContext.current; val portee = rememberCoroutineScope(); var m by remember { mutableStateOf<String?>(null) }; val sha = remember { empreinte(ctx) }
    var trouvee by remember { mutableStateOf<fr.leplateau.youtube.Chaine?>(null) }; val ok = r.connexionYoutube && r.compteChaineId.isNotEmpty()
    fun valider(c: fr.leplateau.youtube.Chaine) { trouvee = null; m = null
        s.reglages.changer { val reel = it.mode != ModeYoutube.SIMULATION; val autre = reel && it.chaineId != c.id
            it.copy(connexionYoutube = true, youtubePasAvant = 0, youtubeErreur = "", compteChaineId = c.id, compteChaineTitre = c.titre, chaineId = if (reel) c.id else it.chaineId, identiteConfirmee = it.identiteConfirmee && !autre, chaineAppliquee = it.chaineAppliquee && !autre) } }
    suspend fun fini() { try { val c = s.youtubeReel.chaine(); if (c.id == s.reglages.v.compteChaineId) valider(c) else trouvee = c } catch (e: ErreurYoutube) { m = e.message } }
    val ecran = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { x -> portee.launch { m = try { s.google.recevoir(x.data); null } catch (e: Exception) { e.message ?: "Connexion annulée" }; if (m == null) fini() } }
    fun connecter() { portee.launch { m = null; try { val p = s.google.demander(); if (p == null) fini() else ecran.launch(IntentSenderRequest.Builder(p.intentSender).build()) } catch (e: Exception) { m = "Google refuse : ${e.message}" } } }
    val comptes = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { x -> val nom = x.data?.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME)
        if (nom != null) portee.launch { s.google.oublier(); trouvee = null; s.reglages.changer { it.copy(compteGoogle = nom, connexionYoutube = false, compteChaineId = "", compteChaineTitre = "") }; connecter() } }
    fun choisir() { comptes.launch(s.google.choisirCompte()) }
    Ligne("Dans Google Cloud, crée un identifiant OAuth de type Android avec ces deux valeurs. Le README t'accompagne écran par écran."); Commande(ctx.packageName); Commande(sha)
    val c = trouvee
    if (c != null) { Ligne("Google a ouvert la chaîne « ${c.titre} ». C'est bien celle de l'IA ?"); Spacer(Modifier.height(8.dp)); Bouton("Oui, c'est la bonne") { valider(c) }; Spacer(Modifier.height(8.dp)); Bouton("Non, changer de compte", plein = false) { choisir() } }
    else if (ok) { Ligne("Connectée à la chaîne « ${r.compteChaineTitre} », avec ${r.compteGoogle}."); Spacer(Modifier.height(8.dp)); Bouton("Changer de compte", plein = false) { choisir() } }
    else { Bouton(if (r.compteGoogle.isEmpty()) "Connecter la chaîne" else "Reconnecter") { if (r.compteGoogle.isEmpty()) choisir() else connecter() }; if (r.compteGoogle.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Bouton("Changer de compte", plein = false) { choisir() } } }
    m?.let { Ligne(it, T.petit, modifier = Modifier.padding(top = 8.dp)) } }

@Composable
fun Autorisations() { val s = S; val r = etat(); val a = r.accords; fun d(x: Boolean) = if (x) System.currentTimeMillis() else null
    Ligne("Tu peux tout retirer à n'importe quel moment.", T.petit, C.discret)
    Bascule("Publier des vidéos", "Programmées au moins 3 h à l'avance (24 h pour les trois premières), avec une notification pour annuler. Une par jour au plus.", a.publier != null) { x -> s.reglages.changer { it.copy(accords = it.accords.copy(publier = d(x))) } }
    Bascule("Répondre aux commentaires", "Trente réponses par jour au plus, seulement sur sa chaîne.", a.repondre != null) { x -> s.reglages.changer { it.copy(accords = it.accords.copy(repondre = d(x))) } }
    Bascule("Masquer des commentaires", "Insultes, arnaques et spam.", a.masquer != null) { x -> s.reglages.changer { it.copy(accords = it.accords.copy(masquer = d(x))) } }
    Bascule("Modifier la chaîne", "Description, mots-clés et bannière.", a.chaine != null) { x -> s.reglages.changer { it.copy(accords = it.accords.copy(chaine = d(x))) } } }

@Composable
fun Naissance() { val s = S; val r = etat(); val ctx = LocalContext.current; val portee = rememberCoroutineScope(); val a by s.regie.activite.collectAsStateWithLifecycle(); val ps by remember { s.base.fluxPensees(80) }.collectAsStateWithLifecycle(emptyList()); val id = r.identite; val nee = id != null && id.codeAvatar.isNotEmpty() && id.codeBanniere.isNotEmpty() && a?.titre != fr.leplateau.cerveau.Role.NAISSANCE.libelle; var reglages by rememberSaveable { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }; var occupe by remember { mutableStateOf(false) }; var enregistree by remember { mutableStateOf(false) }
    // Les réglages restent toujours à portée : c'est là qu'on met en pause ou qu'on revient en simulation.
    if (reglages) { androidx.activity.compose.BackHandler { reglages = false }; Reglage { reglages = false }; return }
    Column(Modifier.fillMaxSize()) { Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Scene(a, ps.firstOrNull { it.genre == "pensee" }, { reglages = true }); Column(Modifier.padding(horizontal = 18.dp).navigationBarsPadding()) {
        if (!nee) { if (a == null) { EnTete("Prête à naître"); Ligne("Elle va comparer plusieurs idées de chaîne, puis choisir son nom, son sujet, ses couleurs, sa voix et son visage. Compte quelques minutes."); Spacer(Modifier.height(16.dp)); Bouton("La faire naître", Modifier.fillMaxWidth(), couleur = C.accent) { s.reglages.changer { it.copy(cerveauPasAvant = 0) }; ServicePlateau.lancer(ctx, "naissance") }
                if (r.echecsCerveau > 0) Ligne("Le dernier essai n'a pas abouti. " + (ps.firstOrNull { it.genre == "action" && it.texte.startsWith("Je m'arrête là") }?.texte?.substringAfter(": ") ?: "Vérifie la liaison dans l'installation."), modifier = Modifier.padding(top = 12.dp)); if (r.limiteJusqua > System.currentTimeMillis()) Ligne("Limite du forfait atteinte jusqu'à ${fr.leplateau.cerveau.Temps.court(r.limiteJusqua)}.", modifier = Modifier.padding(top = 12.dp)); Spacer(Modifier.height(10.dp)); Bouton("Revenir à l'installation", Modifier.fillMaxWidth(), plein = false) { s.reglages.changer { it.copy(installationFinie = false) } } }
            else { Spacer(Modifier.height(12.dp)); ps.drop(1).forEach { p -> Ligne(p.texte, if (p.genre == "pensee") T.corps else T.petit, if (p.genre == "pensee") C.texte else C.discret, Modifier.padding(vertical = 5.dp)) } } }
        else { val simu = r.mode == ModeYoutube.SIMULATION
            EnTete("Je suis ${id!!.nom}"); Ligne(id.sujet, T.parole); image(File(s.dossier, "identite/banniere.jpg").path, id.codeBanniere.hashCode(), 3)?.let { Spacer(Modifier.height(14.dp)); Image(it, "Bannière", Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))) }
            EnTete(if (simu) "Rien à faire en simulation" else "Deux gestes à faire pour moi"); if (simu) Ligne("Sur la vraie chaîne, tu recopierais ici mon nom et ma photo dans YouTube Studio : YouTube ne laisse aucune app le faire.") else { Ligne("YouTube ne laisse aucune app changer ces deux choses. Tout le reste, je m'en occupe.")
                Ligne("1. Mon nom et mon identifiant", T.gras, modifier = Modifier.padding(top = 14.dp)); Commande(id.nom); Commande("@" + id.pseudo); Ligne("2. Ma photo de profil", T.gras, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp)); Bouton(if (enregistree) "Enregistrée dans Images/Le Plateau" else "Enregistrer dans la galerie", plein = !enregistree) { portee.launch(Dispatchers.IO) { enregistree = Partage.galerie(ctx, File(s.dossier, "identite/avatar.png"), "avatar.png", "image/png") != null } }
                Spacer(Modifier.height(14.dp)); Bouton("Ouvrir YouTube Studio", plein = false) { ctx.ouvrir("https://studio.youtube.com/channel/editing/details") }
                Spacer(Modifier.height(14.dp)); Ligne("Ma bannière et ma description, je les mets moi-même si tu m'y autorises :"); Bascule("Modifier la chaîne", "Description, mots-clés et bannière.", r.accords.chaine != null) { x -> s.reglages.changer { it.copy(accords = it.accords.copy(chaine = if (x) System.currentTimeMillis() else null)) } } }
            Spacer(Modifier.height(18.dp)); err?.let { Panneau(fond = C.doux) { Ligne(it); Spacer(Modifier.height(8.dp)); Bouton("Continuer quand même", plein = false) { portee.launch { err = withContext(Dispatchers.Default) { s.regie.confirmerIdentite(true) } } } }; Spacer(Modifier.height(12.dp)) }
            Bouton(if (occupe) "Je vérifie…" else if (simu) "Commencer" else "C'est fait", Modifier.fillMaxWidth(), actif = !occupe, couleur = C.accent) { occupe = true; portee.launch { err = withContext(Dispatchers.Default) { s.regie.confirmerIdentite(false) }; occupe = false; if (err == null) ServicePlateau.lancer(ctx, if (r.cerveauDemo) "maintenant" else null) } }
            Spacer(Modifier.height(10.dp)); Bouton("Lui demander de renaître", Modifier.fillMaxWidth(), plein = false) { ServicePlateau.lancer(ctx, "naissance") } }
        Spacer(Modifier.height(30.dp)) } } } }

@Composable
fun Reglage(fermer: () -> Unit) { val s = S; val r = etat(); val portee = rememberCoroutineScope(); var install by rememberSaveable { mutableStateOf(false) }; var effacer by remember { mutableStateOf(false) }; if (install) { androidx.activity.compose.BackHandler { install = false }; return Installation { install = false } }; fun c(f: (Etat) -> Etat) = s.reglages.changer(f)
    if (effacer) AlertDialog({ effacer = false }, { TextButton({ effacer = false; fermer(); s.portee.launch { s.recommencer(false); s.reglages.changer { it.copy(installationFinie = it.essaiMcpLe > 0) } } }) { Ligne("Tout effacer", T.gras) } }, dismissButton = { TextButton({ effacer = false }) { Ligne("Garder", T.gras) } }, title = { Ligne("Recommencer sa vie ?", T.sousTitre) }, text = { Ligne("Son identité, son carnet et ses vidéos sont effacés du téléphone. Ce qui est déjà sur YouTube ou dans ta galerie y reste.") }, containerColor = C.surface)
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) { IconButton(fermer, Modifier.offset(x = (-12).dp)) { Icon(Icones.retour, "Retour") }; Ligne("Réglages", T.affiche); Spacer(Modifier.height(16.dp))
        if (r.pause) Bouton("Reprendre", Modifier.fillMaxWidth(), icone = Icones.lecture) { s.portee.launch { s.regie.reprendre() } } else Bouton("Pause : tout arrêter", Modifier.fillMaxWidth(), couleur = C.accent, icone = Icones.pause) { s.portee.launch { s.regie.pause() } }; Ligne("Arrête son travail et retire les sorties programmées.", T.petit, C.discret, Modifier.padding(top = 6.dp))
        EnTete("YouTube"); if (r.cerveauDemo) Ligne("La démo reste toujours en simulation.") else { Choix("Où vont ses vidéos", ModeYoutube.entries.map { it to it.libelle }, r.mode) { m -> s.portee.launch { s.regie.changerMode(m) } }; Ligne(when (r.mode) { ModeYoutube.SIMULATION -> "Fausse chaîne, dans le téléphone. Rien ne part sur Internet."; ModeYoutube.PRIVE -> "Tout va sur ta vraie chaîne, visible par toi seul."; ModeYoutube.PUBLIC -> "Ses vidéos sortent vraiment." }, T.petit, C.discret); if (r.mode == ModeYoutube.PUBLIC) Bascule("Je poste les vidéos moi-même", "YouTube garde privées les vidéos envoyées par un projet Google qui n'a pas passé son audit. Éteins ceci seulement quand le tien est accepté : elle publiera alors toute seule.", r.posterMoiMeme) { v -> c { it.copy(posterMoiMeme = v) } }; Spacer(Modifier.height(12.dp)); ConnexionYoutube() }
        r.identite?.takeIf { it.codeBanniere.isNotEmpty() }?.let { id -> val ctx = LocalContext.current; var m by remember { mutableStateOf<String?>(null) }; EnTete("Son identité"); Ligne("${id.nom}, @${id.pseudo}", T.gras)
            image(File(s.dossier, "identite/banniere.jpg").path, id.codeBanniere.hashCode(), 3)?.let { Spacer(Modifier.height(10.dp)); Image(it, "Bannière", Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))) }; Spacer(Modifier.height(10.dp))
            Bouton("Enregistrer photo et bannière dans la galerie", Modifier.fillMaxWidth(), plein = false) { portee.launch { val ok = withContext(Dispatchers.IO) { listOf(Triple("avatar.png", "avatar.png", "image/png"), Triple("banniere.jpg", "banniere.jpg", "image/jpeg")).all { (f, n, t) -> Partage.galerie(ctx, File(s.dossier, "identite/$f"), n, t) != null } }; m = if (ok) "Enregistrées dans Images/Le Plateau." else "L'enregistrement a échoué." } }
            if (r.mode != ModeYoutube.SIMULATION && r.identiteConfirmee && !r.chaineAppliquee) { Spacer(Modifier.height(10.dp)); Bouton("Mettre sa bannière sur YouTube", Modifier.fillMaxWidth()) { if (r.accords.chaine == null) m = "Active d'abord « Modifier la chaîne » juste en dessous." else portee.launch { m = withContext(Dispatchers.Default) { s.regie.confirmerIdentite(false) } ?: "C'est fait." } } }
            m?.let { Ligne(it, T.petit, modifier = Modifier.padding(top = 8.dp)) } }
        EnTete("Autorisations"); Autorisations()
        EnTete("Modèles Claude"); val ms = listOf("sonnet" to "Sonnet", "haiku" to "Haiku", "opus" to "Opus"); Choix("Au quotidien", ms, r.modele) { m -> c { it.copy(modele = m) } }; Choix("Commentaires", ms, r.modeleCommentaires) { m -> c { it.copy(modeleCommentaires = m) } }; Choix("Naissance et scripts", ms, r.modeleScripts) { m -> c { it.copy(modeleScripts = m) } }; Ligne("Si ton forfait ne donne pas Opus, elle passe toute seule à Sonnet.", T.petit, C.discret)
        EnTete("Part maximale du forfait"); Compteur("Décisions par jour", "Celles qu'elle prend toute seule", r.decisionsMax, 1..12) { v -> c { it.copy(decisionsMax = v) } }; Bascule("Sans limite de sessions", "Seule la limite de ton forfait Claude l'arrête, jamais de crédits payants. Il t'en restera moins pour toi.", r.sansLimite) { v -> c { it.copy(sansLimite = v) } }; if (!r.sansLimite) { Compteur("Sessions par jour", "Une vidéo en demande environ cinq", r.sessionsMax, 1..20) { v -> c { it.copy(sessionsMax = v) } }; Compteur("Tours par jour", "Un tour, c'est une réponse de Claude", r.toursMax, 20..500, 20) { v -> c { it.copy(toursMax = v) } } }
        EnTete("Horaires"); Compteur("Début du travail", "Choisis une heure où tu dors", r.heureTravail, 0..23, 1, " h") { v -> c { it.copy(heureTravail = v) } }; Compteur("Durée au plus", "Après chaque décision, elle s'arrête au bout de ce temps", r.dureeTravail, 1..12, 1, " h") { v -> c { it.copy(dureeTravail = v) } }; Compteur("Commentaires, première visite", "", r.heuresCommunaute[0], 0..(r.heuresCommunaute[1] - 1), 1, " h") { v -> c { it.copy(heuresCommunaute = listOf(v, it.heuresCommunaute[1])) } }; Compteur("Commentaires, seconde visite", "", r.heuresCommunaute[1], (r.heuresCommunaute[0] + 1)..23, 1, " h") { v -> c { it.copy(heuresCommunaute = listOf(it.heuresCommunaute[0], v)) } }
        EnTete("Rendu vidéo"); Bascule("Attendre le chargeur", "Au plus vingt heures, ensuite elle se lance si la batterie le permet.", r.rendreEnCharge) { v -> c { it.copy(rendreEnCharge = v) } }; Choix("Méthode", listOf("auto" to "Automatique", "A" to "WebCodecs", "B" to "Écran virtuel"), r.moteur) { m -> c { it.copy(moteur = m) } }
        EnTete("Avancé"); if (!r.cerveauDemo) { Bascule("Publier les posts par l'API", "Réservé pour l'instant aux partenaires de YouTube. Laisse éteint sauf si tu y as accès.", r.postsInsert) { v -> c { it.copy(postsInsert = v) } }; Bouton("Revoir l'installation", Modifier.fillMaxWidth(), plein = false) { install = true }; Spacer(Modifier.height(10.dp)) }; Bouton(if (r.cerveauDemo) "Quitter la démo" else "Recommencer sa vie", Modifier.fillMaxWidth(), plein = false) { effacer = true }
        Ligne("Le Plateau ${BuildConfig.VERSION_NAME}. Polices sous licence OFL ; three.js, MathJax et bibliothèques AndroidX sous licences libres.", T.petit, C.discret, Modifier.padding(vertical = 26.dp)) } }
