package fr.leplateau.donnees

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** Étapes d'une vidéo, dans l'ordre. L'état est sauvegardé à chaque passage. */
enum class Etape(val libelle: String) {
    IDEE("Idée"), SCRIPT("Relecture du script"), SCENES("Scènes à dessiner"), APERCU("Aperçu à corriger"),
    RENDU("Rendu final"), FINITION("Finitions"), PRETE("Prête"), A_POSTER("À poster par toi"), ENVOI("Envoi vers YouTube"),
    PROGRAMMEE("Programmée"), PRIVEE("Privée sur YouTube"), SUSPENDUE("Suspendue"), PUBLIEE("Publiée"), JETEE("Jetée");

    val enFabrication get() = this in listOf(SCRIPT, SCENES, APERCU, RENDU, FINITION)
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
)

@Entity(primaryKeys = ["videoId", "numero"])
data class Scene(
    val videoId: String, val numero: Int, val titre: String, val intention: String,
    val code: String = "", val bruitages: String = "[]", val rendue: Boolean = false, val probleme: String? = null,
)

@Entity(primaryKeys = ["videoId", "scene", "ordre"])
data class Phrase(
    val videoId: String, val scene: Int, val ordre: Int, val texte: String,
    val wav: String? = null, val dureeMs: Long = 0,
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
)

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

    @Insert suspend fun ajouter(i: Idee): Long
    @Query("SELECT * FROM Idee ORDER BY id DESC LIMIT :n") suspend fun idees(n: Int): List<Idee>
    @Query("SELECT * FROM Idee ORDER BY id DESC") fun fluxIdees(): Flow<List<Idee>>

    @Upsert suspend fun mettre(m: Mesure)
    @Query("SELECT * FROM Mesure ORDER BY jour") suspend fun mesures(): List<Mesure>
    @Query("SELECT * FROM Mesure ORDER BY jour") fun fluxMesures(): Flow<List<Mesure>>

    @Upsert suspend fun mettre(p: Page)
    @Query("SELECT * FROM Page WHERE nom=:n") suspend fun page(n: String): Page?
    @Query("SELECT * FROM Page ORDER BY nom") suspend fun pages(): List<Page>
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
        Idee::class, Mesure::class, Page::class, Post::class, Envoi::class, Compteur::class],
    version = 1, exportSchema = true,
)
@TypeConverters(Convertisseurs::class)
abstract class Base : RoomDatabase() { abstract fun acces(): Acces }
