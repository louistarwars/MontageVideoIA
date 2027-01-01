package fr.leplateau.fabrique

import fr.leplateau.coeur.*
import fr.leplateau.donnees.*
import kotlinx.serialization.json.*
import java.io.File

const val IPS = 30
const val DEBIT = 9_000_000

class PhraseCalee(val texte: String, val debutMs: Long, val finMs: Long, val wav: String?, val qui: String = "", val humeur: String = "neutre", val rush: Long = 0) {
    /** La bouche suit le vrai son. */
    fun bouche(): String = wav?.let { w -> val f = File(w); bouches.getOrPut(w + f.lastModified()) { runCatching { Timbres.bouche(Wav.lire(f).mono) }.getOrDefault("") } }.orEmpty()
    companion object { private val bouches = java.util.concurrent.ConcurrentHashMap<String, String>() }
}
class ScenePrete(val numero: Int, val titre: String, val code: String, val images: Int, val phrases: List<PhraseCalee>, val bruitages: List<Pair<Long, String>>, val miseEnScene: Boolean = false) {
    val dureeMs: Long get() = images * 1000L / IPS
}

class Projet(val w: Int, val h: Int, val scenes: List<ScenePrete>, val identite: Identite, val sousTitres: Boolean = true, val jeux: JsonObject = JsonObject(emptyMap())) {
    val dureeMs: Long get() = scenes.sumOf { it.images.toLong() } * 1000 / IPS
    /** Phrases avec leur position dans la vidéo entière. */
    fun phrasesAbsolues(): List<PhraseCalee> {
        var im = 0L; val out = ArrayList<PhraseCalee>()
        scenes.forEach { s -> val o = im * 1000 / IPS; s.phrases.forEach { out += PhraseCalee(it.texte, it.debutMs + o, it.finMs + o, it.wav) }; im += s.images }
        return out
    }
    fun effetsAbsolus(): List<Pair<Long, String>> { var im = 0L; return scenes.flatMap { s -> val o = im * 1000 / IPS; im += s.images; s.bruitages.map { it.first + o to it.second } } }
    fun json(): JsonObject = buildJsonObject {
        put("W", w); put("H", h); put("sousTitres", sousTitres); put("nom", identite.nom)
        putJsonObject("palette") { identite.palette.let { put("fond", it.fond); put("surface", it.surface); put("texte", it.texte); put("accent", it.accent); put("accent2", it.accent2); put("doux", it.doux) } }
        putJsonObject("police") { put("titre", identite.policeTitre); put("texte", identite.policeTexte) }
        if (identite.codeAvatar.isNotBlank()) put("avatar", identite.codeAvatar)
        if (identite.bande.isNotEmpty()) putJsonArray("bande") { identite.bande.forEach { m -> addJsonObject { put("nom", m.nom); put("code", m.code) } } }
        if (identite.codeLieu.isNotBlank()) put("lieu", identite.codeLieu)
        putJsonArray("objets") { identite.objets.forEach { o -> addJsonObject { put("nom", o.nom); put("code", o.code); put("x", o.x); put("y", o.y); put("taille", o.taille) } } }
        if (jeux.isNotEmpty()) put("jeux", jeux)
        putJsonArray("scenes") {
            scenes.forEach { s -> addJsonObject {
                put("numero", s.numero); put("titre", s.titre); put("code", s.code); put("duree", s.images.toDouble() / IPS); put("miseEnScene", s.miseEnScene)
                putJsonArray("phrases") { s.phrases.forEach { p -> addJsonObject { put("texte", p.texte); put("debut", p.debutMs / 1000.0); put("fin", p.finMs / 1000.0); put("qui", p.qui); put("humeur", p.humeur); put("bouche", p.bouche()) } } }
            } }
        }
    }
}

object Calage {
    const val AVANT = 300L; const val ENTRE = 260L; const val APRES = 480L; const val COUPE = 30L
    fun taille(format: String) = if (format == "9:16") 1080 to 1920 else 1920 to 1080
    fun projet(v: Video, scenes: List<Scene>, phrases: List<Phrase>, id: Identite, jeux: JsonObject = JsonObject(emptyMap())): Projet {
        val (w, h) = taille(v.format)
        return Projet(w, h, scenes.map { s ->
            var t = AVANT
            val ph = phrases.filter { it.scene == s.numero }.sortedBy { it.ordre }.map { p ->
                val d = if (p.dureeMs > 0) p.dureeMs else estimer(p.texte); t += p.avantMs; val c = PhraseCalee(p.texte, t, t + d, p.wav, p.qui, p.humeur, p.rush); t += d + if (p.coupee) COUPE else ENTRE; c
            }
            val duree = maxOf(if (ph.isEmpty()) 2500L else 1200L, (ph.lastOrNull()?.finMs ?: 0L) + APRES)
            val br = runCatching { J.parseToJsonElement(s.bruitages) as JsonArray }.getOrNull().orEmpty().mapNotNull { it as? JsonObject }
                .mapNotNull { b -> val son = b.txt("son"); val q = b.dbl("t"); if (son in Bruitages.NOMS && q != null) (q * 1000).toLong() to son!! else null }
            ScenePrete(s.numero, s.titre, s.code, ((duree * IPS + 999) / 1000).toInt(), ph, br, s.miseEnScene)
        }, id, jeux = jeux)
    }
    fun estimer(t: String) = 350L + t.length * 62L
}

class Planches(val images: List<String>, val problemes: List<String>)
class Fixe(val octets: ByteArray, val petitBase64: String, val problemes: List<String>)
class VoixDisponible(val nom: String, val qualite: Int, val horsLigne: Boolean, val note: String = "")
class Controle(val ok: Boolean, val dureeMs: Long, val remarques: List<String>)

/** Tout ce qui fabrique de l'image et du son. Remplaçable par un faux dans les tests. */
interface Fabrique {
    suspend fun planches(p: Projet, instants: List<Pair<Int, Double>>, tuile: Int = 480, colonnes: Int = 3): Planches
    suspend fun fixe(code: String, w: Int, h: Int, png: Boolean, titre: String, id: Identite, transparent: Boolean = false): Fixe
    suspend fun dire(texte: String, voix: Voix, sortie: File, coupee: Boolean = false): Long
    /** Un petit jeu écrit par elle, dans le bac à sable. actions : essai, voir, jouer. */
    suspend fun jouer(code: String, action: String, args: JsonObject): JsonObject
    suspend fun voix(): List<VoixDisponible>
    /** Rend une scène ; renvoie le moteur employé. */
    suspend fun rendreScene(p: Projet, s: ScenePrete, dossier: File, moteur: String, avance: (Float) -> Unit): String
    suspend fun monter(p: Projet, dossier: File, musique: String, sortie: File, avance: (Float) -> Unit): Controle
}

open class ErreurRendu(m: String) : Exception(m)
/** Le processus d'affichage est mort (mémoire, le plus souvent) : la scène n'y est pour rien. */
class PlantageRendu(m: String) : ErreurRendu(m)
/** Scènes encodées par deux moteurs aux réglages différents : il faut tout refaire avec un seul. */
class MoteursMelanges : Exception("scènes encodées avec des réglages différents")
