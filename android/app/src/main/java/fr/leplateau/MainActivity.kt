package fr.leplateau

import android.content.*
import android.net.Uri
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import fr.leplateau.ui.Racine
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    val ecran = mutableStateOf<String?>(null)
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); enableEdgeToEdge(); if (b == null) lire(intent)
        setContent { Racine(App.instance.studio, ecran) }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); lire(i) }
    private fun lire(i: Intent) { val e = i.getStringExtra("ecran") ?: return; if (e == "post") lifecycleScope.launch { publierPost(i.getLongExtra("post", 0)) } else ecran.value = if (e == "video") "video:" + i.getStringExtra("video") else e }
    /** Copie le post et ouvre YouTube : le dernier geste reste humain. */
    suspend fun publierPost(id: Long) {
        val s = App.instance.studio; val p = s.base.post(id) ?: return
        copier("Post", p.texte); p.image?.let { Partage.galerie(this, File(it), "post-$id.jpg", "image/jpeg") }
        s.base.mettre(p.copy(etat = "ouvert")); Notifs.fermer(this, "post-$id")
        ouvrir(if (s.reglages.v.chaineId.startsWith("UC") && s.reglages.v.chaineId != "UC-simulation") "https://www.youtube.com/channel/${s.reglages.v.chaineId}/community" else "https://www.youtube.com/")
    }
}
/** Ouvre l'app YouTube avec le fichier ; titre et description attendent dans le presse-papiers. */
/** YouTube lit mal les fichiers privés d'une autre app : on lui donne la copie de la galerie. */
suspend fun Context.partagerVideo(v: fr.leplateau.donnees.Video, description: String) {
    val f = File(v.fichier ?: return); val u = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Partage.galerie(this@partagerVideo, f, v.id + ".mp4", "video/mp4") } ?: Partage.uri(this, f)
    copier("Description", description); val i = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_TITLE, v.titre).putExtra(Intent.EXTRA_SUBJECT, v.titre).putExtra(Intent.EXTRA_TEXT, description).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(v.titre, u) }
    runCatching { startActivity(Intent(i).setPackage("com.google.android.youtube")) }.recoverCatching { startActivity(Intent.createChooser(i, "Poster la vidéo")) }.onFailure { android.widget.Toast.makeText(this, "Impossible d'ouvrir YouTube. La vidéo est dans ta galerie, dossier Films/Le Plateau.", android.widget.Toast.LENGTH_LONG).show() }
}
fun Context.copier(nom: String, t: String) = getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(nom, t))
fun Context.ouvrir(u: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { android.widget.Toast.makeText(this, "Aucune app pour ouvrir ce lien", android.widget.Toast.LENGTH_LONG).show() } }
