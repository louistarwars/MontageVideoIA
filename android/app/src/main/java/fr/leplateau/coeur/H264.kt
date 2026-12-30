package fr.leplateau.coeur

import java.io.*

/** Une scène rendue = un flux Annex B + un index « taille clé ». Une scène finie n'est jamais refaite. */
class ScenesRendues(val dossier: File) {
    fun flux(n: Int) = File(dossier, "scene-$n.h264")
    fun index(n: Int) = File(dossier, "scene-$n.idx")
    fun prete(n: Int, images: Int) = index(n).exists() && runCatching { index(n).readLines().size == images }.getOrDefault(false)
    fun oublier(n: Int) { index(n).delete(); flux(n).delete() }

    inner class Ecrivain(private val n: Int) : Closeable {
        private val tmp = File(dossier, "scene-$n.tmp"); private val s: OutputStream
        private val lignes = ArrayList<String>()
        init { dossier.mkdirs(); oublier(n); s = BufferedOutputStream(FileOutputStream(tmp), 1 shl 18) }
        @Synchronized fun trame(b: ByteArray, cle: Boolean) { s.write(b); lignes += "${b.size} ${if (cle) 1 else 0}" }
        val images: Int @Synchronized get() = lignes.size
        fun valider(attendu: Int) {
            s.close(); if (lignes.size != attendu) { tmp.delete(); throw IOException("rendu incomplet : ${lignes.size} images sur $attendu") }
            tmp.renameTo(flux(n)); val i = File(dossier, "scene-$n.idx.tmp"); i.writeText(lignes.joinToString("\n")); i.renameTo(index(n))
        }
        override fun close() { runCatching { s.close() }; tmp.delete() }
    }
}

object H264 {
    /** Découpe un bloc Annex B en unités NAL, sans les codes de départ. */
    fun nals(b: ByteArray): List<ByteArray> {
        val debuts = ArrayList<IntArray>(); var i = 0
        while (i + 2 < b.size) {
            if (b[i] == 0.toByte() && b[i + 1] == 0.toByte() && b[i + 2] == 1.toByte()) { debuts += intArrayOf(if (i > 0 && b[i - 1] == 0.toByte()) i - 1 else i, i + 3); i += 3 } else i++
        }
        return debuts.mapIndexed { k, d -> b.copyOfRange(d[1], if (k + 1 < debuts.size) debuts[k + 1][0] else b.size) }.filter { it.isNotEmpty() }
    }
    fun type(n: ByteArray) = n[0].toInt() and 0x1f
    val DEPART = byteArrayOf(0, 0, 0, 1)
    /** (SPS, PPS) avec codes de départ, ou null. */
    fun entetes(b: ByteArray): Pair<ByteArray, ByteArray>? { val n = nals(b); val s = n.find { type(it) == 7 } ?: return null; val p = n.find { type(it) == 8 } ?: return null; return DEPART + s to DEPART + p }
    /** Image seule, sans SPS/PPS/AUD répétés. */
    fun image(b: ByteArray): ByteArray { val o = ByteArrayOutputStream(b.size); nals(b).filter { type(it) !in listOf(7, 8, 9) }.forEach { o.write(DEPART); o.write(it) }; return o.toByteArray() }
}
