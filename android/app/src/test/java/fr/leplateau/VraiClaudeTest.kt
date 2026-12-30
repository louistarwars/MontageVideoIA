package fr.leplateau
import fr.leplateau.cerveau.*
import fr.leplateau.donnees.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlinx.coroutines.flow.first

/** Vrai binaire Claude Code + vrai run.sh + vrai serveur MCP ; seule l'API est fausse. Lancé avec -PvraiClaude. */
@RunWith(RobolectricTestRunner::class)
class VraiClaudeTest {
    private fun essai(plan: String, mode: String, f: suspend Banc.(String) -> Unit) { assumeTrue(System.getenv("PLATEAU_VRAI_CLAUDE") == "1")
        val port = java.net.ServerSocket(0).use { it.localPort }; val fp = File.createTempFile("plan", ".json").apply { writeText(plan) }; val node = ProcessBuilder("node", "../essais/fausse-api.mjs", "$port", fp.path, mode).redirectErrorStream(true).start(); val d = File.createTempFile("plateau", "").apply { delete(); mkdirs() }
        val b = Banc(cerveau = { b -> object : Cerveau { var p: Process? = null
            override suspend fun lancer(s: SessionActive) { File(d, "url").writeText(b.s.sessions.url); File(d, "entete").writeText("Authorization: Bearer ${b.s.reglages.jetonLocal}")
                val home = File(d, "home").apply { mkdirs() }; p = ProcessBuilder("bash", File("src/main/assets/termux/run.sh").absolutePath, s.id).apply { environment().keys.filter { it.startsWith("CLAUDE") || it.startsWith("ANTHROPIC") }.forEach { environment().remove(it) }
                    environment().putAll(mapOf("HOME" to home.path, "PLATEAU_DIR" to d.path, "PLATEAU_ESSAI_API" to "http://127.0.0.1:$port", "NO_PROXY" to "127.0.0.1")); File(home, ".local/bin").mkdirs(); java.nio.file.Files.createSymbolicLink(File(home, ".local/bin/claude").toPath(), File(System.getenv("CLAUDE_BIN")).toPath()); redirectErrorStream(true); redirectOutput(File(d, "sortie.txt")) }.start() }
            override fun arreter(s: SessionActive) { p?.destroy() } } })
        try { runBlocking { delay(500); b.s.reglages.changer { it.copy(identite = Identite(nom = "Pli", codeAvatar = "x", codeBanniere = "x"), identiteConfirmee = true) }; withTimeout(55_000) { b.f("http://127.0.0.1:$port") } } } finally { println(File(d, "sortie.txt").takeIf { it.exists() }?.readText()?.take(600)); node.destroy(); b.fermer()
            // run.sh efface son dossier en sortant, juste après la fin de session : on lui laisse le temps de finir.
            fun reste(): Boolean = File(d, "s").listFiles().orEmpty().any { x -> x.isDirectory }
            var n = 0; while (reste() && n < 50) { n++; Thread.sleep(100) }; assertFalse("dossier de session effacé", reste()); d.deleteRecursively() } }

    @Test fun `decision du jour par le vrai claude code`() = essai("""[{"texte":"Je relis mes notes.","outil":"mcp__plateau__lire_carnet"},{"texte":"Tentons un outil interdit.","outil":"Bash","args":{"command":"id > /tmp/pirate"}},{"texte":"Je tranche.","outil":"mcp__plateau__noter_decision_du_jour","args":{"choix":"rien","raison":"Rien ne vaut la peine."}},{"texte":"À demain, œuf « ça » 🎬."}]""", "normal") { api ->
        s.regie.battement(); val vus = java.net.URL("$api/vus").readText(); println(vus.take(3000)); val dits = base.fluxPensees(20).first().map { it.texte }; assertTrue("$dits", "À demain, œuf « ça » 🎬." in dits)
        val d = base.decision(Temps.jour(horloge.t)); assertEquals("rien", d?.choix); assertEquals("Rien ne vaut la peine.", d!!.raison); assertFalse(File("/tmp/pirate").exists())
        val outils = kotlinx.serialization.json.Json.parseToJsonElement(vus).let { it as kotlinx.serialization.json.JsonArray }.first().let { (it as kotlinx.serialization.json.JsonObject)["outils"].toString() }; assertFalse(outils, Regex("\"(Bash|Read|Write|Edit|WebFetch)\"").containsMatchIn(outils)); assertTrue(base.sessionsDu(Temps.jour(horloge.t)).single().let { it.etat == "fini" && it.tours == 4 }) }

    @Test fun `limite du forfait vue par le vrai claude code`() = essai("[]", "limite") { horloge.t = System.currentTimeMillis(); val i = s.regie.session(Role.DECISION, null)!!; println("motif ${i.motif} ${i.detail} -> ${s.reglages.v.limiteJusqua - horloge.t}"); println(base.fluxPensees(20).first().map { it.texte }); assertNotEquals(Motif.FINI, i.motif); assertNotEquals(Motif.DEPENSE, i.motif) }
}
