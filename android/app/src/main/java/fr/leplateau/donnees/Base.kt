package fr.leplateau.donnees

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** Étapes d'une vidéo, dans l'ordre. L'état est sauvegardé à chaque passage. */
enum class Etape(val libelle: String) {
    IDEE("Idée"), TOURNAGE("Tournage"), DERUSHAGE("Dérushage"), MONTAGE("Montage à écrire"), SCRIPT("Relecture du montage"), SCENES("Scènes à dessiner"), APERCU("Aperçu à corriger"),
    RENDU("Rendu final"), FINITION("Finitions"), PRETE("Prête"), A_POSTER("À poster par toi"), ENVOI("Envoi vers YouTube"),
    PROGRAMMEE("Programmée"), PRIVEE("Privée sur YouTube"), SUSPENDUE("Suspendue"), PUBLIEE("Publiée"), JETEE("Jetée"),
    /** Pilote non retenu : gardé, mais jamais sorti. */
    GARDEE("Gardée pour mémoire");

    val enFabrication get() = this in listOf(TOURNAGE, DERUSHAGE, MONTAGE, SCRIPT, SCENES, APERCU, RENDU, FINITION)
    val surYoutube get() = this in listOf(PROGRAMMEE, PRIVEE, SUSPENDUE, PUBLIEE)
}

@Entity
data class Video(
    @PrimaryKey val id: String,
    val titre: String,
    val promesse: String = "",
    val nouveaute: String = "",
    val format: String = "16:9",
    val etape: Etape = Etape.IDEE,
    val sources: String = "[]",
    val description: String = "",
    val motsCles: String = "",
    val musique: String = "",
    val playlist: String = "",
    val fichier: String? = null,
    val miniature: String? = null,
    val apercu: String? = null,
    val dureeMs: Long = 0,
    val toursApercu: Int = 0,
    val renduDemande: Boolean = false,
    val renduFait: Int = 0,
    val moteur: String = "",
    val envoiDemande: Boolean = false,
    val youtubeId: String? = null,
    val publierLe: Long? = null,
    val publieeLe: Long? = null,
    val echecs: Int = 0,
    val prochainEssai: Long = 0,
    val erreur: String? = null,
    val creeLe: Long,
    val majLe: Long,
    /** La phrase d'enjeu du pitch, et l'image imaginée pour la miniature. */
    @ColumnInfo(defaultValue = "") val enjeu: String = "",
    @ColumnInfo(defaultValue = "") val imagePitch: String = "",
    /** Le format récurrent auquel elle appartient. */
    @ColumnInfo(defaultValue = "") val formule: String = "",
    @ColumnInfo(defaultValue = "0") val pilote: Boolean = false,
    /** Le tournage reprend à cette heure (expérience qui dure). */
    @ColumnInfo(defaultValue = "0") val attente: Long = 0,
    /** Rushes gardés au dérushage : [{id, ton, pourquoi}]. */
    @ColumnInfo(defaultValue = "[]") val moments: String = "[]",
    /** Tests du montage : essais faits, empreinte du texte qui a réussi. */
    @ColumnInfo(defaultValue = "0") val essaisTest: Int = 0,
    @ColumnInfo(defaultValue = "") val testReussi: String = "",
    @ColumnInfo(defaultValue = "") val consequence: String = "",
    /** Part du public encore là, de 0 à 1, au fil de la vidéo : [[position, part], …]. */
    @ColumnInfo(defaultValue = "") val courbe: String = "",
    /** Extrait nettoyé de la boîte noire, ajouté à la description. */
    @ColumnInfo(defaultValue = "") val boiteNoire: String = "",
)

@Entity(primaryKeys = ["videoId", "numero"])
data class Scene(
    val videoId: String, val numero: Int, val titre: String, val intention: String,
    val code: String = "", val bruitages: String = "[]", val rendue: Boolean = false, val probleme: String? = null,
    /** Scène jouée et non vécue : annoncée à l'image. */
    @ColumnInfo(defaultValue = "0") val miseEnScene: Boolean = false,
)

@Entity(primaryKeys = ["videoId", "scene", "ordre"])
data class Phrase(
    val videoId: String, val scene: Int, val ordre: Int, val texte: String,
    val wav: String? = null, val dureeMs: Long = 0,
    /** Vide = elle. Sinon le nom de la copie citée. */
    @ColumnInfo(defaultValue = "") val qui: String = "",
    @ColumnInfo(defaultValue = "neutre") val humeur: String = "neutre",
    /** Silence avant la phrase. */
    @ColumnInfo(defaultValue = "0") val avantMs: Long = 0,
    /** Elle s'interrompt : fin coupée net. */
    @ColumnInfo(defaultValue = "0") val coupee: Boolean = false,
    /** Rush cité mot pour mot, 0 sinon. */
    @ColumnInfo(defaultValue = "0") val rush: Long = 0,
)

@Entity
data class Decision(/** Le jour, puis « jour#02 », « jour#03 »… pour les suivantes : l'ordre alphabétique est l'ordre du temps. */ @PrimaryKey val jour: String, val choix: String, val raison: String, val videoId: String?, val ts: Long)

@Entity(indices = [Index("ts")])
data class Pensee(@PrimaryKey(autoGenerate = true) val id: Long = 0, val session: String, val ts: Long, val genre: String, val texte: String)

@Entity
data class SessionIA(
    @PrimaryKey val id: String, val role: String, val videoId: String?, val modele: String, val debut: Long,
    val fin: Long? = null, val etat: String = "en cours", val tours: Int = 0, val jetonsEntree: Long = 0, val jetonsSortie: Long = 0, val jour: String,
)

@Entity
data class Commentaire(
    @PrimaryKey val id: String, val filId: String, val videoYt: String, val auteur: String, val texte: String, val publieLe: Long,
    val etat: String = "nouveau", val reponse: String? = null, val reponseId: String? = null, val reponduLe: Long? = null, val note: String? = null,
    val tentatives: Int = 0,
    /** Identifiant de compte : une voix par personne dans les votes. */
    @ColumnInfo(defaultValue = "") val auteurId: String = "",
    val image: String? = null,
)

/** Tout ce qui se passe au tournage, daté. On ajoute, on ne modifie jamais. */
@Entity(indices = [Index("videoId")])
data class Rush(@PrimaryKey(autoGenerate = true) val id: Long = 0, val videoId: String, val ts: Long, val genre: String, val qui: String, val texte: String, /** Partie ou jeu concerné. */ val fil: String = "")

/** Une idée de vidéo et ce qui lui est arrivé, idées jetées comprises. */
@Entity
data class Pitch(@PrimaryKey(autoGenerate = true) val id: Long = 0, val lot: String, val titre: String, val image: String, val enjeu: String, val format: String, val formule: String, val message: String, val verdict: String, val ts: Long)

/** La boîte aux lettres. `de` vaut « humain » ou « elle ». */
@Entity
data class Lettre(@PrimaryKey(autoGenerate = true) val id: Long = 0, val de: String, val texte: String, val ts: Long, val lueLe: Long? = null, val reponseA: Long? = null, /** nouvelle, lue, ignoree, repondue */ val etat: String = "nouvelle")

/** Une question posée au public, avec ses règles fixées d'avance. */
@Entity
data class Question(@PrimaryKey val id: String, val genre: String, val texte: String, val choix: String, val engagement: String, val support: String, val videoId: String?, val heures: Int, val ouverteLe: Long? = null, val fermeLe: Long? = null, val videoYt: String? = null, /** prevue, ouverte, close */ val etat: String = "prevue", val resultat: String = "", val creeLe: Long)

@Entity
data class Arc(@PrimaryKey val id: String, val titre: String, val enjeu: String, val etat: String, val ouvertLe: Long, val majLe: Long, val fini: Boolean = false)

@Entity
data class Jeu(@PrimaryKey val id: String, val videoId: String, val nom: String, val regles: String, val code: String, val etat: String, val coups: Int = 0, val ts: Long)

@Entity
data class Idee(@PrimaryKey(autoGenerate = true) val id: Long = 0, val texte: String, val origine: String, val ts: Long)

@Entity(primaryKeys = ["videoId", "jour"])
data class Mesure(val videoId: String, val jour: String, val vues: Long, val jaimes: Long, val commentaires: Long, val dureeMoyenneS: Double = 0.0, val retention: Double = 0.0, val abonnes: Long = 0)

@Entity
data class Page(@PrimaryKey val nom: String, val contenu: String, val maj: Long)

@Entity
data class Post(@PrimaryKey(autoGenerate = true) val id: Long = 0, val texte: String, val image: String?, val etat: String, val ts: Long)

/** Trace d'envoi : écrite AVANT tout appel, pour ne jamais publier deux fois après un redémarrage. */
@Entity
data class Envoi(@PrimaryKey val videoId: String, val marque: String, val uriChiffree: String?, val taille: Long, val envoyes: Long = 0, val youtubeId: String? = null, val etat: String, val ts: Long)

@Entity
data class Compteur(@PrimaryKey val cle: String, val valeur: Long)

class Convertisseurs {
    @TypeConverter fun e(e: Etape) = e.name
    @TypeConverter fun s(s: String) = Etape.valueOf(s)
}

@Dao
interface Acces {
    @Upsert suspend fun mettre(v: Video)
    @Query("SELECT * FROM Video WHERE id=:id") suspend fun video(id: String): Video?
    @Query("SELECT * FROM Video ORDER BY majLe DESC") suspend fun videos(): List<Video>
    @Query("SELECT * FROM Video ORDER BY majLe DESC") fun fluxVideos(): Flow<List<Video>>
    @Query("SELECT * FROM Video WHERE etape=:e ORDER BY majLe") suspend fun videosA(e: Etape): List<Video>

    @Upsert suspend fun mettre(s: Scene)
    @Query("SELECT * FROM Scene WHERE videoId=:v ORDER BY numero") suspend fun scenes(v: String): List<Scene>
    @Query("SELECT * FROM Scene WHERE videoId=:v ORDER BY numero") fun fluxScenes(v: String): Flow<List<Scene>>
    @Query("DELETE FROM Scene WHERE videoId=:v") suspend fun viderScenes(v: String)
    @Upsert suspend fun mettrePhrases(p: List<Phrase>)
    @Query("SELECT * FROM Phrase WHERE videoId=:v ORDER BY scene, ordre") suspend fun phrases(v: String): List<Phrase>
    @Query("DELETE FROM Phrase WHERE videoId=:v") suspend fun viderPhrases(v: String)

    @Upsert suspend fun mettre(d: Decision)
    /** La dernière décision du jour. */
    @Query("SELECT * FROM Decision WHERE substr(jour, 1, 10)=:j ORDER BY jour DESC LIMIT 1") suspend fun decision(j: String): Decision?
    @Query("SELECT COUNT(*) FROM Decision WHERE substr(jour, 1, 10)=:j") suspend fun nombreDecisions(j: String): Int
    @Query("SELECT * FROM Decision ORDER BY jour DESC LIMIT :n") suspend fun decisions(n: Int): List<Decision>
    @Query("SELECT * FROM Decision ORDER BY jour DESC") fun fluxDecisions(): Flow<List<Decision>>

    @Insert suspend fun ajouter(p: Pensee)
    @Query("SELECT * FROM Pensee ORDER BY id DESC LIMIT :n") fun fluxPensees(n: Int): Flow<List<Pensee>>
    @Query("DELETE FROM Pensee WHERE ts < :avant") suspend fun purgerPensees(avant: Long)

    @Upsert suspend fun mettre(s: SessionIA)
    @Query("SELECT * FROM SessionIA WHERE id=:id") suspend fun session(id: String): SessionIA?
    @Query("SELECT * FROM SessionIA WHERE jour=:j") suspend fun sessionsDu(j: String): List<SessionIA>
    @Query("SELECT * FROM SessionIA ORDER BY debut DESC LIMIT 60") fun fluxSessions(): Flow<List<SessionIA>>
    @Query("UPDATE SessionIA SET etat='interrompue', fin=:t WHERE etat='en cours'") suspend fun fermerSessions(t: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun decouvrir(c: List<Commentaire>): List<Long>
    @Upsert suspend fun mettre(c: Commentaire)
    @Query("SELECT * FROM Commentaire WHERE id=:id") suspend fun commentaire(id: String): Commentaire?
    @Query("SELECT * FROM Commentaire WHERE etat='nouveau' ORDER BY publieLe LIMIT :n") suspend fun nouveaux(n: Int): List<Commentaire>
    @Query("SELECT COUNT(*) FROM Commentaire WHERE reponduLe >= :depuis") suspend fun reponsesDepuis(depuis: Long): Int
    @Query("SELECT reponse FROM Commentaire WHERE reponse IS NOT NULL") suspend fun reponses(): List<String>
    @Query("SELECT * FROM Commentaire ORDER BY publieLe DESC LIMIT 300") fun fluxCommentaires(): Flow<List<Commentaire>>

    @Insert suspend fun ajouter(r: Rush): Long
    @Query("SELECT * FROM Rush WHERE videoId=:v ORDER BY id") suspend fun rushes(v: String): List<Rush>
    @Query("SELECT * FROM Rush WHERE id=:id") suspend fun rush(id: Long): Rush?
    @Query("SELECT * FROM Rush WHERE videoId=:v ORDER BY id") fun fluxRushes(v: String): Flow<List<Rush>>
    @Insert suspend fun ajouter(p: Pitch): Long
    @Upsert suspend fun mettre(p: Pitch)
    @Query("SELECT * FROM Pitch WHERE lot=:l ORDER BY id") suspend fun pitchs(l: String): List<Pitch>
    @Query("SELECT * FROM Pitch ORDER BY id DESC LIMIT :n") suspend fun derniersPitchs(n: Int): List<Pitch>
    @Query("SELECT * FROM Pitch ORDER BY id DESC LIMIT 60") fun fluxPitchs(): Flow<List<Pitch>>
    @Insert suspend fun ajouter(l: Lettre): Long
    @Upsert suspend fun mettre(l: Lettre)
    @Query("SELECT * FROM Lettre WHERE id=:id") suspend fun lettre(id: Long): Lettre?
    @Query("SELECT * FROM Lettre WHERE de='humain' AND etat='nouvelle' ORDER BY id") suspend fun lettresNouvelles(): List<Lettre>
    @Query("SELECT * FROM Lettre ORDER BY id DESC LIMIT :n") suspend fun lettres(n: Int): List<Lettre>
    @Query("SELECT * FROM Lettre ORDER BY id DESC") fun fluxLettres(): Flow<List<Lettre>>
    @Upsert suspend fun mettre(q: Question)
    @Query("SELECT * FROM Question WHERE id=:id") suspend fun question(id: String): Question?
    @Query("SELECT * FROM Question ORDER BY creeLe DESC") suspend fun questions(): List<Question>
    @Query("SELECT * FROM Question ORDER BY creeLe DESC") fun fluxQuestions(): Flow<List<Question>>
    @Upsert suspend fun mettre(a: Arc)
    @Query("SELECT * FROM Arc WHERE id=:id") suspend fun arc(id: String): Arc?
    @Query("SELECT * FROM Arc ORDER BY majLe DESC") suspend fun arcs(): List<Arc>
    @Query("SELECT * FROM Arc ORDER BY majLe DESC") fun fluxArcs(): Flow<List<Arc>>
    @Upsert suspend fun mettre(j: Jeu)
    @Query("SELECT * FROM Jeu WHERE id=:id") suspend fun jeu(id: String): Jeu?
    @Query("SELECT * FROM Jeu WHERE videoId=:v ORDER BY ts") suspend fun jeux(v: String): List<Jeu>
    @Query("SELECT * FROM Commentaire WHERE videoYt=:v AND publieLe BETWEEN :de AND :a ORDER BY publieLe") suspend fun commentairesDe(v: String, de: Long, a: Long): List<Commentaire>
    @Query("SELECT * FROM Commentaire WHERE publieLe >= :de ORDER BY publieLe DESC LIMIT :n") suspend fun commentairesDepuis(de: Long, n: Int): List<Commentaire>
    @Query("SELECT * FROM Pensee WHERE ts BETWEEN :de AND :a ORDER BY id") suspend fun pensees(de: Long, a: Long): List<Pensee>
    @Query("SELECT * FROM SessionIA WHERE role != 'COPIE' AND role != 'ESSAI' ORDER BY debut DESC LIMIT :n") suspend fun sessionsRecentes(n: Int): List<SessionIA>

    @Insert suspend fun ajouter(i: Idee): Long
    @Query("SELECT * FROM Idee ORDER BY id DESC LIMIT :n") suspend fun idees(n: Int): List<Idee>
    @Query("SELECT * FROM Idee ORDER BY id DESC") fun fluxIdees(): Flow<List<Idee>>

    @Upsert suspend fun mettre(m: Mesure)
    @Query("SELECT * FROM Mesure ORDER BY jour") suspend fun mesures(): List<Mesure>
    @Query("SELECT * FROM Mesure ORDER BY jour") fun fluxMesures(): Flow<List<Mesure>>

    @Upsert suspend fun mettre(p: Page)
    @Query("SELECT * FROM Page WHERE nom=:n") suspend fun page(n: String): Page?
    @Query("SELECT * FROM Page ORDER BY nom") suspend fun pages(): List<Page>
    @Query("DELETE FROM Page WHERE nom=:n") suspend fun oublierPage(n: String)
    @Query("SELECT * FROM Page ORDER BY nom") fun fluxPages(): Flow<List<Page>>

    @Upsert suspend fun mettre(p: Post): Long
    @Query("SELECT * FROM Post WHERE id=:id") suspend fun post(id: Long): Post?
    @Query("SELECT * FROM Post ORDER BY id DESC") fun fluxPosts(): Flow<List<Post>>

    @Upsert suspend fun mettre(e: Envoi)
    @Query("SELECT * FROM Envoi WHERE videoId=:v") suspend fun envoi(v: String): Envoi?

    @Query("DELETE FROM Envoi WHERE videoId=:v") suspend fun oublierEnvoi(v: String)
    @Query("DELETE FROM Commentaire") suspend fun viderCommentaires()
    @Query("DELETE FROM Mesure") suspend fun viderMesures()

    @Query("SELECT valeur FROM Compteur WHERE cle=:c") suspend fun compteur(c: String): Long?
    @Query("SELECT valeur FROM Compteur WHERE cle=:c") fun fluxCompteur(c: String): Flow<Long?>
    @Upsert suspend fun mettre(c: Compteur)
    @Query("INSERT INTO Compteur(cle, valeur) VALUES(:c, :n) ON CONFLICT(cle) DO UPDATE SET valeur = valeur + :n") suspend fun compter(c: String, n: Long)
}

@Database(
    entities = [Video::class, Scene::class, Phrase::class, Decision::class, Pensee::class, SessionIA::class, Commentaire::class,
        Idee::class, Mesure::class, Page::class, Post::class, Envoi::class, Compteur::class,
        Rush::class, Pitch::class, Lettre::class, Question::class, Arc::class, Jeu::class],
    // La mise à jour garde tout ce qu'elle a déjà vécu : on n'ajoute que des tables et des colonnes.
    version = 2, exportSchema = true, autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@TypeConverters(Convertisseurs::class)
abstract class Base : RoomDatabase() { abstract fun acces(): Acces }
