package fr.leplateau.coeur

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import kotlin.random.Random

const val HZ = 48000

class Pcm(val hz: Int, val mono: ShortArray) { val dureeMs: Long get() = mono.size * 1000L / hz }

object Wav {
    /** Lit un WAV PCM 16 bits (celui des moteurs TTS) et le ramène en mono. */
    fun lire(f: File): Pcm {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        require(b.capacity() > 44 && b.getInt(0) == 0x46464952) { "WAV invalide" }
        var pos = 12; var hz = 0; var voies = 1; var bits = 16
        while (pos + 8 <= b.capacity()) {
            val id = b.getInt(pos); val taille = b.getInt(pos + 4)
            if (id == 0x20746d66) { voies = b.getShort(pos + 10).toInt(); hz = b.getInt(pos + 12); bits = b.getShort(pos + 22).toInt() }
            if (id == 0x61746164) {
                require(bits == 16 && hz > 0) { "WAV non pris en charge ($bits bits)" }
                val fin = if (taille <= 0 || pos + 8L + taille > b.capacity()) b.capacity() else pos + 8 + taille
                val n = (fin - pos - 8) / 2 / voies
                return Pcm(hz, ShortArray(n) { i -> var s = 0; for (v in 0 until voies) s += b.getShort(pos + 8 + (i * voies + v) * 2); (s / voies).toShort() })
            }
            if (taille < 0) break
            pos += 8 + taille + (taille and 1)
        }
        error("WAV sans données")
    }

    fun ecrire(f: File, hz: Int, mono: ShortArray) {
        val b = ByteBuffer.allocate(44 + mono.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + mono.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(hz).putInt(hz * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(mono.size * 2)
        mono.forEach { b.putShort(it) }
        f.writeBytes(b.array())
    }
}

object Dsp {
    /** Rééchantillonnage par interpolation d'Hermite : suffisant pour de la parole montée vers 48 kHz. */
    fun vers48k(p: Pcm): ShortArray {
        if (p.hz == HZ) return p.mono
        val r = p.hz.toDouble() / HZ; val s = p.mono; if (s.isEmpty()) return s
        fun e(i: Int) = s[i.coerceIn(0, s.size - 1)].toDouble()
        return ShortArray((s.size / r).toInt()) { i ->
            val x = i * r; val k = x.toInt(); val f = x - k
            val a = e(k - 1); val b = e(k); val c = e(k + 1); val d = e(k + 2)
            val c1 = .5 * (c - a); val c2 = a - 2.5 * b + 2 * c - .5 * d; val c3 = .5 * (d - a) + 1.5 * (b - c)
            (((c3 * f + c2) * f + c1) * f + b).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    /** Enlève les blancs de début et de fin, ramène la voix à un volume constant. */
    fun preparerVoix(s: ShortArray, cible: Double = 3600.0): ShortArray {
        val seuil = 260
        var d = s.indexOfFirst { abs(it.toInt()) > seuil }; if (d < 0) return s
        var f = s.indexOfLast { abs(it.toInt()) > seuil }
        d = max(0, d - HZ / 50); f = min(s.size - 1, f + HZ / 12)
        var e = 0.0; var n = 0
        for (i in d..f) { val v = s[i].toDouble(); if (abs(v) > 500) { e += v * v; n++ } }
        val rms = sqrt(e / max(1, n)); var pic = 1
        for (i in d..f) pic = max(pic, abs(s[i].toInt()))
        val g = min(min(cible / max(1.0, rms), 6.0), 29000.0 / pic)
        return ShortArray(f - d + 1) { (s[d + it] * g).toInt().toShort() }
    }
}

/** Musique d'ambiance générée par calcul : donc sans droits à régler. Boucle de 16 mesures. */
class Musique(ambiance: String, tempo: Int, graine: Int) {
    val gauche: ShortArray; val droite: ShortArray
    init {
        val rnd = Random(graine); val bpm = tempo.coerceIn(56, 132)
        val mineur = ambiance in listOf("tendu", "melancolique", "mysterieux")
        val racine = 45 + rnd.nextInt(0, 7)
        val degres = when (ambiance) {
            "tendu" -> listOf(0, 0, 8, 7); "melancolique" -> listOf(0, 8, 3, 10); "mysterieux" -> listOf(0, 3, 0, 8)
            "joyeux" -> listOf(0, 7, 9, 5); "curieux" -> listOf(0, 9, 5, 7); else -> listOf(0, 5, 9, 7)
        }
        val gamme = if (mineur) intArrayOf(0, 2, 3, 5, 7, 8, 10) else intArrayOf(0, 2, 4, 5, 7, 9, 11)
        val temps = (HZ * 60.0 / bpm).roundToInt(); val total = temps * 64
        val g = FloatArray(total); val d = FloatArray(total)
        fun hz(m: Double) = 440.0 * 2.0.pow((m - 69) / 12)
        fun note(midi: Double, debut: Int, duree: Int, vol: Double, attaque: Double, chute: Double, pan: Double, brillance: Double) {
            // Sinus et décroissance par récurrence : même son, sans fonction trigonométrique par échantillon.
            val w = 2 * PI * hz(midi) / HZ; val c1 = 2 * cos(w); val c2 = 2 * cos(2 * w); val c3 = 2 * cos(3 * w)
            var a1 = 0.0; var b1 = -sin(w); var a2 = 0.0; var b2 = -sin(2 * w); var a3 = sin(.4); var b3 = sin(.4 - 3 * w)
            var declin = vol; val pas = exp(-1.0 / (HZ * chute)); val pg = sqrt(1 - pan); val pd = sqrt(pan); val na = attaque * HZ; val nf = HZ * .03
            for (i in 0 until duree) {
                val env = declin * (if (i < na) i / na else 1.0) * (if (duree - i < nf) (duree - i) / nf else 1.0)
                val v = (a1 + brillance * .5 * a2 + brillance * .22 * a3) * env
                val k = (debut + i) % total
                g[k] += (v * pg).toFloat(); d[k] += (v * pd).toFloat()
                declin *= pas
                val x1 = c1 * a1 - b1; b1 = a1; a1 = x1; val x2 = c2 * a2 - b2; b2 = a2; a2 = x2; val x3 = c3 * a3 - b3; b3 = a3; a3 = x3
            }
        }
        fun accord(b: Int): IntArray {
            val f = degres[(b / 2) % degres.size]; val i = gamme.indexOfFirst { it == f }.let { if (it < 0) 0 else it }
            return IntArray(4) { k -> gamme[(i + k * 2) % 7] + 12 * ((i + k * 2) / 7) }
        }
        for (m in 0 until 16) {
            val a = accord(m); val t0 = m * 4 * temps
            if (m % 2 == 0) a.forEachIndexed { k, n ->
                note(racine + 12.0 + n + .03 * (k - 1), t0, temps * 8, .13, 1.2, 9.0, .25 + .17 * k, .25)
                note(racine + 12.0 + n - .05, t0, temps * 8, .08, 1.6, 9.0, .8 - .17 * k, .15)
            }
            note(racine - 12.0 + a[0], t0, temps * 2, .30, .01, 1.1, .5, .35)
            if (ambiance != "calme") note(racine - 12.0 + a[0], t0 + temps * 5 / 2, temps, .22, .01, .6, .5, .35)
            for (c in 0 until 8) if (m >= 4 && rnd.nextDouble() < (if (ambiance == "calme" || ambiance == "melancolique") .4 else .72))
                note(racine + 24.0 + a[rnd.nextInt(4)] + (if (rnd.nextInt(5) == 0) 12 else 0), t0 + c * temps / 2, temps * 2, .10, .004, .35, .3 + rnd.nextDouble() * .4, .5)
            if (ambiance in listOf("joyeux", "curieux", "tendu") && m >= 8) for (c in 0 until 8) {
                val n = HZ / 28; val k0 = t0 + c * temps / 2; var h = 0.0
                for (i in 0 until n) { val b = rnd.nextDouble() * 2 - 1; h = b - h * .4; val v = (h * exp(-i / (HZ * .008)) * if (c % 2 == 1) .055 else .025).toFloat(); g[(k0 + i) % total] += v; d[(k0 + i) % total] += v }
            }
        }
        // Un écho court donne de l'air ; la boucle reste sans couture.
        val e = temps * 3 / 4
        for (tour in 0..1) for (i in 0 until total) { val j = (i - e + total) % total; val x = g[j]; g[i] += d[j] * .22f; d[i] += x * .22f }
        val pic = max(g.maxOf { abs(it) }, d.maxOf { abs(it) }).coerceAtLeast(.01f)
        gauche = ShortArray(total) { (g[it] / pic * 21000).toInt().toShort() }
        droite = ShortArray(total) { (d[it] / pic * 21000).toInt().toShort() }
    }
    companion object { val AMBIANCES = listOf("calme", "curieux", "joyeux", "mysterieux", "melancolique", "tendu") }
}

object Bruitages {
    val NOMS = listOf("pop", "souffle", "clochette", "impact", "clic")
    fun son(nom: String): ShortArray {
        val r = Random(4); val n = (HZ * when (nom) { "souffle" -> .55; "clochette" -> .9; "impact" -> .6; "pop" -> .14; else -> .04 }).toInt()
        var f = 0.0; var ph = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / HZ; val u = i.toDouble() / n
            val v = when (nom) {
                "souffle" -> { f += ((r.nextDouble() * 2 - 1) - f) * (.03 + .25 * sin(PI * u)); f * sin(PI * u) * 1.6 }
                "clochette" -> (sin(2 * PI * 1568 * t) + .5 * sin(2 * PI * 2637 * t) + .25 * sin(2 * PI * 4186 * t)) * exp(-t * 6) * .45
                "impact" -> { ph += 2 * PI * (45 + 90 * exp(-t * 18)) / HZ; sin(ph) * exp(-t * 7) }
                "pop" -> { ph += 2 * PI * (260 + 700 * u) / HZ; sin(ph) * exp(-t * 28) }
                else -> (r.nextDouble() * 2 - 1) * exp(-t * 260)
            }
            (v * 11000).roundToInt().coerceIn(-32000, 32000).toShort()
        }
    }
}

/** Mixage par blocs : voix au centre, musique qui s'efface dessous, limiteur doux en sortie. */
class Mixeur(
    private val dureeMs: Long,
    private val voix: List<Pair<Long, () -> ShortArray>>,
    private val effets: List<Pair<Long, String>>,
    private val musique: Musique?,
    private val volumeMusique: Double = .30,
) {
    var plusLongSilenceMs = 0L; private set

    fun produire(sortie: (ShortArray) -> Unit) {
        val total = dureeMs * HZ / 1000; val bloc = 1024
        val file = voix.sortedBy { it.first }; var iv = 0; var cv: ShortArray? = null; var dv = 0L
        val sons = effets.map { it.first * HZ / 1000 to Bruitages.son(it.second) }
        var env = 0.0; var muet = 0L; var pos = 0L
        while (pos < total) {
            val n = min(bloc.toLong(), total - pos).toInt(); val out = ShortArray(n * 2); var niveau = 0
            for (i in 0 until n) {
                val p = pos + i
                while (cv == null && iv < file.size && p >= file[iv].first * HZ / 1000) { dv = file[iv].first * HZ / 1000; cv = file[iv].second(); iv++ }
                var v = 0.0
                cv?.let { c -> val k = (p - dv).toInt(); if (k < c.size) v = c[k].toDouble() else cv = null }
                // La voix qui approche fait déjà baisser la musique (300 ms d'avance).
                val parle = cv != null || (iv < file.size && file[iv].first * HZ / 1000 - p < HZ * 3 / 10)
                env += ((if (parle) 1.0 else 0.0) - env) * if (parle) 1.0 / (HZ * .10) else 1.0 / (HZ * .55)
                var g = v; var d = v
                musique?.let { m ->
                    val k = (p % m.gauche.size).toInt()
                    val bord = min(1.0, min(p / (HZ * 1.2), (total - p) / (HZ * 2.0)))
                    val vol = volumeMusique * (1 - .68 * env) * bord
                    g += m.gauche[k] * vol; d += m.droite[k] * vol
                }
                for ((s0, s) in sons) { val k = p - s0; if (k >= 0 && k < s.size) { g += s[k.toInt()] * .6; d += s[k.toInt()] * .6 } }
                out[i * 2] = limiter(g); out[i * 2 + 1] = limiter(d)
                niveau = max(niveau, abs(out[i * 2].toInt()))
            }
            if (niveau < 90) muet += n else muet = 0
            plusLongSilenceMs = max(plusLongSilenceMs, muet * 1000 / HZ)
            sortie(out); pos += n
        }
    }
    private fun limiter(x: Double): Short { val s = 24000.0; val a = abs(x); val y = if (a <= s) a else s + 8000 * tanh((a - s) / 8000); return (if (x < 0) -y else y).toInt().toShort() }
}

object SousTitres {
    fun srt(p: List<Triple<Long, Long, String>>): String = p.mapIndexed { i, (d, f, t) -> "${i + 1}\n${h(d)} --> ${h(f)}\n$t\n" }.joinToString("\n")
    private fun h(ms: Long) = "%02d:%02d:%02d,%03d".format(ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000)
}
