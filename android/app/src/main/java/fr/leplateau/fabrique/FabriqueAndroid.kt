package fr.leplateau.fabrique

import android.content.Context
import android.media.*
import android.util.Base64
import fr.leplateau.coeur.*
import fr.leplateau.donnees.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FabriqueAndroid(ctx: Context, val voixMoteur: VoiceEngine = VoixEmbarquee(ctx)) : Fabrique {
    val salle = Salle(ctx)

    override suspend fun planches(p: Projet, instants: List<Pair<Int, Double>>, tuile: Int, colonnes: Int) = salle.avec(p.w, p.h) {
        charger(p)
        val r = executer("images", buildJsonObject {
            putJsonArray("instants") { instants.forEach { addJsonArray { add(it.first); add(it.second) } } }; put("tuile", tuile); put("colonnes", colonnes)
        }, 60_000L + instants.size * 8000L)
        Planches(r.textes("planches"), r.textes("problemes"))
    }

    override suspend fun fixe(code: String, w: Int, h: Int, png: Boolean, titre: String, id: Identite, transparent: Boolean) = salle.avec(w, h) {
        charger(Projet(w, h, listOf(ScenePrete(1, titre, code, IPS * 4, emptyList(), emptyList())), id, sousTitres = false))
        val r = executer("fixe", buildJsonObject { put("t", 1); put("png", png); put("transparent", transparent) })
        Fixe(Base64.decode(r.txt("image"), Base64.DEFAULT), r.txt("petit").orEmpty(), r.textes("problemes"))
    }

    override suspend fun voix() = voixMoteur.voix()

    override suspend fun jouer(code: String, action: String, args: JsonObject): JsonObject = salle.avec(1000, 1000) {
        charger(Projet(1000, 1000, listOf(ScenePrete(1, "jeu", "function render(){}", IPS, emptyList(), emptyList())), Identite(), sousTitres = false))
        executer("jeu", JsonObject(args + mapOf("code" to JsonPrimitive(code), "action" to JsonPrimitive(action))), 40_000L)
    }

    override suspend fun dire(texte: String, voix: Voix, sortie: File, coupee: Boolean): Long = withContext(Dispatchers.IO) {
        val brut = File(sortie.path + ".brut"); voixMoteur.synthetiser(texte, voix, brut)
        var s = Dsp.preparerVoix(Timbres.appliquer(voix.timbre, Timbres.hauteur(Dsp.vers48k(Wav.lire(brut)), voix.hauteur))); brut.delete()
        // Coupée net : on enlève la chute de la phrase, avec un fondu de 6 ms pour éviter le claquement.
        if (coupee && s.size > HZ / 2) { s = s.copyOf((s.size * .9).toInt()); val f = HZ * 6 / 1000; for (i in 0 until f) s[s.size - 1 - i] = (s[s.size - 1 - i] * i / f).toShort() }
        if (s.size < HZ / 10) throw ErreurRendu("voix muette pour « ${texte.take(40)} »")
        Wav.ecrire(sortie, HZ, s); s.size * 1000L / HZ
    }

    suspend fun capacites() = salle.avec(640, 360) { executer("capacites", JsonObject(emptyMap())) }

    override suspend fun rendreScene(p: Projet, s: ScenePrete, dossier: File, moteur: String, avance: (Float) -> Unit): String {
        val r = ScenesRendues(dossier)
        val ordre = when (moteur) { "A" -> listOf("A"); "B" -> listOf("B"); else -> listOf("A", "B") }
        var derniere: Exception? = null
        for (m in ordre) try {
            salle.avec(p.w, p.h) { charger(Projet(p.w, p.h, listOf(s), p.identite, p.sousTitres, p.jeux)); if (m == "A") rendreA(s, r, avance) else rendreB(s, r, avance) }
            return m
        } catch (e: CancellationException) { throw e } catch (e: Exception) { derniere = e }
        throw derniere!!
    }

    override suspend fun monter(p: Projet, dossier: File, musique: String, sortie: File, avance: (Float) -> Unit): Controle = withContext(Dispatchers.Default) {
        val m = lireObjet(musique)?.takeIf { it.txt("ambiance") in Musique.AMBIANCES }?.let { Musique(it.txt("ambiance")!!, it.ent("tempo") ?: 84, it.ent("graine") ?: 1) }
        val ou = lireObjet(musique)?.liste("scenes").orEmpty().mapNotNull { (it as? JsonPrimitive)?.intOrNull }.toSet(); var debut = 0L
        val plages = p.scenes.mapNotNull { s -> val d = debut; debut += s.dureeMs; if (s.numero in ou) d until debut else null }
        val mix = Mixeur(p.dureeMs, p.phrasesAbsolues().filter { it.wav != null }.map { it.debutMs to { Wav.lire(File(it.wav!!)).mono } }, p.effetsAbsolus(), m, plages = plages)
        val (formatAudio, audio) = aac(p.dureeMs, mix) { avance(it * .6f) }
        ensureActive()
        val r = ScenesRendues(dossier); val tmp = File(sortie.path + ".tmp"); tmp.parentFile?.mkdirs()
        val premier = r.flux(p.scenes.first().numero).inputStream().use { it.readNBytesCompat(r.index(p.scenes.first().numero).readLines()[0].substringBefore(' ').toInt()) }
        val (sps, pps) = H264.entetes(premier) ?: throw ErreurRendu("en-têtes vidéo absents")
        val mux = MediaMuxer(tmp.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val pv = mux.addTrack(MediaFormat.createVideoFormat("video/avc", p.w, p.h).apply { setByteBuffer("csd-0", ByteBuffer.wrap(sps)); setByteBuffer("csd-1", ByteBuffer.wrap(pps)); setInteger(MediaFormat.KEY_FRAME_RATE, IPS) })
            val pa = mux.addTrack(formatAudio); mux.start()
            val info = MediaCodec.BufferInfo(); var im = 0L; var ia = 0
            fun audioJusqua(us: Long) { while (ia < audio.size && audio[ia].second <= us) { val (b, t) = audio[ia++]; info.set(0, b.size, t, MediaCodec.BUFFER_FLAG_KEY_FRAME); mux.writeSampleData(pa, ByteBuffer.wrap(b), info) } }
            for ((k, s) in p.scenes.withIndex()) {
                ensureActive()
                r.flux(s.numero).inputStream().buffered(1 shl 18).use { e ->
                    r.index(s.numero).forEachLine { l ->
                        val (taille, cle) = l.split(' ').map { it.toInt() }; val brut = e.readNBytesCompat(taille)
                        if (cle == 1) H264.entetes(brut)?.let { (a, b) -> if (!a.contentEquals(sps) || !b.contentEquals(pps)) throw MoteursMelanges() }
                        val b = H264.image(brut); val t = im * 1_000_000 / IPS
                        info.set(0, b.size, t, if (cle == 1) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0); mux.writeSampleData(pv, ByteBuffer.wrap(b), info); im++; audioJusqua(t)
                    }
                }
                avance(.6f + .4f * (k + 1) / p.scenes.size)
            }
            audioJusqua(Long.MAX_VALUE); mux.stop()
        } catch (e: Exception) { tmp.delete(); throw e } finally { runCatching { mux.release() } }
        val c = controler(tmp, p, mix.plusLongSilenceMs)
        if (c.ok) { sortie.delete(); tmp.renameTo(sortie) } else tmp.delete()
        c
    }

    private suspend fun aac(dureeMs: Long, mix: Mixeur, avance: (Float) -> Unit): Pair<MediaFormat, List<Pair<ByteArray, Long>>> = coroutineScope {
        val codec = MediaCodec.createEncoderByType("audio/mp4a-latm")
        codec.configure(MediaFormat.createAudioFormat("audio/mp4a-latm", HZ, 2).apply { setInteger(MediaFormat.KEY_BIT_RATE, 192_000); setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384) }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        try {
            val out = ArrayList<Pair<ByteArray, Long>>(); var format: MediaFormat? = null; val info = MediaCodec.BufferInfo(); var ech = 0L; var fini = false
            fun vider(us: Long) { while (true) { val k = codec.dequeueOutputBuffer(info, us); if (k == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { format = codec.outputFormat; continue }; if (k < 0) return
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) { val b = ByteArray(info.size); codec.getOutputBuffer(k)!!.apply { position(info.offset); get(b) }; out += b to info.presentationTimeUs }
                codec.releaseOutputBuffer(k, false); if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { fini = true; return } } }
            fun entrer(b: ByteArray, fin: Boolean) { while (true) { val k = codec.dequeueInputBuffer(10_000); if (k < 0) { vider(0); continue }; codec.getInputBuffer(k)!!.apply { clear(); put(b) }; codec.queueInputBuffer(k, 0, b.size, ech * 1_000_000 / HZ, if (fin) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0); return } }
            var n = 0
            mix.produire { s -> ensureActive(); val b = ByteBuffer.allocate(s.size * 2).order(ByteOrder.LITTLE_ENDIAN); b.asShortBuffer().put(s); entrer(b.array(), false); ech += s.size / 2; vider(0); if (n++ % 200 == 0) avance((ech * 1000f / HZ) / dureeMs) }
            entrer(ByteArray(0), true); while (!fini) vider(10_000)
            (format ?: throw ErreurRendu("encodeur audio sans format")) to out
        } finally { runCatching { codec.stop() }; codec.release() }
    }

    /** Contrôle final : fichier lisible, durée juste, son présent, pas de long blanc. */
    private fun controler(f: File, p: Projet, silence: Long): Controle {
        val pb = ArrayList<String>(); var duree = 0L; val x = MediaExtractor()
        try {
            x.setDataSource(f.path); var v = false; var a = false
            for (i in 0 until x.trackCount) { val m = x.getTrackFormat(i); val t = m.getString(MediaFormat.KEY_MIME).orEmpty(); if (t.startsWith("video")) { v = true; duree = m.getLong(MediaFormat.KEY_DURATION) / 1000; if (m.getInteger(MediaFormat.KEY_WIDTH) != p.w) pb += "mauvaise taille d'image" }; if (t.startsWith("audio")) a = true }
            if (!v) pb += "piste vidéo absente"; if (!a) pb += "piste audio absente"
            if (kotlin.math.abs(duree - p.dureeMs) > 700) pb += "durée inattendue : $duree ms au lieu de ${p.dureeMs} ms"
            if (silence > 3500) pb += "silence de ${silence / 1000} s"
            // On décode vraiment une image au milieu pour prouver que le fichier se lit.
            MediaMetadataRetriever().let { r -> try { r.setDataSource(f.path); if (r.getFrameAtTime(duree * 500, MediaMetadataRetriever.OPTION_CLOSEST) == null) pb += "image du milieu illisible" } finally { r.release() } }
        } catch (e: Exception) { pb += "fichier illisible : ${e.message}" } finally { x.release() }
        return Controle(pb.isEmpty(), duree, pb)
    }
}
