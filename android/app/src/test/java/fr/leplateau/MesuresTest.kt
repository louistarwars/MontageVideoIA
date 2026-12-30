package fr.leplateau
import fr.leplateau.cerveau.*
import fr.leplateau.coeur.*
import fr.leplateau.donnees.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Mesures à la demande, hors de la suite normale : elles ont besoin de fichiers ou d'un vrai compte Claude. */
@RunWith(RobolectricTestRunner::class)
class MesuresTest {
    /** PLATEAU_TIMBRES=dossier : applique chaque timbre aux .wav du dossier « brut ». */
    @Test fun timbres() { val d = System.getenv("PLATEAU_TIMBRES"); assumeTrue(d != null); File(d!!, "brut").listFiles()!!.filter { it.extension == "wav" }.forEach { f -> val w = Dsp.vers48k(Wav.lire(f)); Timbres.NOMS.keys.forEach { n -> val s = Dsp.preparerVoix(Timbres.appliquer(n, Timbres.hauteur(w, 1.1f))); Wav.ecrire(File(d, "$n/${f.name}").apply { parentFile!!.mkdirs() }, HZ, s); println("$n ${f.name} ${Timbres.mesurer(s)}") } } }

    /** PLATEAU_PARTIE=fichier : une vraie partie entre copies, avec le vrai Claude Code de cette machine. Écrit le journal brut. */
    @Test fun partie() { val sortie = System.getenv("PLATEAU_PARTIE"); assumeTrue(sortie != null)
        val b = Banc(cerveau = { b -> object : Cerveau { override fun arreter(s: SessionActive) {}
            override suspend fun lancer(s: SessionActive) { b.portee.launch(Dispatchers.IO) { val f = File.createTempFile("sys", ".txt").apply { writeText(s.systeme) }; s.demarree = true
                val p = ProcessBuilder(System.getenv("CLAUDE_BIN"), "-p", "--output-format", "stream-json", "--verbose", "--model", s.modele, "--max-turns", "1", "--system-prompt-file", f.path, "--strict-mcp-config", "--tools", "", "--permission-mode", "dontAsk", "--setting-sources", "", "--disable-slash-commands", "--no-session-persistence").redirectErrorStream(true).start(); p.outputStream.use { it.write(s.demande.toByteArray()) }
                p.inputStream.bufferedReader().forEachLine { l -> FluxClaude.lire(l).forEach { b.s.sessions.recevoir(s, it) } }; f.delete(); b.s.sessions.conclure(s, "code-${p.waitFor()}") } } } })
        try { runBlocking { withTimeout(110_000) { b.s.reglages.changer { it.copy(identite = Identite(nom = "Essai"), identiteConfirmee = true) }; b.base.mettre(Video("v", "Essai", etape = Etape.TOURNAGE, creeLe = 0, majLe = 0)); val t0 = System.nanoTime()
            val copies = listOf(listOf("Ardoise", "Prudente, compte tout", "Tu as vu Bobine près de l'interrupteur, et tu hésites à le dire.", "Survivre au vote"), listOf("Bobine", "Charmeuse, change de sujet", "C'est toi qui as coupé la lumière.", "Faire accuser quelqu'un d'autre"), listOf("Cale", "Colérique, accuse vite", "Tu dormais, tu n'as rien vu, et tu en as honte.", "Paraître utile"), listOf("Dé", "Joueuse, prend des paris", "aucun", "Trouver qui a coupé la lumière"))
            val r = b.s.sessions.appeler(SessionActive("s-t", Role.TOURNAGE, "v", "sonnet", 9, "", ""), "creer_copies", buildJsonObject { put("nom", "Essai technique"); put("regle", "La lumière du studio s'est éteinte pendant dix secondes. L'une de vous l'a coupée. Trouvez laquelle : la copie désignée sort."); putJsonArray("copies") { copies.forEach { c -> addJsonObject { put("nom", c[0]); put("role", c[1]); put("secret", c[2]); put("objectif", c[3]) } } }; put("tours", 2); put("vote", "a_la_fin"); put("elimination", "oui"); put("question_vote", "Qui a coupé la lumière ?") }).texte
            val ses = b.base.sessionsDu(Temps.jour(b.horloge.t)); File(sortie!!).writeText(r + "\n\n${ses.size} sessions, ${(System.nanoTime() - t0) / 1_000_000_000} s, jetons entrée ${ses.sumOf { it.jetonsEntree }}, sortie ${ses.sumOf { it.jetonsSortie }}\ncinq heures ${b.s.reglages.v.forfait5h}, semaine ${b.s.reglages.v.forfaitSemaine}\n") } } } finally { b.fermer() } }

    /** PLATEAU_TOURNAGE=fichier : une vraie session de tournage, copies comprises, avec les vraies consignes de l'app. Vérifie que Claude ne la refuse pas. */
    @Test fun tournage() { val sortie = System.getenv("PLATEAU_TOURNAGE"); assumeTrue(sortie != null)
        val b = Banc(cerveau = { b -> object : Cerveau { override fun arreter(s: SessionActive) {}
            override suspend fun lancer(s: SessionActive) { b.portee.launch(Dispatchers.IO) { val f = File.createTempFile("sys", ".txt").apply { writeText(s.systeme) }; s.demarree = true
                val m = File.createTempFile("mcp", ".json").apply { writeText(buildJsonObject { putJsonObject("mcpServers") { if (s.outils.isNotEmpty()) putJsonObject("plateau") { put("type", "http"); put("url", "${b.s.sessions.url}/mcp/${s.id}"); putJsonObject("headers") { put("Authorization", "Bearer ${s.jeton}") } } } }.toString()) }
                val p = ProcessBuilder(System.getenv("CLAUDE_BIN"), "-p", "--output-format", "stream-json", "--verbose", "--model", s.modele, "--max-turns", "${s.tours}", "--system-prompt-file", f.path, "--mcp-config", m.path, "--strict-mcp-config", "--tools", "-", "--allowedTools", s.outils.joinToString(",") { "mcp__plateau__${it.nom}" }, "--permission-mode", "dontAsk", "--setting-sources", "", "--disable-slash-commands", "--no-session-persistence").redirectErrorStream(true).start(); p.outputStream.use { it.write(s.demande.toByteArray()) }
                p.inputStream.bufferedReader().forEachLine { l -> FluxClaude.lire(l).forEach { b.s.sessions.recevoir(s, it) } }; f.delete(); m.delete(); b.s.sessions.conclure(s, "code-${p.waitFor()}") } } } })
        try { runBlocking { b.s.reglages.changer { it.copy(identite = Identite(nom = "Essai"), identiteConfirmee = true) }; val v = Video("v", "Mes copies décident ce qu'on grave sous mon socle", etape = Etape.TOURNAGE, enjeu = "Je dois accrocher leur phrase telle quelle, même si elle me vexe.", format = "9:16", creeLe = 0, majLe = 0); b.base.mettre(v)
            val fin = System.nanoTime() + 240_000_000_000L; val suivi = ArrayList<String>(); var n = 0
            val roles = mapOf(Etape.TOURNAGE to Role.TOURNAGE, Etape.DERUSHAGE to Role.DERUSHAGE, Etape.MONTAGE to Role.SCRIPT, Etape.SCRIPT to Role.RELECTURE); var i: Issue? = null
            while (n++ < 6 && System.nanoTime() < fin) { val w = b.base.video("v")!!; val role = roles[w.etape] ?: break; i = withTimeoutOrNull(150_000) { b.s.regie.session(role, w) }; suivi += "$role ${i?.motif} ${i?.detail?.take(60)} -> ${b.base.video("v")!!.etape}"; if (i?.motif != Motif.FINI || System.getenv("PLATEAU_SEUL") != null) break }; delay(300)
            File(sortie!!).writeText(suivi.joinToString("\n") + "\n\n" + b.base.phrases("v").joinToString("\n") { "${it.qui.ifEmpty { "ELLE" }} (${it.humeur}) ${it.texte}" } + "\n\n" + b.s.tournage.enTexte("v") + "\n\nJOURNAL\n" + b.base.pensees(0, Long.MAX_VALUE).joinToString("\n") { "${it.genre} : ${it.texte}" }) } } finally { b.fermer() } }
}
