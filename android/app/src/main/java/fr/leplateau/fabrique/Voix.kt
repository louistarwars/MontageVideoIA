package fr.leplateau.fabrique

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import fr.leplateau.donnees.Voix
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.Locale

/** Un moteur de voix. Celui d'Android est gratuit ; on pourra en brancher un autre. */
interface VoiceEngine {
    suspend fun voix(): List<VoixDisponible>
    suspend fun synthetiser(texte: String, voix: Voix, wav: File)
}

class VoixAndroid(private val ctx: Context) : VoiceEngine {
    private var tts: TextToSpeech? = null
    private val verrou = Mutex()

    private suspend fun moteur(): TextToSpeech {
        tts?.let { return it }
        val d = CompletableDeferred<Int>()
        val t = withContext(Dispatchers.Main) { TextToSpeech(ctx) { d.complete(it) } }
        val r = withTimeoutOrNull(20_000) { d.await() }
        if (r != TextToSpeech.SUCCESS) { t.shutdown(); throw ErreurRendu("aucun moteur de synthèse vocale : installe « Speech Services by Google » et la voix française") }
        if (t.isLanguageAvailable(Locale.FRANCE) < TextToSpeech.LANG_AVAILABLE) { t.shutdown(); throw ErreurRendu("voix française absente : Réglages Android > Synthèse vocale > installer Français") }
        tts = t; return t
    }

    override suspend fun voix(): List<VoixDisponible> = verrou.withLock {
        moteur().voices.orEmpty().filter { it.locale.language == "fr" && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }
            .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.isNetworkConnectionRequired }).map { VoixDisponible(it.name, it.quality, !it.isNetworkConnectionRequired) }
    }

    override suspend fun synthetiser(texte: String, voix: Voix, wav: File) = verrou.withLock {
        val t = moteur()
        val v = t.voices.orEmpty().filter { it.locale.language == "fr" }
        val choisie = v.find { it.name == voix.nom } ?: v.filter { !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }.maxByOrNull { it.quality }
        if (choisie != null) t.voice = choisie else t.language = Locale.FRANCE
        t.setPitch(voix.hauteur.coerceIn(.6f, 1.6f)); t.setSpeechRate(voix.vitesse.coerceIn(.7f, 1.5f))
        val id = "u${System.nanoTime()}"; val fini = CompletableDeferred<Unit>()
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(u: String?) {}
            override fun onDone(u: String?) { if (u == id) fini.complete(Unit) }
            @Deprecated("") override fun onError(u: String?) { fini.completeExceptionally(ErreurRendu("la synthèse vocale a échoué")) }
            override fun onError(u: String?, code: Int) { fini.completeExceptionally(ErreurRendu("la synthèse vocale a échoué (code $code)")) }
        })
        wav.parentFile?.mkdirs()
        if (t.synthesizeToFile(texte, Bundle(), wav, id) != TextToSpeech.SUCCESS) throw ErreurRendu("la synthèse vocale a refusé le texte")
        try { withTimeout(90_000) { fini.await() } } catch (e: TimeoutCancellationException) { tts = null; t.shutdown(); throw ErreurRendu("la synthèse vocale ne répond plus") }
    }
}

/** En démonstration seulement : si le téléphone n'a pas de voix française, une voix inventée qui babille au lieu d'un échec. */
class VoixDeSecours(private val vraie: VoiceEngine, private val demo: () -> Boolean) : VoiceEngine {
    override suspend fun voix() = vraie.voix()
    override suspend fun synthetiser(texte: String, voix: Voix, wav: File) = try { vraie.synthetiser(texte, voix, wav) } catch (e: ErreurRendu) {
        if (!demo()) throw e
        val hz = 24_000; val pas = hz * 60 / 1000; val s = ShortArray(pas * (texte.length + 4)); var phase = 0.0
        texte.lowercase().forEachIndexed { i, c -> val k = "aeiouyéèêàùâîôûç".indexOf(c); if (c.isLetter()) for (j in 0 until pas) {
            val f = (if (k >= 0) 190.0 + k * 13 else 150.0) * voix.hauteur; phase += 2 * Math.PI * f / hz; val env = Math.sin(Math.PI * j / pas) * if (k >= 0) .5 else .16
            s[(i + 2) * pas + j] = (env * (Math.sin(phase) + .4 * Math.sin(2 * phase) + .2 * Math.sin(3 * phase)) * 14_000).toInt().toShort() } }
        fr.leplateau.coeur.Wav.ecrire(wav, hz, s)
    }
}
