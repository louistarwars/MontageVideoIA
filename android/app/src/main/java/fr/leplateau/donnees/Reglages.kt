package fr.leplateau.donnees

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import fr.leplateau.coeur.J
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class ModeYoutube(val libelle: String) { SIMULATION("Simulation"), PRIVE("Réel, en privé"), PUBLIC("Réel, publication") }

@Serializable
data class Palette(
    val fond: String = "#F3F0FA", val surface: String = "#FFFFFF", val texte: String = "#1C1433",
    val accent: String = "#F0502E", val accent2: String = "#3D2BB8", val doux: String = "#D9D2F0",
)

@Serializable
data class Voix(val nom: String = "", val hauteur: Float = 1f, val vitesse: Float = 1f)

@Serializable
data class Identite(
    val nom: String = "", val pseudo: String = "", val sujet: String = "", val ton: String = "", val public: String = "",
    val univers: String = "", val presentation: String = "", val motsCles: String = "",
    val palette: Palette = Palette(), val policeTitre: String = "Bricolage Grotesque", val policeTexte: String = "Atkinson Hyperlegible",
    val voix: Voix = Voix(), val codeAvatar: String = "", val codeBanniere: String = "",
)

/** Autorisations séparées et révocables : date d'accord, ou null. */
@Serializable
data class Accords(val publier: Long? = null, val repondre: Long? = null, val masquer: Long? = null, val chaine: Long? = null)

@Serializable
data class Etat(
    val identite: Identite? = null,
    val identiteConfirmee: Boolean = false,
    val chaineId: String = "", val chaineTitre: String = "",
    val chaineAppliquee: Boolean = false,
    val accords: Accords = Accords(),
    val pause: Boolean = false,
    /** Vidéos qu'il reste à déprogrammer sur YouTube (pause ou annulation hors ligne). */
    val aDeprogrammer: List<String> = emptyList(),
    val mode: ModeYoutube = ModeYoutube.SIMULATION,
    /** YouTube verrouille en privé les envois des projets Google non audités : par défaut, c'est l'humain qui poste. */
    val posterMoiMeme: Boolean = true,
    val cerveauDemo: Boolean = false,
    val modele: String = "sonnet", val modeleCommentaires: String = "haiku", val modeleScripts: String = "opus",
    val heureTravail: Int = 1, val dureeTravail: Int = 6, val heuresCommunaute: List<Int> = listOf(12, 19), val jourBilan: Int = 7,
    /** Sans plafond quotidien : seule la limite du forfait l'arrête, jamais un usage payant. */
    val utilisationFin: Long = 0, val sansLimite: Boolean = true, val decisionsMax: Int = 5, val sessionsMax: Int = 8, val toursMax: Int = 160,
    val rendreEnCharge: Boolean = true, val moteur: String = "auto",
    val postsInsert: Boolean = false,
    val limiteJusqua: Long = 0, val limiteType: String = "", val utilisation: Double = -1.0, val opusIndisponibleJusqua: Long = 0,
    val alerteDepense: Boolean = false,
    /** Refonte en cours : rien ne sort, rien ne se fabrique, elle ne répond à personne. */
    val refonte: Boolean = true,
    val dernierBattement: Long = 0, val derniereCommunaute: Long = 0, val derniereStats: Long = 0, val dernierBilan: String = "",
    val echecsCerveau: Int = 0, val cerveauPasAvant: Long = 0,
    val youtubePasAvant: Long = 0, val youtubeErreur: String = "", val quotaEpuiseJusqua: Long = 0,
    val installationFinie: Boolean = false, val connexionYoutube: Boolean = false,
    /** Compte Google choisi, et la chaîne que l'humain a reconnue comme la bonne (vide tant qu'il n'a pas dit oui). */
    val compteGoogle: String = "", val compteChaineId: String = "", val compteChaineTitre: String = "",
    /** Abonnés au dernier relevé, -1 si inconnu. Son objectif à elle : un million. */
    val abonnes: Long = -1,
    val diag: Map<String, String> = emptyMap(), val diagLe: Long = 0, val essaiMcpLe: Long = 0,
    val mesures: Map<String, String> = emptyMap(),
) {
    /** La démo, qui ne touche jamais YouTube, continue de tourner. */
    val suspendu: Boolean get() = refonte && !cerveauDemo
}

class Reglages(ctx: Context) {
    private val p = ctx.getSharedPreferences("plateau", Context.MODE_PRIVATE)
    private val flux = MutableStateFlow(runCatching { J.decodeFromString<Etat>(p.getString("etat", null) ?: "{}") }.getOrDefault(Etat()))
    val etat: StateFlow<Etat> get() = flux
    val v: Etat get() = flux.value

    @Synchronized
    fun changer(f: (Etat) -> Etat) {
        val n = f(flux.value)
        if (n == flux.value) return
        p.edit().putString("etat", J.encodeToString(n)).commit()
        flux.value = n
    }

    /** Jeton qui protège le serveur local ; chiffré au repos. */
    val jetonLocal: String by lazy {
        p.getString("jl", null)?.let { Coffre.ouvrir(it) } ?: aleatoire().also { p.edit().putString("jl", Coffre.fermer(it)).commit() }
    }

    companion object {
        fun aleatoire(octets: Int = 32): String {
            val b = ByteArray(octets); SecureRandom().nextBytes(b)
            return b.joinToString("") { "%02x".format(it) }
        }
    }
}

/** Chiffrement par une clé qui ne sort jamais de l'Android Keystore. */
object Coffre {
    private const val ALIAS = "plateau"
    private fun cle(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }.getOrNull()

    /** Sans Keystore (tests), renvoie null plutôt que d'écrire en clair. */
    fun fermer(s: String): String? {
        val k = cle() ?: return null
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k) }
        return Base64.encodeToString(c.iv + c.doFinal(s.toByteArray()), Base64.NO_WRAP)
    }

    fun ouvrir(s: String): String? = runCatching {
        val b = Base64.decode(s, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, cle()!!, GCMParameterSpec(128, b, 0, 12)) }
        String(c.doFinal(b, 12, b.size - 12))
    }.getOrNull()
}

fun interface Horloge { fun maintenant(): Long }
