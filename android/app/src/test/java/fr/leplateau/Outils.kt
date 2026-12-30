package fr.leplateau

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import fr.leplateau.cerveau.*
import fr.leplateau.donnees.*
import fr.leplateau.fabrique.*
import fr.leplateau.regie.*
import kotlinx.coroutines.*
import java.io.File

class HorlogeTest(@Volatile var t: Long) : Horloge { override fun maintenant() = t; fun avancer(h: Double) { t += (h * 3_600_000).toLong() } }
class TelTest(var charge: Boolean = true, var niveau: Int = 80) : Telephone { override fun enCharge() = charge; override fun batterie() = niveau; override fun enLigne() = true }
class HumainTest : Humain {
    val messages = java.util.concurrent.CopyOnWriteArrayList<String>(); val programmees = java.util.concurrent.CopyOnWriteArrayList<Video>(); val posts = java.util.concurrent.CopyOnWriteArrayList<Post>()
    override fun prevenir(titre: String, texte: String, cle: String) { messages += "$titre|$texte" }
    override fun programmee(v: Video) { programmees += v }
    override fun post(p: Post) { posts += p }
    override fun aFaire() { messages += "naissance|" }
}
/** Fabrique sans image : garde la logique de reprise, sans encodeur. */
class FabriqueTest : Fabrique {
    var casse: String? = null; val rendues = java.util.concurrent.CopyOnWriteArrayList<Int>(); var pendantRendu: (suspend (Int) -> Unit)? = null
    private val px = java.util.Base64.getEncoder().encodeToString(ByteArray(64))
    override suspend fun planches(p: Projet, instants: List<Pair<Int, Double>>, tuile: Int, colonnes: Int) = Planches(listOf(px), emptyList())
    override suspend fun fixe(code: String, w: Int, h: Int, png: Boolean, titre: String, id: Identite, transparent: Boolean) = Fixe(ByteArray(64), px, emptyList())
    override suspend fun jouer(code: String, action: String, args: kotlinx.serialization.json.JsonObject) = jeu(action, args)
    /** Petit jeu de test : on retire 1 ou 2, celui qui arrive à zéro gagne. */
    private fun jeu(action: String, a: kotlinx.serialization.json.JsonObject) = kotlinx.serialization.json.buildJsonObject { fun e(k: String) = a["etat"]?.let { ((it as kotlinx.serialization.json.JsonObject)[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toInt() }
        val n = (if (action == "essai") 7 else e("n") ?: 7) - if (action == "jouer") (a["coup"] as kotlinx.serialization.json.JsonPrimitive).content.toInt() else 0
        put("etat", kotlinx.serialization.json.buildJsonObject { put("n", kotlinx.serialization.json.JsonPrimitive(n)) }); put("texte", kotlinx.serialization.json.JsonPrimitive("Reste $n")); put("coups", kotlinx.serialization.json.JsonArray((1..minOf(2, n)).map { kotlinx.serialization.json.JsonPrimitive("$it") })); if (n <= 0) put("fin", kotlinx.serialization.json.JsonPrimitive("gagné")) }
    override suspend fun dire(texte: String, voix: Voix, sortie: File, coupee: Boolean): Long { sortie.writeBytes(ByteArray(44)); return 400L + texte.length * 60L }
    override suspend fun voix() = listOf(VoixDisponible("fr-test", 400, true))
    suspend fun capacites() = kotlinx.serialization.json.JsonObject(emptyMap())
    override suspend fun rendreScene(p: Projet, s: ScenePrete, dossier: File, moteur: String, avance: (Float) -> Unit): String {
        casse?.let { throw ErreurRendu(it) }; pendantRendu?.invoke(s.numero); rendues += s.numero; dossier.mkdirs()
        File(dossier, "scene-${s.numero}.h264").writeBytes(ByteArray(s.images)); File(dossier, "scene-${s.numero}.idx").writeText(List(s.images) { "1 1" }.joinToString("\n")); return "A" }
    override suspend fun monter(p: Projet, dossier: File, musique: String, sortie: File, avance: (Float) -> Unit): Controle { sortie.writeBytes(ByteArray(5000)); return Controle(true, p.scenes.sumOf { it.images } * 1000L / IPS, emptyList()) }
}
class Banc(debut: String = "2026-03-02T01:30:00", cerveau: ((Banc) -> Cerveau)? = null) {
    val ctx: Context = ApplicationProvider.getApplicationContext()
    init { Temps.zone = java.time.ZoneId.of("Europe/Paris") }
    val horloge = HorlogeTest(java.time.LocalDateTime.parse(debut).atZone(Temps.zone).toInstant().toEpochMilli())
    val portee = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db = Room.inMemoryDatabaseBuilder(ctx, Base::class.java).build(); val base = db.acces()
    val fab = FabriqueTest(); val humain = HumainTest(); val tel = TelTest()
    val s = Studio(ctx, horloge, portee, base, fabrique = fab, humain = humain, tel = tel, port = 0, pasDemo = 0, autreCerveau = cerveau?.invoke(this), viderBase = { db.clearAllTables() })
    init { s.reglages.changer { it.copy(refonte = false) }; s.demarrerServeur(); if (cerveau == null) s.reglages.changer { it.copy(cerveauDemo = true) } }
    suspend fun naitre() { s.regie.naitre(); check(s.regie.confirmerIdentite(false) == null) }
    /** Une vidéo finie, prête à être décidée. */
    suspend fun prete(id: String, titre: String = "Vidéo $id"): Video { val f = File(s.outillage.dossierVideo(id), "video.mp4"); f.writeBytes(ByteArray(3000)); return Video(id, titre, etape = Etape.ENVOI, fichier = f.path, creeLe = horloge.t, majLe = horloge.t).also { base.mettre(it) } }
    fun fermer() { portee.cancel(); s.sessions.serveur.arreter(); db.close() }
}
/** Cerveau écrit à la main pour chaque test. */
class CerveauTest(val portee: CoroutineScope, val sessions: () -> Sessions, val jouer: suspend (SessionActive, Sessions) -> String) : Cerveau {
    val arrets = java.util.concurrent.atomic.AtomicInteger()
    override suspend fun lancer(s: SessionActive) { portee.launch { s.demarree = true; val c = runCatching { jouer(s, sessions()) }.getOrElse { "erreur " + it.message }; sessions().conclure(s, c) } }
    override fun arreter(s: SessionActive) { arrets.incrementAndGet() }
}
