package fr.leplateau.youtube

import fr.leplateau.donnees.Commentaire
import java.io.File

enum class Panne { RESEAU, QUOTA, JETON, INTROUVABLE, REFUS }
class ErreurYoutube(val panne: Panne, m: String) : Exception(m)

class Chaine(val id: String, val titre: String, val description: String, val uploads: String, val abonnes: Long)
class Fiche(val titre: String, val description: String, val motsCles: List<String>, val marque: String)
sealed interface Reprise { class Octets(val n: Long) : Reprise; class Terminee(val videoId: String) : Reprise; object Expiree : Reprise }
class EtatVideo(val id: String, val visibilite: String, val publierLe: Long?, val vues: Long, val jaimes: Long, val commentaires: Long)
class Analyse(val dureeMoyenneS: Double, val retention: Double, val abonnes: Long)

/** Toute vidéo part en privé. Rendre publique passe uniquement par `programmer`. */
interface YouTube {
    suspend fun chaine(): Chaine
    suspend fun ouvrirEnvoi(f: Fiche, taille: Long): String
    suspend fun etatEnvoi(uri: String, taille: Long): Reprise
    suspend fun envoyer(uri: String, fichier: File, depuis: Long, avance: suspend (Long) -> Unit): String
    suspend fun chercherParMarque(marque: String): String?
    /** Les 50 dernières vidéos de la chaîne, privées comprises : identifiant et titre, la plus récente d'abord. */
    suspend fun titres(): List<Pair<String, String>>
    suspend fun miniature(id: String, jpeg: ByteArray)
    suspend fun sousTitres(id: String, srt: String)
    /** null = retire la programmation et garde la vidéo privée. */
    suspend fun programmer(id: String, publierLe: Long?)
    suspend fun etats(ids: List<String>): List<EtatVideo>
    suspend fun modifier(id: String, f: Fiche)
    suspend fun playlist(nom: String, videoId: String)
    suspend fun commentaires(chaineId: String): List<Commentaire>
    suspend fun repondre(filId: String, texte: String): String
    suspend fun supprimer(commentaireId: String)
    suspend fun masquer(commentaireId: String)
    suspend fun majChaine(id: String, description: String, motsCles: String)
    suspend fun banniere(jpeg: ByteArray)
    suspend fun analyses(debut: String, fin: String): Map<String, Analyse>
    suspend fun publierPost(chaineId: String, texte: String): String
    /** Un titre récent par chaîne, pour le test du clic. */
    suspend fun titresRecents(pseudos: List<String>): List<String>
    /** Commentaire de la chaîne sous une de ses vidéos. */
    suspend fun commenter(videoId: String, texte: String): String
    /** Image jointe à un commentaire (lien signé, valable quelques heures), réencodée. */
    suspend fun image(url: String): ByteArray?
    /** Part du public encore là, au fil de la vidéo : position de 0 à 1 → part. */
    suspend fun retention(id: String, debut: String, fin: String): List<Pair<Double, Double>>
}
