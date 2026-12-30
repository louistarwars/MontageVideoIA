package fr.leplateau

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.work.*
import android.os.SystemClock
import fr.leplateau.cerveau.*
import fr.leplateau.coeur.*
import fr.leplateau.donnees.*
import fr.leplateau.fabrique.*
import fr.leplateau.regie.*
import fr.leplateau.youtube.*
import kotlinx.coroutines.*
import java.io.File
import java.util.concurrent.TimeUnit

/** Tout ce qui vit dans l'app, relié ici. Les tests fournissent leurs propres pièces. */
class Studio(
    val ctx: Context, val horloge: Horloge = Horloge { System.currentTimeMillis() }, val portee: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    val base: Acces, val reglages: Reglages = Reglages(ctx), val fabrique: Fabrique, val humain: Humain, tel: Telephone,
    port: Int = Sessions.PORT, pasDemo: Long = 900, val fauxYoutube: FauxYouTube = FauxYouTube(ctx, horloge), vraiYoutube: ((Studio) -> YouTube)? = null, autreCerveau: Cerveau? = null,
    private val viderBase: suspend () -> Unit = {},
) {
    val dossier: File = ctx.filesDir
    private fun lire(n: String) = ctx.assets.open(n).bufferedReader().use { it.readText() }
    val google = JetonGoogle(ctx) { reglages.v.compteGoogle }
    val youtubeReel: YouTube by lazy { vraiYoutube?.invoke(this) ?: YouTubeReel({ google.obtenir(it) }, ::payer, attendue = { reglages.v.compteChaineId }) }
    val youtube: YouTube get() = if (reglages.v.mode == ModeYoutube.SIMULATION) fauxYoutube else youtubeReel
    val termux = PontTermux(ctx)
    val tournage = Tournage(base, reglages, fabrique, dossier, { youtube }, humain, tel, horloge)
    val outillage = Outillage(base, reglages, fabrique, dossier, { youtube }, humain, horloge, tournage)
    val sessions: Sessions = Sessions(ctx, base, reglages, horloge, portee, { s, n, a -> outillage.executer(s, n, a) }, port)
    private val demo = CerveauDemo(portee, base, { sessions }, ::lire, pasDemo)
    val cerveau: Cerveau = autreCerveau ?: object : Cerveau {
        private fun c() = if (reglages.v.cerveauDemo) demo else termux
        override suspend fun lancer(s: SessionActive) = c().lancer(s)
        override fun arreter(s: SessionActive) { demo.arreter(s); if (!reglages.v.cerveauDemo) termux.arreter(s) }
    }
    val publieur = Publieur(base, reglages, outillage, { youtube }, humain, horloge)
    val regie = Regie(base, reglages, fabrique, outillage, publieur, { sessions }, Demandes(::lire, base, reglages, outillage, horloge), { cerveau }, { youtube }, humain, tel, horloge)

    /** Compte les unités YouTube et s'arrête avant le mur. */
    private suspend fun payer(cout: Int) {
        val c = "quota:" + Temps.jourQuota(horloge.maintenant())
        if ((base.compteur(c) ?: 0) + cout > 9_600) throw ErreurYoutube(Panne.QUOTA, "quota du jour presque épuisé")
        if (cout > 0) base.compter(c, cout.toLong())
    }
    /** Efface tout ce qui vient de la démo ou d'une vie précédente ; garde les réglages, les accords et les connexions. */
    suspend fun recommencer(demo: Boolean) {
        regie.pause(); if (!demo && reglages.v.cerveauDemo) reglages.changer { it.copy(cerveauDemo = false) }
        kotlinx.coroutines.withTimeoutOrNull(5000) { while (regie.activite.value != null) delay(100) }
        viderBase(); listOf("videos", "identite", "posts", "images").forEach { File(dossier, it).deleteRecursively() }; fauxYoutube.vider()
        reglages.changer { it.copy(identite = null, identiteConfirmee = false, chaineAppliquee = false, chaineId = "", chaineTitre = "", aDeprogrammer = emptyList(), pause = false, cerveauDemo = demo, mode = if (demo) ModeYoutube.SIMULATION else it.mode,
            phase = Phase.ATTENTE, renaissanceLe = 0, voixChoisieLe = 0, sortAnciennes = emptyMap(), refonte = true, derniereCommunaute = 0, derniereStats = 0, dernierBilan = "", echecsCerveau = 0, cerveauPasAvant = 0, youtubePasAvant = 0) }
    }
    fun demarrerServeur(): String? = try { sessions.serveur.demarrer(); null } catch (e: java.io.IOException) { "Le port local ${Sessions.PORT} est occupé : ${e.message}" }
}

class App : Application(), Configuration.Provider {
    lateinit var studio: Studio; private set
    @Volatile var erreurServeur: String? = null
    override val workManagerConfiguration get() = Configuration.Builder().setMinimumLoggingLevel(android.util.Log.WARN).build()
    override fun onCreate() {
        super.onCreate(); instance = this
        // La WebView de rendu tourne dans ce processus : son répertoire de données lui est propre.
        Notifs.creerCanaux(this)
        val db = Room.databaseBuilder(this, Base::class.java, "plateau.db").build()
        val reglages = Reglages(this)
        studio = Studio(this, base = db.acces(), viderBase = { withContext(Dispatchers.IO) { db.clearAllTables() } }, reglages = reglages, fabrique = FabriqueAndroid(this, VoixDeSecours(VoixEmbarquee(this)) { reglages.v.cerveauDemo }), humain = Notifs(this), tel = TelephoneAndroid(this))
        erreurServeur = studio.demarrerServeur()
        Reveil.programmer(this)
    }
    companion object { lateinit var instance: App; private set }
}

class TelephoneAndroid(private val ctx: Context) : Telephone {
    private val bm get() = ctx.getSystemService(BatteryManager::class.java)
    override fun enCharge() = bm.isCharging
    override fun batterie() = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    override fun enLigne() = ctx.getSystemService(ConnectivityManager::class.java).activeNetwork != null
    override fun temperature(): Double? = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it > -500 }?.let { it / 10.0 }
    /** Seulement les fois où c'est Android qui a décidé. */
    override fun arrets(): List<Pair<Long, String>> = if (Build.VERSION.SDK_INT < 30) emptyList() else runCatching { ctx.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(ctx.packageName, 0, 0).filter { it.processName == ctx.packageName }.mapNotNull { x ->
        when (x.reason) { ApplicationExitInfo.REASON_LOW_MEMORY -> "mémoire pleine"; ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "elle consommait trop"; ApplicationExitInfo.REASON_ANR -> "elle ne répondait plus"; ApplicationExitInfo.REASON_SIGNALED -> "arrêtée net"; ApplicationExitInfo.REASON_OTHER -> "décision du système"; else -> null }?.let { x.timestamp to it } } }.getOrDefault(emptyList())
    override fun garder(f: java.io.File, titre: String) { Partage.galerie(ctx, f, titre.replace(Regex("[^\\p{L}\\p{N} _-]"), "").take(60).ifBlank { "video" } + ".mp4", "video/mp4") }
}

/** Réveils réguliers : alarme tolérante à la veille, doublée par WorkManager. */
object Reveil {
    const val MINUTES = 15L
    fun programmer(c: Context) {
        alarme(c)
        WorkManager.getInstance(c).enqueueUniquePeriodicWork("battement", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<TravailBattement>(MINUTES, TimeUnit.MINUTES).build())
    }
    fun alarme(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java); val pi = PendingIntent.getBroadcast(c, 1, Intent(c, Receveur::class.java).setAction("battement"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val quand = SystemClock.elapsedRealtime() + MINUTES * 60_000
        // L'alarme exacte donne aussi le droit de démarrer un service depuis l'arrière-plan.
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, quand, pi) else am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, quand, pi)
    }
}

class TravailBattement(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result { Reveil.alarme(applicationContext); ServicePlateau.lancer(applicationContext); return Result.success() }
}

class Receveur : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val app = App.instance; val id = i.getStringExtra("video")
        when (i.action) {
            "annuler" -> { val p = goAsync(); app.studio.portee.launch { try { withTimeoutOrNull(9000) { app.studio.regie.annuler(id ?: return@withTimeoutOrNull) }; Notifs.fermer(c, "prog-$id"); ServicePlateau.lancer(c) } finally { p.finish() } } }
            else -> { Reveil.alarme(c); ServicePlateau.lancer(c) } // battement, redémarrage du téléphone, mise à jour de l'app
        }
    }
}

/** Garde l'app en vie pendant qu'elle travaille ; s'arrête dès qu'il n'y a plus rien à faire. */
class ServicePlateau : Service() {
    private var job: Job? = null
    private var verrou: PowerManager.WakeLock? = null
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val studio = App.instance.studio
        startForeground(1, Notifs.enCours(this, "Je regarde où j'en suis", "", null), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE.takeIf { Build.VERSION.SDK_INT >= 34 } ?: 0)
        val action = i?.getStringExtra("action")
        if (job?.isActive == true) return START_STICKY
        verrou = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "plateau:travail").apply { setReferenceCounted(false); acquire(8 * 3_600_000L) }
        App.instance.erreurServeur = studio.demarrerServeur()
        job = studio.portee.launch {
            val suivi = launch { studio.regie.activite.collect { a -> if (a != null) { getSystemService(NotificationManager::class.java).notify(1, Notifs.enCours(this@ServicePlateau, a.titre, a.detail, a.avance)); delay(1500) } } }
            try {
                when (action) {
                    "naissance" -> studio.regie.naitre()
                    "maintenant" -> studio.regie.battement(sansAttendre = true)
                    "essai" -> studio.regie.session(Role.ESSAI, null)
                    "proto" -> Prototype.lancer(studio)
                    else -> studio.regie.battement()
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { studio.humain.prevenir("Incident", e.message ?: e.javaClass.simpleName, "incident") }
            finally { suivi.cancel(); studio.regie.activite.value = null; withContext(NonCancellable + Dispatchers.Main) { finir() } }
        }
        return START_STICKY
    }
    private fun finir() { verrou?.takeIf { it.isHeld }?.release(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    /** Android peut couper le temps de service : tout est déjà sauvegardé, on rend la main proprement. */
    override fun onTimeout(startId: Int, type: Int) { job?.cancel(); finir() }
    override fun onDestroy() { verrou?.takeIf { it.isHeld }?.release(); super.onDestroy() }
    companion object {
        fun lancer(c: Context, action: String? = null) = runCatching { c.startForegroundService(Intent(c, ServicePlateau::class.java).putExtra("action", action)) }.isSuccess
    }
}

class Notifs(private val ctx: Context) : Humain {
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)
    private fun ouvrir(code: Int, i: Intent) = PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun app(ecran: String? = null) = Intent(ctx, MainActivity::class.java).putExtra("ecran", ecran).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    private fun base(titre: String, texte: String, canal: String = "messages") = NotificationCompat.Builder(ctx, canal).setSmallIcon(R.drawable.ic_notif).setContentTitle(titre).setContentText(texte).setStyle(NotificationCompat.BigTextStyle().bigText(texte)).setAutoCancel(true).setContentIntent(ouvrir(9, app()))
    private fun montrer(cle: String, n: Notification) { runCatching { nm.notify(cle, 2, n) } }
    override fun prevenir(titre: String, texte: String, cle: String) = montrer(cle, base(titre, texte).build())
    override fun programmee(v: Video) {
        val simu = App.instance.studio.reglages.v.mode == ModeYoutube.SIMULATION
        val voir = if (simu || v.youtubeId == null) app("videos") else Intent(Intent.ACTION_VIEW, Uri.parse("https://studio.youtube.com/video/${v.youtubeId}/edit"))
        val annuler = PendingIntent.getBroadcast(ctx, v.id.hashCode(), Intent(ctx, Receveur::class.java).setAction("annuler").putExtra("video", v.id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        montrer("prog-${v.id}", base((if (simu) "[Simulation] " else "") + "Sort ${Temps.court(v.publierLe ?: 0)}", "« ${v.titre} ». Si tu ne fais rien, elle sort toute seule.", "sorties").setOngoing(true)
            .apply { v.miniature?.let { m -> BitmapFactory.decodeFile(m, BitmapFactory.Options().apply { inSampleSize = 3 })?.let { b -> setLargeIcon(b) } } }
            .addAction(0, "Voir", ouvrir(v.id.hashCode(), voir)).addAction(0, "Annuler", annuler).setTimeoutAfter(((v.publierLe ?: 0) - System.currentTimeMillis()).coerceAtLeast(60_000)).build())
    }
    override fun post(p: Post) = montrer("post-${p.id}", base("Un post est prêt", p.texte).addAction(0, "Copier et ouvrir YouTube", ouvrir(p.id.toInt() + 5000, app("post").putExtra("post", p.id))).build())
    override fun aPoster(v: Video) = montrer("poster-${v.id}", base("Une vidéo est prête à sortir", "« ${v.titre} » : poste-la depuis l'app YouTube, tout est prêt.", "sorties").setContentIntent(ouvrir(v.id.hashCode() + 2, app("video").putExtra("video", v.id))).build())
    override fun aFaire() = montrer("naissance", base("Je suis née", "Il me faut deux gestes de ta part pour avoir mon nom sur YouTube.").setContentIntent(ouvrir(8, app("naissance"))).build())
    companion object {
        fun creerCanaux(c: Context) = c.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel("travail", "Travail en cours", NotificationManager.IMPORTANCE_LOW), NotificationChannel("messages", "Messages de l'IA", NotificationManager.IMPORTANCE_DEFAULT), NotificationChannel("sorties", "Sorties programmées", NotificationManager.IMPORTANCE_HIGH)))
        fun fermer(c: Context, cle: String) = c.getSystemService(NotificationManager::class.java).cancel(cle, 2)
        fun enCours(c: Context, t: String, d: String, a: Float?): Notification = NotificationCompat.Builder(c, "travail").setSmallIcon(R.drawable.ic_notif).setContentTitle(t).setContentText(d).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setContentIntent(PendingIntent.getActivity(c, 7, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).apply { a?.let { setProgress(100, (it * 100).toInt(), false) } }.build()
    }
}

object Partage {
    fun uri(c: Context, f: File): Uri = FileProvider.getUriForFile(c, "fr.leplateau.fichiers", f)
    /** Copie dans la galerie (Films/Le Plateau ou Images/Le Plateau). */
    fun galerie(c: Context, f: File, nom: String, mime: String): Uri? {
        val video = mime.startsWith("video"); val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, nom); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/Le Plateau"); put(MediaStore.MediaColumns.IS_PENDING, 1) }
        val r = c.contentResolver; val u = r.insert(if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return null
        return try { r.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }; r.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null); u } catch (e: Exception) { r.delete(u, null, null); null }
    }
}

/** Prototype de la phase 0 : 10 s en 1080p, voix et sous-titres, rendues par les deux moteurs et chronométrées. */
object Prototype {
    suspend fun lancer(s: Studio) {
        val f = s.fabrique as FabriqueAndroid; val a = s.regie.activite; val d = File(s.dossier, "proto").apply { mkdirs() }; val id = s.reglages.v.identite ?: Identite()
        fun code(n: String) = s.ctx.assets.open("demo/$n.js").bufferedReader().use { it.readText() }
        val phrases = listOf("Bonjour ! Je suis une intelligence artificielle, et je dessine cette image en code.", "Chaque pli double l'épaisseur."); val res = LinkedHashMap<String, String>()
        try {
            a.value = Activite("Prototype", "J'enregistre la voix"); val notes = ArrayList<Phrase>()
            val voix = runCatching { phrases.forEachIndexed { i, t -> val w = File(d, "v$i.wav"); notes += Phrase("proto", 1, i, t, w.path, f.dire(t, id.voix, w)) } }
            res["voix"] = voix.exceptionOrNull()?.message ?: "ok"; if (voix.isFailure) { notes.clear(); phrases.forEachIndexed { i, t -> notes += Phrase("proto", 1, i, t) } }
            val p0 = Calage.projet(Video("proto", "Prototype", creeLe = 0, majLe = 0), listOf(Scene("proto", 1, "Proto", "", code("proto"))), notes, id)
            val p = Projet(p0.w, p0.h, p0.scenes.map { ScenePrete(it.numero, it.titre, it.code, IPS * 10, it.phrases, listOf(1000L to "souffle")) }, id.copy(codeAvatar = id.codeAvatar.ifEmpty { code("avatar") }))
            res["capacites"] = runCatching { f.capacites().toString() }.getOrElse { it.message.orEmpty() }
            for (m in listOf("A", "B")) {
                val t0 = SystemClock.elapsedRealtime(); val dd = File(d, m)
                try { f.rendreScene(p, p.scenes[0], dd, m) { x -> a.value = Activite("Prototype, moteur $m", if (m == "A") "WebCodecs" else "écran virtuel + MediaCodec", x) }; res[m] = "%.1f".format(java.util.Locale.US, (SystemClock.elapsedRealtime() - t0) / 1000.0)
                    val out = File(d, "proto-$m.mp4"); val c = f.monter(p, dd, """{"ambiance":"curieux","tempo":92,"graine":11}""", out) {}; res["controle$m"] = if (c.ok) "ok" else c.remarques.joinToString()
                } catch (e: CancellationException) { throw e } catch (e: Exception) { res[m] = "échec : ${e.message}" }
                s.reglages.changer { it.copy(mesures = it.mesures + res) }
            }
            val ta = res["A"]?.toDoubleOrNull(); val tb = res["B"]?.toDoubleOrNull()
            if (s.reglages.v.moteur == "auto" || ta == null || tb == null) s.reglages.changer { it.copy(moteur = when { ta == null && tb == null -> "auto"; tb == null || (ta != null && ta <= tb) -> "A"; else -> "B" }) }
        } finally { a.value = null }
    }
}
