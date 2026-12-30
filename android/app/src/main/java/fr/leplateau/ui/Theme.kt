package fr.leplateau.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import fr.leplateau.R
import fr.leplateau.donnees.Palette

/** Les couleurs de l'app sont celles que l'IA s'est choisies. */
class Couleurs(val fond: Color, val surface: Color, val texte: Color, val accent: Color, val accent2: Color, val doux: Color) {
    val discret = texte.copy(alpha = .68f)
    /** Encre lisible posée sur une couleur choisie par l'IA. */
    fun sur(c: Color): Color {
        fun k(a: Color) = (maxOf(a.luminance(), c.luminance()) + .05f) / (minOf(a.luminance(), c.luminance()) + .05f)
        return if (k(Color.White) >= k(Color(0xFF15101F))) Color.White else Color(0xFF15101F)
    }
}
fun Palette.couleurs(): Couleurs {
    fun c(h: String) = runCatching { Color(android.graphics.Color.parseColor(h)) }.getOrDefault(Color.Gray)
    return Couleurs(c(fond), c(surface), c(texte), c(accent), c(accent2), c(doux))
}
val LocalCouleurs = staticCompositionLocalOf { Palette().couleurs() }
val C @Composable get() = LocalCouleurs.current

val Titre = FontFamily(Font(R.font.titre, FontWeight.ExtraBold))
val Texte = FontFamily(Font(R.font.texte), Font(R.font.texte_gras, FontWeight.Bold))
object T {
    val affiche = TextStyle(fontFamily = Titre, fontSize = 36.sp, lineHeight = 38.sp, letterSpacing = (-.8).sp, fontWeight = FontWeight.ExtraBold)
    val titre = TextStyle(fontFamily = Titre, fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-.4).sp, fontWeight = FontWeight.ExtraBold)
    val sousTitre = TextStyle(fontFamily = Titre, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold)
    val parole = TextStyle(fontFamily = Texte, fontSize = 19.sp, lineHeight = 27.sp)
    val corps = TextStyle(fontFamily = Texte, fontSize = 16.sp, lineHeight = 23.sp)
    val gras = corps.copy(fontWeight = FontWeight.Bold)
    val petit = TextStyle(fontFamily = Texte, fontSize = 14.sp, lineHeight = 19.sp)
}

@Composable
fun PlateauTheme(p: Palette, contenu: @Composable () -> Unit) {
    val c = remember(p) { p.couleurs() }
    val clair = c.fond.luminance() > .4f
    val m = (if (clair) lightColorScheme() else darkColorScheme()).copy(primary = c.accent2, onPrimary = c.sur(c.accent2), secondary = c.accent, onSecondary = c.sur(c.accent), background = c.fond, onBackground = c.texte, surface = c.fond, onSurface = c.texte, surfaceVariant = c.doux, onSurfaceVariant = c.texte,
        surfaceContainer = c.surface, surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surface, secondaryContainer = c.doux, onSecondaryContainer = c.texte, outline = c.texte.copy(alpha = .4f), outlineVariant = c.doux)
    CompositionLocalProvider(LocalCouleurs provides c) { MaterialTheme(m, typography = Typography(bodyLarge = T.corps, bodyMedium = T.corps, labelLarge = T.gras, titleLarge = T.sousTitre, labelMedium = T.petit)) { CompositionLocalProvider(LocalContentColor provides c.texte, LocalTextStyle provides T.corps, content = contenu) } }
}

object Icones {
    private fun i(d: String) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).addPath(addPathNodes(d), fill = SolidColor(Color.Black)).build()
    val pause = i("M6,19h4V5H6zM14,5v14h4V5z"); val lecture = i("M8,5v14l11,-7z"); val coche = i("M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z")
    val croix = i("M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z"); val retour = i("M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20z")
    val reglages = i("M3,17v2h6v-2zM3,5v2h10V5zM13,21v-2h8v-2h-8v-2h-2v6zM7,9v2H3v2h4v2h2V9zM21,13v-2H11v2zM15,9h2V7h4V5h-4V3h-2z")
    val direct = i("M12,3a9,9 0,1 0,0.01 0zM12,5a7,7 0,1 1,-0.01 0zM12,8a4,4 0,1 0,0.01 0z"); val video = i("M17,10.5V7c0,-0.55 -0.45,-1 -1,-1H4c-0.55,0 -1,0.45 -1,1v10c0,0.55 0.45,1 1,1h12c0.55,0 1,-0.45 1,-1v-3.5l4,4v-11z")
    val bulle = i("M20,2H4c-1.1,0 -2,0.9 -2,2v18l4,-4h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2z"); val carnet = i("M18,2H6c-1.1,0 -2,0.9 -2,2v16c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM6,4h5v8l-2.5,-1.5L6,12z")
    val chiffres = i("M5,9.2h3V19H5zM10.6,5h2.8v14h-2.8zM16.2,13H19v6h-2.8z"); val copier = i("M16,1H4c-1.1,0 -2,0.9 -2,2v14h2V3h12zM19,5H8c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h11c1.1,0 2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2z")
}

@Composable fun Ligne(t: String, style: TextStyle = T.corps, couleur: Color = LocalContentColor.current, modifier: Modifier = Modifier, max: Int = Int.MAX_VALUE) = Text(t, modifier, color = couleur, style = style, maxLines = max, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
@Composable fun EnTete(t: String, modifier: Modifier = Modifier) = Ligne(t, T.titre, modifier = modifier.padding(top = 20.dp, bottom = 10.dp).semantics { heading() })

@Composable
fun Bouton(t: String, modifier: Modifier = Modifier, plein: Boolean = true, actif: Boolean = true, couleur: Color = C.accent2, icone: ImageVector? = null, clic: () -> Unit) {
    val fond by animateColorAsState(if (!actif) C.doux else if (plein) couleur else Color.Transparent, label = "f"); val encre = if (!actif) C.discret else if (plein) C.sur(couleur) else C.texte
    Row(modifier.heightIn(min = 50.dp).clip(RoundedCornerShape(14.dp)).background(fond).then(if (plein || !actif) Modifier else Modifier.border(1.5.dp, C.texte.copy(alpha = .35f), RoundedCornerShape(14.dp))).clickable(actif, role = Role.Button, onClick = clic).padding(horizontal = 18.dp, vertical = 12.dp),
        Arrangement.Center, Alignment.CenterVertically) { icone?.let { Icon(it, null, Modifier.size(20.dp), encre); Spacer(Modifier.width(8.dp)) }; Ligne(t, T.gras, encre) }
}
@Composable
fun Bascule(titre: String, detail: String?, coche: Boolean, actif: Boolean = true, change: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clickable(actif, role = Role.Switch) { change(!coche) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 14.dp)) { Ligne(titre, T.gras); detail?.let { Ligne(it, T.petit, C.discret) } }
    Switch(coche, null, enabled = actif, colors = SwitchDefaults.colors(checkedTrackColor = C.accent2, checkedThumbColor = C.sur(C.accent2), uncheckedTrackColor = C.surface, uncheckedBorderColor = C.texte.copy(alpha = .5f), uncheckedThumbColor = C.texte.copy(alpha = .6f))) }
@Composable
fun <X> Choix(titre: String, options: List<Pair<X, String>>, choisi: X, change: (X) -> Unit) = Column(Modifier.padding(vertical = 8.dp)) { Ligne(titre, T.gras); Spacer(Modifier.height(8.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { options.forEach { (x, l) -> val s = x == choisi
        Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(if (s) C.accent2 else C.surface).selectableRole(s) { change(x) }.padding(horizontal = 16.dp), Alignment.Center) { Ligne(l, T.gras, if (s) C.sur(C.accent2) else C.texte) } } } }
private fun Modifier.selectableRole(s: Boolean, clic: () -> Unit) = this.then(androidx.compose.ui.Modifier.selectable(s, role = Role.RadioButton, onClick = clic))
private fun Modifier.selectable(s: Boolean, role: Role, onClick: () -> Unit) = this.clickable(role = role, onClick = onClick).semantics { this[androidx.compose.ui.semantics.SemanticsProperties.Selected] = s }
@Composable
fun Compteur(titre: String, detail: String, v: Int, bornes: IntRange, pas: Int = 1, suffixe: String = "", change: (Int) -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 10.dp)) { Ligne(titre, T.gras); Ligne(detail, T.petit, C.discret) }
    @Composable fun b(s: String, nom: String, d: Int) = Box(Modifier.size(48.dp).clip(CircleShape).background(C.surface).clickable(v + d in bornes, nom, Role.Button) { change(v + d) }, Alignment.Center) { Ligne(s, T.sousTitre, if (v + d in bornes) C.texte else C.texte.copy(alpha = .3f)) }
    b("−", "Diminuer", -pas); Ligne("$v$suffixe", T.gras, modifier = Modifier.widthIn(min = 58.dp).wrapContentWidth(Alignment.CenterHorizontally)); b("+", "Augmenter", pas) }
@Composable
fun Panneau(modifier: Modifier = Modifier, fond: Color = C.surface, contenu: @Composable ColumnScope.() -> Unit) = CompositionLocalProvider(LocalContentColor provides if (fond == C.surface || fond == C.doux) C.texte else C.sur(fond)) { Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(fond).padding(18.dp), content = contenu) }
@Composable
fun Jauge(f: Float, modifier: Modifier = Modifier, couleur: Color = C.accent, piste: Color = C.doux) = Box(modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(piste)) { Box(Modifier.fillMaxHeight().fillMaxWidth(f.coerceIn(0f, 1f)).clip(CircleShape).background(couleur)) }
@Composable
fun Vide(titre: String, texte: String) = Column(Modifier.fillMaxWidth().padding(vertical = 40.dp)) { Ligne(titre, T.sousTitre); Spacer(Modifier.height(6.dp)); Ligne(texte, couleur = C.discret) }
