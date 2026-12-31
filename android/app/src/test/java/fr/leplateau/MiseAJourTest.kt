package fr.leplateau
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import fr.leplateau.cerveau.Role
import fr.leplateau.donnees.*
import fr.leplateau.ui.Racine
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Installer la 2.0 par-dessus la 1.8 : rien ne se perd, et les écrans de la refonte s'ouvrent. */
@RunWith(RobolectricTestRunner::class)
class MiseAJourTest {
    @get:Rule val ecran = createComposeRule()

    @Test fun `la base de la 1_8 s ouvre et garde ses lignes`() { val ctx = ApplicationProvider.getApplicationContext<Context>(); val f = ctx.getDatabasePath("ancienne.db"); f.parentFile!!.mkdirs(); f.delete()
        val sch = Json.parseToJsonElement(File("schemas/fr.leplateau.donnees.Base/1.json").readText()).jsonObject["database"]!!.jsonObject; val tables = sch["entities"]!!.jsonArray.map { it.jsonObject }
        SQLiteDatabase.openOrCreateDatabase(f, null).use { d ->
            for (e in tables) { val n = e["tableName"]!!.jsonPrimitive.content; d.execSQL(e["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", n)); e["indices"]?.jsonArray?.forEach { i -> d.execSQL(i.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", n)) }
                // Une ligne dans chaque table, avec une valeur dans chaque colonne obligatoire.
                val cs = e["fields"]!!.jsonArray.map { it.jsonObject }.filter { it["notNull"]?.jsonPrimitive?.booleanOrNull == true }
                d.execSQL("INSERT INTO `$n` (${cs.joinToString { "`${it["columnName"]!!.jsonPrimitive.content}`" }}) VALUES (${cs.joinToString { c -> val nom = c["columnName"]!!.jsonPrimitive.content; when { c["affinity"]!!.jsonPrimitive.content != "TEXT" -> "1"; nom == "etape" -> "'PUBLIEE'"; else -> "'x'" } }})") }
            sch["setupQueries"]!!.jsonArray.forEach { d.execSQL(it.jsonPrimitive.content) }; d.version = 1 }
        val db = Room.databaseBuilder(ctx, Base::class.java, "ancienne.db").build()
        try { runBlocking { val v = db.acces().videos().single(); assertEquals("x", v.titre); assertEquals(Etape.PUBLIEE, v.etape); assertFalse(v.pilote); assertEquals("", v.formule); assertEquals("x", db.acces().phrases("x").single().texte); assertEquals(0, db.acces().rushes("x").size) }
            for (e in tables) { val n = e["tableName"]!!.jsonPrimitive.content; db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$n`").use { it.moveToFirst(); assertEquals(n, 1, it.getInt(0)) } } } finally { db.close() } }

    @Test fun `les ecrans de la refonte`() { val b = Banc(); try {
        b.s.reglages.changer { it.copy(cerveauDemo = false, refonte = true, installationFinie = true, identiteConfirmee = true, identite = Identite(nom = "Pli", codeAvatar = "x", codeBanniere = "x")) }
        runBlocking { b.base.mettre(Video("p1", "Mon premier pilote", etape = Etape.PRIVEE, pilote = true, formule = "Format A", enjeu = "Tenir une nuit", creeLe = 1, majLe = 1)); b.base.ajouter(Rush(0, "p1", b.horloge.t, "copie", "Clou", "Je mens.")); b.s.regie.ecrireLettre("Salut, moi c'est l'humain.") }
        ecran.mainClock.autoAdvance = false; ecran.setContent { Racine(b.s, mutableStateOf(null)) }; fun t() { ecran.mainClock.advanceTimeBy(900); ecran.waitForIdle() }; t()
        fun vers(m: SemanticsMatcher): SemanticsNodeInteraction { ecran.mainClock.autoAdvance = true; ecran.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(m); ecran.mainClock.autoAdvance = false; t(); return ecran.onNode(m) }
        vers(hasText("Lancer sa renaissance")).assertIsDisplayed()
        for (p in listOf(Phase.RENAISSANCE to "Elle est en train de renaître", Phase.PILOTES to "Elle prépare sa première vidéo et trois pilotes", Phase.AVIS to "Envoyer et relancer les sorties", Phase.SUITE to "Elle lit ta lettre")) { b.s.reglages.changer { it.copy(phase = p.first) }; t(); ecran.onNodeWithText(p.second).assertExists() }
        b.s.reglages.changer { it.copy(phase = Phase.AVIS) }; t(); ecran.waitUntil(5000) { t(); ecran.onAllNodesWithText("Mon premier pilote").fetchSemanticsNodes().isNotEmpty() }; vers(hasText("Mon premier pilote")).performClick(); t()
        ecran.waitUntil(5000) { t(); ecran.onAllNodesWithText("Lire les 1 rushes bruts").fetchSemanticsNodes().isNotEmpty() }; vers(hasText("Lire les 1 rushes bruts")).performClick(); t(); vers(hasText("Je mens.")).assertExists(); ecran.onNodeWithText("Programmer la sortie").assertDoesNotExist(); vers(hasContentDescription("Retour")).performClick(); t()
        ecran.onNodeWithText("Communauté").performClick(); t(); ecran.onNodeWithText("Boîte aux lettres").performClick(); ecran.waitUntil(5000) { t(); ecran.onAllNodesWithText("Salut, moi c'est l'humain.").fetchSemanticsNodes().isNotEmpty() }; ecran.onNodeWithText("Votes et défis").performClick(); t(); ecran.onNodeWithText("Rien en cours").assertExists()
        ecran.onNodeWithText("Carnet").performClick(); t(); ecran.onNodeWithText("Ses idées").performClick(); t(); ecran.onNodeWithText("La table est vide").assertExists(); ecran.onNodeWithText("Sa voix").performClick(); t(); ecran.onNodeWithText("Pas encore d'essais").assertExists()
        ecran.onNodeWithText("Stats").performClick(); t(); ecran.onNodeWithText("Sa quête").assertExists()
    } finally { b.fermer() } }
}
