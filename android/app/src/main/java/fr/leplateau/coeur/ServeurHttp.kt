package fr.leplateau.coeur

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

class Requete(
    val methode: String,
    val chemin: String,
    val entetes: Map<String, String>,
    /** Corps lu à la demande : indispensable pour le flux en direct de Claude Code. */
    val corps: InputStream,
) {
    val jeton: String? get() = entetes["authorization"]?.takeIf { it.startsWith("Bearer ") }?.substring(7)?.trim()
    fun texte(max: Int = 8 * 1024 * 1024): String {
        val b = corps.readNBytesCompat(max + 1)
        if (b.size > max) throw IOException("corps trop gros")
        return String(b, Charsets.UTF_8)
    }
}

class Reponse(val code: Int, val type: String = "text/plain; charset=utf-8", val octets: ByteArray = ByteArray(0)) {
    companion object {
        fun json(s: String, code: Int = 200) = Reponse(code, "application/json", s.toByteArray())
        fun texte(s: String, code: Int = 200) = Reponse(code, octets = s.toByteArray())
    }
}

internal fun InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16384)
    while (out.size() < max) {
        val n = read(buf, 0, minOf(buf.size, max - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

/** Petit serveur HTTP/1.1, lié à 127.0.0.1 uniquement. */
class ServeurHttp(val port: Int, private val traiter: (Requete) -> Reponse) {
    private var serveur: ServerSocket? = null
    private val connexions = ConcurrentHashMap.newKeySet<Socket>()
    private val fils = ThreadPoolExecutor(0, 32, 30, TimeUnit.SECONDS, SynchronousQueue()) { r ->
        Thread(r, "plateau-http").apply { isDaemon = true }
    }
    val actif: Boolean get() = serveur?.isClosed == false
    val portReel: Int get() = serveur?.localPort ?: port

    @Synchronized
    fun demarrer() {
        if (actif) return
        val s = ServerSocket()
        s.reuseAddress = true
        s.bind(java.net.InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), port), 32)
        serveur = s
        Thread({
            while (!s.isClosed) {
                val c = try { s.accept() } catch (_: SocketException) { break } catch (_: IOException) { continue }
                try { fils.execute { servir(c) } } catch (_: java.util.concurrent.RejectedExecutionException) { c.close() }
            }
        }, "plateau-accept").apply { isDaemon = true }.start()
    }

    @Synchronized
    fun arreter() {
        serveur?.close(); serveur = null
        connexions.forEach { runCatching { it.close() } }
    }

    private fun servir(c: Socket) {
        connexions += c
        try {
            c.tcpNoDelay = true
            val entree = BufferedInputStream(c.getInputStream(), 32768)
            val sortie = BufferedOutputStream(c.getOutputStream(), 32768)
            while (!c.isClosed) {
                c.soTimeout = 75_000 // inactif entre deux requêtes
                val premiere = lireLigne(entree) ?: break
                if (premiere.isEmpty()) continue
                val morceaux = premiere.split(' ')
                if (morceaux.size < 3) { ecrire(sortie, Reponse.texte("?", 400), false); break }
                val entetes = HashMap<String, String>()
                var total = 0
                while (true) {
                    val l = lireLigne(entree) ?: return
                    if (l.isEmpty()) break
                    total += l.length
                    if (total > 65536) return
                    val i = l.indexOf(':')
                    if (i > 0) entetes[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim()
                }
                // Le flux d'une session peut rester muet longtemps pendant un rendu.
                c.soTimeout = 0
                if (entetes["expect"]?.equals("100-continue", true) == true) {
                    sortie.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray()); sortie.flush()
                }
                val corps: InputStream = when {
                    entetes["transfer-encoding"]?.contains("chunked", true) == true -> CorpsDecoupe(entree)
                    else -> CorpsFixe(entree, entetes["content-length"]?.toLongOrNull() ?: 0)
                }
                // Anti « DNS rebinding » : on ne répond qu'à notre propre adresse locale.
                val hote = entetes["host"]?.substringBefore(':')
                val rep = if (hote != "127.0.0.1" && hote != "localhost") Reponse.texte("interdit", 403)
                else try {
                    traiter(Requete(morceaux[0], morceaux[1].substringBefore('?'), entetes, corps))
                } catch (e: Exception) {
                    Reponse.texte("erreur interne", 500)
                }
                val garder = entetes["connection"]?.equals("close", true) != true && rep.code < 400
                ecrire(sortie, rep, garder)
                if (!garder) break
                val poubelle = ByteArray(8192)
                while (corps.read(poubelle) >= 0) Unit
            }
        } catch (_: IOException) {
        } finally {
            connexions -= c
            runCatching { c.close() }
        }
    }

    private fun ecrire(s: BufferedOutputStream, r: Reponse, garder: Boolean) {
        val motif = when (r.code) { 200 -> "OK"; 202 -> "Accepted"; 401 -> "Unauthorized"; 403 -> "Forbidden"; 404 -> "Not Found"; 405 -> "Method Not Allowed"; 410 -> "Gone"; else -> "X" }
        s.write("HTTP/1.1 ${r.code} $motif\r\nContent-Type: ${r.type}\r\nContent-Length: ${r.octets.size}\r\nConnection: ${if (garder) "keep-alive" else "close"}\r\n\r\n".toByteArray())
        s.write(r.octets); s.flush()
    }

    private fun lireLigne(e: InputStream): String? {
        val b = java.io.ByteArrayOutputStream(128)
        while (true) {
            val c = e.read()
            if (c < 0) return if (b.size() == 0) null else b.toString("UTF-8")
            if (c == '\n'.code) break
            if (b.size() > 65536) throw IOException("ligne trop longue")
            b.write(c)
        }
        return b.toString("UTF-8").removeSuffix("\r")
    }

    private class CorpsFixe(val e: InputStream, var reste: Long) : InputStream() {
        override fun read(): Int { if (reste <= 0) return -1; val c = e.read(); if (c >= 0) reste-- else reste = 0; return c }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (reste <= 0) return -1
            val n = e.read(b, off, minOf(len.toLong(), reste).toInt())
            if (n < 0) { reste = 0; throw IOException("corps tronqué") }
            reste -= n; return n
        }
    }

    private inner class CorpsDecoupe(val e: InputStream) : InputStream() {
        private var reste = 0L
        private var fini = false
        private var premier = true
        private fun suivant() {
            if (!premier) lireLigne(e)
            premier = false
            val l = lireLigne(e) ?: throw IOException("flux coupé")
            reste = l.substringBefore(';').trim().toLongOrNull(16) ?: throw IOException("découpage invalide")
            if (reste == 0L) { while (!lireLigne(e).isNullOrEmpty()) Unit; fini = true }
        }
        override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 0xff }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (fini) return -1
            if (reste == 0L) { suivant(); if (fini) return -1 }
            val n = e.read(b, off, minOf(len.toLong(), reste).toInt())
            if (n < 0) throw IOException("flux coupé")
            reste -= n; return n
        }
    }
}
