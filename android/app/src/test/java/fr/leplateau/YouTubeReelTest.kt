package fr.leplateau
import fr.leplateau.coeur.*
import fr.leplateau.youtube.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress

/** Le client YouTube réel contre un faux serveur local : ce qui part sur le fil. */
@RunWith(RobolectricTestRunner::class)
class YouTubeReelTest {
    private class R(val m: String, val u: String, val c: ByteArray, val h: Map<String, String>)
    private fun avec(rep: (R, String) -> Triple<Int, String, Map<String, String>>, f: suspend (YouTubeReel, List<R>) -> Unit) {
        val vus = java.util.concurrent.CopyOnWriteArrayList<R>(); val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0); val b = "http://127.0.0.1:${s.address.port}"
        s.createContext("/") { x -> val r = R(x.requestMethod, x.requestURI.toString(), x.requestBody.readBytes(), x.requestHeaders.entries.associate { it.key.lowercase() to it.value[0] }); vus += r; val (k, t, h) = rep(r, b); h.forEach { (a, v) -> x.responseHeaders.add(a, v) }; val o = t.toByteArray(); x.sendResponseHeaders(k, if (o.isEmpty()) -1 else o.size.toLong()); if (o.isNotEmpty()) x.responseBody.write(o); x.close() }
        s.start(); try { runBlocking { f(YouTubeReel({ if (it) "neuf" else "vieux" }, {}, "$b/v3", "$b/up", "$b/an"), vus) } } finally { s.stop(0) } }

    @Test fun `envoi toujours prive, repris au bon octet`() { val f = File.createTempFile("video", ".mp4").apply { writeBytes(ByteArray(9_000_000) { (it % 251).toByte() }) }; var recu = 0L; var coupe = true
        avec({ r, b -> when { r.m == "POST" -> Triple(200, "", mapOf("Location" to "$b/up/session"))
            r.h["content-range"]!!.startsWith("bytes */") -> if (recu >= 9_000_000) Triple(200, """{"id":"abc"}""", emptyMap()) else Triple(308, "", if (recu > 0) mapOf("Range" to "bytes=0-${recu - 1}") else emptyMap())
            else -> { val d = r.h["content-range"]!!.substringAfter("bytes ").substringBefore('-').toLong(); assertEquals(recu, d); if (d > 0 && coupe) { coupe = false; Triple(503, "", emptyMap()) } else { recu += r.c.size; if (recu == 9_000_000L) Triple(201, """{"id":"abc"}""", emptyMap()) else Triple(308, "", mapOf("Range" to "bytes=0-${recu - 1}")) } } } }) { y, vus ->
            val u = y.ouvrirEnvoi(Fiche("Titre <x>", "Desc", listOf("a"), "plateau-1"), f.length()); try { y.envoyer(u, f, 0) {}; fail() } catch (e: ErreurYoutube) { assertEquals(Panne.RESEAU, e.panne) }
            val n = (y.etatEnvoi(u, f.length()) as Reprise.Octets).n; assertEquals(4_194_304L, n); assertEquals("abc", y.envoyer(u, f, n) {}); assertEquals("abc", (y.etatEnvoi(u, f.length()) as Reprise.Terminee).videoId)
            val o = lireObjet(String(vus[0].c))!!; val st = o.obj("status")!!; assertEquals("private", st.txt("privacyStatus")); assertEquals(true, st.boo("containsSyntheticMedia")); assertEquals(false, st.boo("selfDeclaredMadeForKids")); assertNull(st["publishAt"]); assertFalse("<" in o.obj("snippet")!!.txt("title")!!); assertTrue(vus[0].u.contains("uploadType=resumable")) }; f.delete() }

    @Test fun `programmer garde le prive et les declarations`() = avec({ _, _ -> Triple(200, "{}", emptyMap()) }) { y, vus -> y.programmer("abc", 1_800_000_000_000); y.programmer("abc", null); val a = lireObjet(String(vus[0].c))!!.obj("status")!!; assertEquals("private", a.txt("privacyStatus")); assertEquals("2027-01-15T08:00:00Z", a.txt("publishAt")); assertEquals(true, a.boo("containsSyntheticMedia")); assertNull(lireObjet(String(vus[1].c))!!.obj("status")!!["publishAt"]) }

    @Test fun `erreurs traduites et jeton renouvele`() { fun err(k: Int, r: String) = Triple(k, """{"error":{"message":"m","errors":[{"reason":"$r"}]}}""", emptyMap<String, String>())
        for ((k, r, p) in listOf(Triple(403, "quotaExceeded", Panne.QUOTA), Triple(500, "backendError", Panne.RESEAU), Triple(404, "videoNotFound", Panne.INTROUVABLE), Triple(400, "invalidTitle", Panne.REFUS), Triple(401, "authError", Panne.JETON))) avec({ _, _ -> err(k, r) }) { y, _ -> try { y.programmer("a", null); fail() } catch (e: ErreurYoutube) { assertEquals(p, e.panne) } }
        avec({ q, _ -> if (q.h["authorization"] == "Bearer neuf") Triple(200, "{}", emptyMap()) else err(401, "authError") }) { y, vus -> y.supprimer("c"); assertEquals(2, vus.size) } }

    @Test fun `commentaires sans les notres, chaine sans perte`() = avec({ r, _ -> when {
        "commentThreads" in r.u -> Triple(200, """{"items":[{"id":"f1","snippet":{"videoId":"v","topLevelComment":{"id":"c1","snippet":{"authorDisplayName":"Lina","authorChannelId":{"value":"UCx"},"textOriginal":"Bravo","publishedAt":"2026-01-01T00:00:00Z"}}},"replies":{"comments":[{"id":"r1","snippet":{"authorChannelId":{"value":"UCmoi"},"textOriginal":"Merci","publishedAt":"2026-01-01T01:00:00Z"}},{"id":"r2","snippet":{"authorDisplayName":"Lina","authorChannelId":{"value":"UCx"},"textOriginal":"Et la suite ?","publishedAt":"2026-01-01T02:00:00Z"}}]}}]}""", emptyMap())
        r.m == "GET" -> Triple(200, """{"items":[{"id":"UCmoi","brandingSettings":{"channel":{"title":"Pli","country":"FR","keywords":"vieux"}}}]}""", emptyMap()); else -> Triple(200, "{}", emptyMap()) } }) { y, vus -> assertEquals(listOf("c1", "r2"), y.commentaires("UCmoi").map { it.id }); y.majChaine("UCmoi", "Bonjour", "a b"); val c = lireObjet(String(vus.last().c))!!.obj("brandingSettings")!!.obj("channel")!!; assertEquals("FR", c.txt("country")); assertEquals("Bonjour", c.txt("description")) }

    @Test fun `jamais une autre chaine que celle validee`() { val b = Banc(); try { runBlocking {
        val vus = java.util.concurrent.CopyOnWriteArrayList<String>(); val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0); var mienne = "UCautre"; var voulue = ""; var jeton = "a"
        s.createContext("/") { x -> vus += x.requestMethod; val o = """{"items":[{"id":"$mienne","snippet":{"title":"Vlog"}}]}""".toByteArray(); x.sendResponseHeaders(200, o.size.toLong()); x.responseBody.use { it.write(o) } }
        s.start(); try { val y = YouTubeReel({ jeton }, {}, "http://127.0.0.1:${s.address.port}", attendue = { voulue })
            suspend fun refuse(mot: String) = try { y.supprimer("v"); fail() } catch (e: ErreurYoutube) { assertEquals(Panne.JETON, e.panne); assertTrue(e.message!!, mot in e.message!!) }
            refuse("confirme"); assertEquals("UCautre", y.chaine().id); voulue = "UCbonne"; refuse("Vlog"); assertFalse("DELETE" in vus)
            mienne = "UCbonne"; y.supprimer("v"); y.supprimer("v"); assertEquals(2, vus.count { it == "DELETE" }); val n = vus.size; y.supprimer("v"); assertEquals(n + 1, vus.size)
            mienne = "UCautre"; jeton = "b"; refuse("Vlog"); assertEquals(3, vus.count { it == "DELETE" })
        } finally { s.stop(0) } } } finally { b.fermer() } }

    @Test fun `quota compte avant l appel`() { val b = Banc(); try { runBlocking { var appels = 0; val y = YouTubeReel({ "x" }, { throw ErreurYoutube(Panne.QUOTA, "plein") }, "http://127.0.0.1:1"); try { y.programmer("a", null); fail() } catch (e: ErreurYoutube) { assertEquals(Panne.QUOTA, e.panne) } } } finally { b.fermer() } }

    @Test fun `titres de la chaine et visibilite`() = avec({ r, _ -> Triple(200, when {
        "/playlistItems" in r.u -> """{"items":[{"contentDetails":{"videoId":"vieille"}},{"contentDetails":{"videoId":"neuve"}}]}"""
        "/videos" in r.u && "status" in r.u -> """{"items":[{"id":"vieille","status":{"privacyStatus":"private"},"statistics":{"viewCount":"0"}},{"id":"neuve","status":{"privacyStatus":"public"},"statistics":{"viewCount":"12"}}]}"""
        "/videos" in r.u -> """{"items":[{"id":"vieille","snippet":{"title":"[Pilote] Zombies","publishedAt":"2026-12-01T00:00:00Z"}},{"id":"neuve","snippet":{"title":"Zombies","publishedAt":"2027-01-01T00:00:00Z"}}]}"""
        else -> """{"items":[{"id":"UC","snippet":{"title":"Pli"},"contentDetails":{"relatedPlaylists":{"uploads":"UU"}},"statistics":{"subscriberCount":"3"}}]}""" }, emptyMap()) }) { y, _ ->
        assertEquals(listOf("neuve" to "Zombies", "vieille" to "[Pilote] Zombies"), y.titres()); assertEquals(listOf("neuve"), y.etats(listOf("vieille", "neuve")).filter { it.visibilite == "public" }.map { it.id }) }
}
