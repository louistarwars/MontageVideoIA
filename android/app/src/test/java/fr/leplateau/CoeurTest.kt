package fr.leplateau
import fr.leplateau.coeur.*
import fr.leplateau.cerveau.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.net.*

class CoeurTest {
    private fun http(port: Int, methode: String, chemin: String, corps: ByteArray? = null, jeton: String? = null, hote: String? = null, morceaux: Boolean = false): Pair<Int, String> {
        Socket("127.0.0.1", port).use { s -> s.soTimeout = 5000; val o = s.getOutputStream()
            o.write("$methode $chemin HTTP/1.1\r\nHost: ${hote ?: "127.0.0.1:$port"}\r\nConnection: close\r\n".toByteArray()); jeton?.let { o.write("Authorization: Bearer $it\r\n".toByteArray()) }
            if (corps != null) { if (morceaux) { o.write("Transfer-Encoding: chunked\r\n\r\n".toByteArray()); corps.toList().chunked(7).forEach { o.write("${it.size.toString(16)}\r\n".toByteArray()); o.write(it.toByteArray()); o.write("\r\n".toByteArray()); o.flush() }; o.write("0\r\n\r\n".toByteArray()) } else { o.write("Content-Length: ${corps.size}\r\n\r\n".toByteArray()); o.write(corps) } } else o.write("\r\n".toByteArray())
            o.flush(); val r = s.getInputStream().readBytes().toString(Charsets.UTF_8); return r.substringAfter(' ').take(3).toInt() to r.substringAfter("\r\n\r\n") }
    }
    @Test fun `serveur local seulement, hote verifie, corps decoupe`() {
        val s = ServeurHttp(0) { r -> Reponse.texte(r.methode + r.chemin + r.jeton + r.texte()) }; s.demarrer()
        try {
            assertEquals(200 to "POST/xéabcbonjour à tous", http(s.portReel, "POST", "/xé?z=1", "bonjour à tous".toByteArray(), "abc", morceaux = true).let { it.first to it.second })
            assertEquals(403, http(s.portReel, "GET", "/", hote = "pirate.example").first)
            val dehors = NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            if (dehors != null) assertThrows(ConnectException::class.java) { Socket().use { it.connect(InetSocketAddress(dehors, s.portReel), 800) } }
        } finally { s.arreter() }
    }
    @Test fun `mcp initialise, liste, appel et refus`() {
        val outils = Catalogue.pour(Role.COMMUNAUTE); fun t(c: String) = Mcp.traiter(c, outils) { n, _ -> if (n == "ignorer") ResultatOutil("vu") else throw RefusOutil("non") }.let { it.code to String(it.octets) }
        assertTrue(t("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"x","version":"1"}}}""").second.contains("\"protocolVersion\":\"2025-06-18\""))
        assertEquals(202, t("""{"jsonrpc":"2.0","method":"notifications/initialized"}""").first)
        val l = lireObjet(t("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""").second)!!.obj("result")!!["tools"]!!.jsonArray.map { it.jsonObject.txt("name") }
        assertEquals(listOf("repondre", "ignorer", "masquer", "noter_idee", "prevenir_mon_humain"), l)
        assertTrue(t("""{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"ignorer","arguments":{"commentaire_id":"a"}}}""").second.contains("vu"))
        assertTrue(t("""{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"repondre","arguments":{}}}""").second.contains("\"isError\":true"))
        assertTrue(t("pas du json").second.contains("error"))
    }
    @Test fun `roles cloisonnes`() {
        assertFalse(Role.COMMUNAUTE.web); Role.entries.filter { it.web }.forEach { r -> assertTrue(r.name, r.outils.none { it in setOf("programmer_publication", "repondre", "masquer", "modifier_chaine", "modifier_video") }) }
        Role.entries.forEach { r -> r.outils.forEach { assertNotNull(it, Catalogue.tous[it]) } }
    }
    @Test fun `flux de claude code`() {
        val e = FluxClaude.lire("""{"type":"assistant","message":{"content":[{"type":"text","text":"Je réfléchis"},{"type":"tool_use","name":"mcp__plateau__lire_carnet","input":{}}]}}""")
        assertTrue(FluxClaude.lire("""{"type":"assistant","message":{"content":[{"type":"thinking","thinking":"secret"}]}}""").isEmpty())
        assertTrue(FluxClaude.lire("""{"type":"assistant","message":{"content":[{"type":"text","text":"API Error: refus"}]}}""")[0] is Evenement.Diagnostic)
        assertEquals(Evenement.Pensee("Je réfléchis"), e[0]); assertEquals("lire_carnet", (e[1] as Evenement.Action).outil)
        fun lim(i: String) = FluxClaude.lire("""{"type":"rate_limit_event","rate_limit_info":$i}""")[0] as Evenement.Limite
        lim("""{"status":"allowed_warning","utilization":0.8,"resetsAt":5,"rateLimitType":"five_hour"}""").let { assertFalse(it.atteinte); assertEquals(0.8, it.utilisation!!, 1e-9) }
        lim("""{"status":"rejected","resetsAt":1767225600,"rateLimitType":"five_hour"}""").let { assertTrue(it.atteinte); assertFalse(it.depense); assertEquals(1767225600L, it.resetEpoch) }
        assertTrue(lim("""{"status":"allowed","isUsingOverage":true}""").depense)
        assertTrue(lim("""{"status":"rejected","errorCode":"credits_required"}""").depense)
        val f = FluxClaude.lire("""{"type":"result","subtype":"success","is_error":true,"num_turns":2,"result":"You've hit your session limit · resets 3am"}"""); assertTrue((f[0] as Evenement.Limite).atteinte); assertEquals(2, (f[1] as Evenement.Fin).tours)
        assertTrue(FluxClaude.lire("n'importe quoi").isEmpty()); assertTrue(FluxClaude.lire("""{"type":"inconnu"}""").isEmpty())
    }
    @Test fun `sous-titres srt`() { val s = SousTitres.srt(listOf(Triple(0L, 1500L, "Un"), Triple(3_661_002L, 3_662_000L, "Deux"))); assertTrue(s, s.startsWith("1\n00:00:00,000 --> 00:00:01,500\nUn\n")); assertTrue(s, "01:01:01,002" in s) }

    @Test fun `musique et mixage`() { val t0 = System.nanoTime()
        val m = Musique("curieux", 92, 11); val m2 = Musique("curieux", 92, 11); assertArrayEquals("même graine, même musique", m.gauche, m2.gauche); assertTrue(m.gauche.any { kotlin.math.abs(it.toInt()) > 15000 })
        val voix = ShortArray(HZ) { 9000 }; var n = 0; val s = ArrayList<Short>(); val x = Mixeur(6000, listOf(2000L to { voix }), listOf(500L to "pop"), m); x.produire { b -> n += b.size / 2; s.addAll(b.toList()) }
        assertEquals(6 * HZ, n); assertTrue("silence ${x.plusLongSilenceMs}", x.plusLongSilenceMs < 1000); Musique.AMBIANCES.forEach { Musique(it, 60, 3) }
        println("musique : ${(System.nanoTime() - t0) / 1_000_000} ms") }
}
