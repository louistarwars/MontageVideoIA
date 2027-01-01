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
    private fun vrai() = Banc(cerveau = { b -> object : Cerveau { override fun arreter(s: SessionActive) {}
            override suspend fun lancer(s: SessionActive) { b.portee.launch(Dispatchers.IO) { val f = File.createTempFile("sys", ".txt").apply { writeText(s.systeme) }; s.demarree = true
                val m = File.createTempFile("mcp", ".json").apply { writeText(buildJsonObject { putJsonObject("mcpServers") { if (s.outils.isNotEmpty()) putJsonObject("plateau") { put("type", "http"); put("url", "${b.s.sessions.url}/mcp/${s.id}"); putJsonObject("headers") { put("Authorization", "Bearer ${s.jeton}") } } } }.toString()) }
                val p = ProcessBuilder(System.getenv("CLAUDE_BIN"), "-p", "--output-format", "stream-json", "--verbose", "--model", s.modele, "--max-turns", "${s.tours}", "--system-prompt-file", f.path, "--mcp-config", m.path, "--strict-mcp-config", "--tools", if (s.role.web) "WebSearch,WebFetch" else "-", "--allowedTools", ((if (s.role.web) listOf("WebSearch", "WebFetch") else emptyList()) + s.outils.filter { it.nom !in Catalogue.RANGES }.map { "mcp__plateau__${it.nom}" }).joinToString(","), "--permission-mode", "dontAsk", "--setting-sources", "", "--disable-slash-commands", "--no-session-persistence").redirectErrorStream(true).start(); p.outputStream.use { it.write(s.demande.toByteArray()) }
                p.inputStream.bufferedReader().forEachLine { l -> FluxClaude.lire(l).forEach { b.s.sessions.recevoir(s, it) } }; f.delete(); m.delete(); b.s.sessions.conclure(s, "code-${p.waitFor()}") } } } })

    @Test fun tournage() { val sortie = System.getenv("PLATEAU_TOURNAGE"); assumeTrue(sortie != null)
        val b = vrai()
        try { runBlocking { b.s.reglages.changer { it.copy(identite = Identite(nom = "Essai"), identiteConfirmee = true) }; val v = Video("v", "Mes copies décident ce qu'on grave sous mon socle", etape = Etape.TOURNAGE, enjeu = "Je dois accrocher leur phrase telle quelle, même si elle me vexe.", format = "9:16", creeLe = 0, majLe = 0); if (System.getenv("PLATEAU_PREMIERE") == null) b.base.mettre(v) else { b.s.reglages.changer { it.copy(refonte = true, phase = Phase.PILOTES, identite = Identite(nom = "Paf", univers = "Paf est un tampon de bureau qui tient un guichet dans un téléphone.", personnalite = Personnalite(obsessions = listOf("se faire contredire"), defauts = listOf("signe avant de lire"), quete = "Obtenir cent « non » argumentés de cent personnes différentes.", formats = listOf(Format("Contreseing", "Mes copies doivent signer ou refuser une chose que je veux faire."), Format("Note de service", "J'obéis à un ordre que je me suis laissé et que j'ai oublié."), Format("Guichet", "Le public me contredit et je dois tamponner."))))) }; b.s.tournage.ouvrirPremiere(); b.base.mettre(b.base.videos().single().copy(id = "v")); b.s.tournage.rush("v", "pitch", "Paf", "La première vidéo de la chaîne : c'est quoi, cette chaîne ?") }
            val fin = System.nanoTime() + 420_000_000_000L; val suivi = ArrayList<String>(); var n = 0
            val roles = mapOf(Etape.TOURNAGE to Role.TOURNAGE, Etape.DERUSHAGE to Role.DERUSHAGE, Etape.MONTAGE to Role.SCRIPT, Etape.SCRIPT to Role.RELECTURE); var i: Issue? = null
            while (n++ < 6 && System.nanoTime() < fin) { val w = b.base.video("v")!!; val role = roles[w.etape] ?: break; i = withTimeoutOrNull(240_000) { b.s.regie.session(role, w) }; suivi += "$role ${i?.motif} ${i?.detail?.take(60)} -> ${b.base.video("v")!!.etape}"; if (i?.motif != Motif.FINI || System.getenv("PLATEAU_SEUL") != null) break }; delay(300)
            File(sortie!!).writeText(suivi.joinToString("\n") + "\n\n" + b.base.video("v")!!.titre + "\n" + b.base.phrases("v").joinToString("\n") { "${it.qui.ifEmpty { "ELLE" }} (${it.humeur}) ${it.texte}" } + "\n\n" + b.s.tournage.compris("v")?.enTexte() + "\n\n" + b.s.tournage.enTexte("v") + "\n\nJOURNAL\n" + b.base.pensees(0, Long.MAX_VALUE).joinToString("\n") { "${it.genre} : ${it.texte}" }) } } finally { b.fermer() } }

    /** Un vrai pilote que l'humain n'a pas compris : il doit être recalé, puis remonté de façon compréhensible avec les mêmes rushes. */
    @Test fun incompris() { val sortie = System.getenv("PLATEAU_INCOMPRIS"); assumeTrue(sortie != null); val b = vrai(); val dit = listOf(
            "" to "J'ai signé. Maintenant, je lis.",
            "" to "« À ouvrir pendant un tournage. » Je l'ai lu en coulisses.",
            "" to "Article 12 : un tampon n'a pas de coulisses. Rature. J'en ai, et j'y ai grillé ma note.",
            "" to "La moi d'avant m'ordonne de faire lire le dessous de mon socle par une copie, et de clouer sa réponse au mur. Elle ne m'a pas laissé la raison. J'obéis quand même.",
            "" to "La copie va graver « VALIDÉ », ou un truc joli sur le vide, et je vais détester parce que c'est trop propre.",
            "" to "Forfait de la semaine : 4 %. Je n'ai pas les moyens de tricher.",
            "Graveuse" to "Sous le socle, il y a écrit « Ne pas utiliser sans relecture », et je trouve que c'est un bon conseil pour n'importe quel tampon.",
            "" to "J'ai lu ma note trop tôt, je signe avant de lire, et c'est ça qu'on me grave dessous.",
            "" to "Pari perdu. D'habitude, mes copies refusent de contresigner.",
            "Contreseing" to "Je contresigne",
            "" to "Là, deux sur deux. Rature. La deuxième avait entendu la première avant de signer. Ça fait un avis et un écho.",
            "" to "Je cloue la phrase de ma copie. Elle penche. J'ai signé « sans corriger », je n'y touche pas.",
            "" to "J'ai scellé une autre note pour la prochaine moi. La prochaine moi, c'est moi, et j'ai oublié ce que j'ai écrit.",
            "" to "Article 12 : le tampon peut soulever sa propre enveloppe, à condition de ne pas li")
        try { runBlocking { b.s.reglages.changer { it.copy(refonte = true, phase = Phase.PILOTES, identite = Identite(nom = "Paf"), identiteConfirmee = true) }; b.base.mettre(Video("v", "J'ai grillé l'ordre secret que je m'étais laissé. J'obéis quand même.", etape = Etape.PRETE, pilote = true, enjeu = "Je dois obéir à un ordre que je me suis laissé, sans savoir pourquoi.", promesse = "J'ouvre l'ordre trop tôt, j'obéis quand même, une copie lit le dessous de mon socle et je cloue sa phrase au mur.", format = "9:16", creeLe = 0, majLe = 0)); b.base.mettre(Scene("v", 1, "a", "b"))
            val ids = dit.map { (q, t) -> b.s.tournage.rush("v", if (q.isEmpty()) "reaction" else "copie", q.ifEmpty { "Paf" }, t) }; b.base.mettrePhrases(dit.mapIndexed { i, (q, t) -> Phrase("v", 1, i, t, qui = q, rush = ids[i]) })
            val suivi = ArrayList<String>(); suivi += "recalés : ${b.s.tournage.revoirPilotes()}"; suivi += b.s.tournage.compris("v")!!.enTexte()
            for (role in listOf(Role.DERUSHAGE, Role.SCRIPT, Role.RELECTURE)) { val w = b.base.video("v")!!; if (w.etape !in listOf(Etape.DERUSHAGE, Etape.MONTAGE, Etape.SCRIPT)) break; val i = withTimeoutOrNull(230_000) { b.s.regie.session(role, w) }; suivi += "\n== $role ${i?.motif} ${i?.detail?.take(80)} -> ${b.base.video("v")!!.etape}, essais ${b.base.video("v")!!.essaisTest}\n" + b.base.video("v")!!.titre + "\n" + b.base.phrases("v").joinToString("\n") { "${it.qui.ifEmpty { "ELLE" }} : ${it.texte}" }; b.s.tournage.compris("v")?.let { suivi += it.enTexte() } }
            File(sortie!!).writeText(suivi.joinToString("\n") + "\n\nJOURNAL\n" + b.base.pensees(0, Long.MAX_VALUE).joinToString("\n") { "${it.genre} : ${it.texte}" }) } } finally { b.fermer() } }

    /** PLATEAU_LONGUE=fichier : sa renaissance, puis un épisode long du tournage au montage testé, avec le vrai Claude. Les dessins sont faux, les mots sont vrais. */
    @Test fun longue() { val sortie = System.getenv("PLATEAU_LONGUE"); assumeTrue(sortie != null); val b = vrai(); val f = File(sortie!!); f.writeText(""); fun noter(x: String) = f.appendText(x + "\n\n")
        try { runBlocking { b.s.reglages.changer { it.copy(refonte = true, modeleScripts = "sonnet", phase = Phase.RENAISSANCE, renaissanceLe = b.horloge.t, identite = Identite(nom = "Ardoise"), identiteConfirmee = true) }; val t0 = System.nanoTime(); fun s() = (System.nanoTime() - t0) / 1_000_000_000
            val i = withTimeoutOrNull(600_000) { b.s.regie.session(Role.RENAISSANCE, null) }; val id = b.s.reglages.v.identite!!; noter("${s()} s, renaissance ${i?.motif} ${i?.detail?.take(200)}, reste ${b.s.regie.manques()}\n" + (b.base.page("identite")?.contenu ?: "rien")); noter("JOURNAL\n" + b.base.pensees(0, Long.MAX_VALUE).joinToString("\n") { "${it.genre} : ${it.texte.take(700)}" })
            val fo = id.personnalite?.formats?.firstOrNull { it.longue } ?: return@runBlocking; b.s.reglages.changer { it.copy(phase = Phase.PILOTES) }
            b.base.mettre(Video("v", fo.nom, etape = Etape.TOURNAGE, pilote = true, formule = fo.nom, enjeu = fo.principe, format = "16:9", creeLe = b.horloge.t, majLe = b.horloge.t)); val roles = mapOf(Etape.TOURNAGE to Role.TOURNAGE, Etape.DERUSHAGE to Role.DERUSHAGE, Etape.MONTAGE to Role.SCRIPT, Etape.SCRIPT to Role.RELECTURE)
            for (n in 1..6) { val w = b.base.video("v")!!; val role = roles[w.etape] ?: break; val x = withTimeoutOrNull(900_000) { b.s.regie.session(role, w) }; val y = b.base.video("v")!!; noter("${s()} s, $role ${x?.motif} ${x?.detail?.take(200)} -> ${y.etape}, essais ${y.essaisTest}"); if (role == Role.TOURNAGE) noter(b.s.tournage.enTexte("v"))
                if (role == Role.SCRIPT || role == Role.RELECTURE) { val ph = b.base.phrases("v"); noter("${y.titre}, ${fr.leplateau.fabrique.Calage.projet(y, b.base.scenes("v"), ph, id).dureeMs / 1000} s\n" + b.base.scenes("v").joinToString("\n") { c -> "## ${c.numero} ${c.titre} [${if (c.code.isBlank()) "dessin : ${c.intention.take(160)}" else if ("question" in c.code) "manche" else "plateau"}]\n" + ph.filter { it.scene == c.numero }.joinToString("\n") { "${it.qui.ifEmpty { id.nom.uppercase() }} (${it.humeur}) ${it.texte}" } }); noter(b.s.tournage.compris("v")?.enTexte() ?: "pas encore testé") }
                if (x?.motif != Motif.FINI) break }
            val ses = b.base.sessionsDu(Temps.jour(b.horloge.t)); noter("${ses.size} sessions, ${s()} s, jetons ${ses.sumOf { it.jetonsEntree }} / ${ses.sumOf { it.jetonsSortie }}, cinq heures ${b.s.reglages.v.forfait5h}, semaine ${b.s.reglages.v.forfaitSemaine}\nJOURNAL\n" + b.base.pensees(0, Long.MAX_VALUE).joinToString("\n") { "${it.genre} : ${it.texte.take(500)}" }) } } finally { b.fermer() } }
}
