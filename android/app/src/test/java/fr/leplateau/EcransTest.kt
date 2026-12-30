package fr.leplateau
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import fr.leplateau.donnees.*
import fr.leplateau.regie.Activite
import fr.leplateau.ui.Racine
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Ce que l'humain doit toujours pouvoir atteindre. */
@RunWith(RobolectricTestRunner::class)
class EcransTest {
    @get:Rule val ecran = createComposeRule()

    @Test fun `passer au reel en plein travail garde identite et reglages`() { val b = Banc(); try {
        b.s.reglages.changer { it.copy(cerveauDemo = false, installationFinie = true, identiteConfirmee = true, identite = Identite(nom = "Pli", pseudo = "pli", codeAvatar = "x", codeBanniere = "x")) }
        ecran.mainClock.autoAdvance = false
        ecran.setContent { Racine(b.s, mutableStateOf(null)) }; ecran.mainClock.advanceTimeBy(500)
        ecran.onNodeWithContentDescription("Réglages").assertExists()
        b.s.regie.activite.value = Activite("Dessin des scènes", "Une vidéo", videoId = "v")
        runBlocking { b.s.regie.changerMode(ModeYoutube.PUBLIC) }; ecran.mainClock.advanceTimeBy(1500)
        ecran.onNodeWithText("Deux gestes à faire pour moi").assertExists(); ecran.onNodeWithText("Modifier la chaîne").assertExists()
        ecran.onNodeWithContentDescription("Réglages").performClick(); ecran.mainClock.advanceTimeBy(500)
        ecran.onNodeWithText("Pause : tout arrêter").assertExists(); ecran.onNodeWithText("Son identité").assertExists()
        ecran.onNodeWithContentDescription("Retour").performClick(); ecran.mainClock.advanceTimeBy(500); ecran.onNodeWithText("C'est fait").assertExists()
    } finally { b.fermer() } }
}
