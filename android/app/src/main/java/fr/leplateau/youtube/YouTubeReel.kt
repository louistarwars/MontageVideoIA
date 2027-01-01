package fr.leplateau.youtube

import fr.leplateau.coeur.*
import fr.leplateau.donnees.Commentaire
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

/** Client REST direct. `jeton(renouveler)` fournit un accès de courte durée, jamais écrit sur le disque ni dans les logs. */
class YouTubeReel(
    private val jeton: suspend (Boolean) -> String,
    private val payer: suspend (Int) -> Unit,
    private val api: String = "https://www.googleapis.com/youtube/v3",
    private val envoi: String = "https://www.googleapis.com/upload/youtube/v3",
    private val analytics: String = "https://youtubeanalytics.googleapis.com/v2",
    /** Chaîne validée par l'humain. Vide : aucune ne l'est encore, rien ne part. Null : pas de contrôle. */
    private val attendue: () -> String? = { null },
) : YouTube {
    private class Rep(val code: Int, val corps: String, val entetes: (String) -> String?)

    @Volatile private var verifie = ""
    /** Un compte Google peut avoir plusieurs chaînes : à chaque nouveau jeton, on s'assure que c'est toujours la bonne. */
    private suspend fun acces(renouveler: Boolean, libre: Boolean): String {
        val a = attendue() ?: return jeton(renouveler)
        if (a.isEmpty()) { if (libre) return jeton(renouveler); throw ErreurYoutube(Panne.JETON, "confirme d'abord quelle est la bonne chaîne, dans l'installation, « Connecter YouTube »") }
        val j = jeton(renouveler); if (verifie == "$a $j") return j
        payer(1); val r = un("GET", "$api/channels${q("part" to "id,snippet", "mine" to true)}", null, null, emptyMap(), j)
        if (r.code == 401 && !renouveler) return j // l'appel suivant échouera aussi, et renouvellera le jeton
        if (r.code >= 300) throw erreur(r)
        val c = lireObjet(r.corps)?.objets("items")?.firstOrNull()
        if (c?.txt("id") != a) throw ErreurYoutube(Panne.JETON, "Google a ouvert une autre chaîne (« ${c?.obj("snippet")?.txt("title") ?: "aucune"} ») que celle que tu as validée. Je n'ai touché à rien")
        verifie = "$a $j"; return j
    }

    private suspend fun appel(methode: String, url: String, cout: Int, type: String? = null, corps: ByteArray? = null, entetes: Map<String, String> = emptyMap(), brut: Boolean = false, libre: Boolean = false): Rep {
        payer(cout)
        repeat(2) { essai ->
            val r = un(methode, url, type, corps, entetes, acces(essai > 0, libre))
            if (r.code == 401 && essai == 0) return@repeat
            if (!brut && r.code >= 300) throw erreur(r)
            return r
        }
        throw ErreurYoutube(Panne.JETON, "Google refuse la connexion : reconnecte la chaîne")
    }

    private suspend fun un(methode: String, url: String, type: String?, corps: ByteArray?, entetes: Map<String, String>, jeton: String) = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = methode; c.connectTimeout = 20_000; c.readTimeout = 60_000; c.instanceFollowRedirects = false
            c.setRequestProperty("Authorization", "Bearer $jeton"); entetes.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (corps != null) { c.doOutput = true; type?.let { c.setRequestProperty("Content-Type", it) }; c.setFixedLengthStreamingMode(corps.size); c.outputStream.use { it.write(corps) } }
            val code = c.responseCode
            val t = (if (code < 400) runCatching { c.inputStream }.getOrNull() else c.errorStream)?.use { String(it.readBytes()) }.orEmpty()
            Rep(code, t) { c.getHeaderField(it) }
        } catch (e: IOException) { throw ErreurYoutube(Panne.RESEAU, "réseau indisponible") } finally { c.disconnect() }
    }

    private fun erreur(r: Rep): ErreurYoutube {
        val e = lireObjet(r.corps)?.obj("error"); val raison = e?.objets("errors")?.firstOrNull()?.txt("reason").orEmpty(); val m = e?.txt("message")?.replace(Regex("<[^>]*>"), "")?.take(200).orEmpty()
        val p = when {
            raison in setOf("quotaExceeded", "dailyLimitExceeded", "uploadLimitExceeded") -> Panne.QUOTA
            r.code >= 500 || r.code == 429 || raison in setOf("rateLimitExceeded", "userRateLimitExceeded") -> Panne.RESEAU
            r.code == 401 || raison in setOf("authError", "insufficientPermissions") -> Panne.JETON
            r.code == 404 -> Panne.INTROUVABLE
            else -> Panne.REFUS
        }
        return ErreurYoutube(p, "YouTube (${r.code} $raison) $m".trim())
    }

    private fun q(vararg p: Pair<String, Any?>) = p.filter { it.second != null }.joinToString("&", "?") { "${it.first}=${URLEncoder.encode(it.second.toString(), "UTF-8")}" }
    private suspend fun lire(chemin: String, cout: Int, vararg p: Pair<String, Any?>) = lireObjet(appel("GET", "$api/$chemin${q(*p)}", cout).corps) ?: throw ErreurYoutube(Panne.RESEAU, "réponse illisible")
    private suspend fun ecrire(methode: String, chemin: String, part: String, o: JsonObject, cout: Int = 50) = lireObjet(appel(methode, "$api/$chemin${q("part" to part)}", cout, "application/json; charset=utf-8", o.toString().toByteArray()).corps) ?: JsonObject(emptyMap())

    override suspend fun chaine(): Chaine {
        val c = lireObjet(appel("GET", "$api/channels${q("part" to "snippet,contentDetails,brandingSettings,statistics", "mine" to true)}", 1, libre = true).corps).orEmpty().let(::JsonObject).objets("items").firstOrNull() ?: throw ErreurYoutube(Panne.REFUS, "ce compte Google n'a pas de chaîne YouTube")
        return Chaine(c.txt("id")!!, c.obj("snippet")?.txt("title").orEmpty(), c.obj("brandingSettings")?.obj("channel")?.txt("description").orEmpty(), c.obj("contentDetails")?.obj("relatedPlaylists")?.txt("uploads").orEmpty(), c.obj("statistics")?.lng("subscriberCount") ?: 0)
    }

    private fun JsonObjectBuilder.fiche(f: Fiche) = putJsonObject("snippet") {
        put("title", titreSur(f.titre)); put("description", texteSur(f.description, 4900)); put("categoryId", "27"); put("defaultLanguage", "fr"); put("defaultAudioLanguage", "fr")
        putJsonArray("tags") { (limiterTags(f.motsCles) + f.marque).forEach { add(it) } }
    }
    private fun JsonObjectBuilder.statut(publierLe: Long?) = putJsonObject("status") {
        put("privacyStatus", "private"); publierLe?.let { put("publishAt", Instant.ofEpochMilli(it).toString()) }
        put("selfDeclaredMadeForKids", false); put("containsSyntheticMedia", true); put("embeddable", true); put("license", "youtube"); put("publicStatsViewable", true)
    }

    override suspend fun ouvrirEnvoi(f: Fiche, taille: Long): String {
        val o = buildJsonObject { fiche(f); statut(null); putJsonObject("paidProductPlacementDetails") { put("hasPaidProductPlacement", false) } }
        // Les envois ont leur propre réserve de quota (100 par jour) : coût 0 sur la réserve commune.
        val r = appel("POST", "$envoi/videos${q("uploadType" to "resumable", "part" to "snippet,status,paidProductPlacementDetails")}", 0, "application/json; charset=utf-8", o.toString().toByteArray(), mapOf("X-Upload-Content-Length" to "$taille", "X-Upload-Content-Type" to "video/mp4"))
        val u = r.entetes("Location") ?: throw ErreurYoutube(Panne.RESEAU, "YouTube n'a pas ouvert l'envoi")
        if (!hoteSur(u)) throw ErreurYoutube(Panne.REFUS, "adresse d'envoi inattendue"); return u
    }
    private fun hoteSur(u: String) = envoi.startsWith("http://127.0.0.1") || URL(u).let { it.protocol == "https" && (it.host.endsWith(".googleapis.com")) }

    override suspend fun etatEnvoi(uri: String, taille: Long): Reprise {
        val r = appel("PUT", uri, 0, null, ByteArray(0), mapOf("Content-Range" to "bytes */$taille"), brut = true)
        return when (r.code) {
            200, 201 -> Reprise.Terminee(lireObjet(r.corps)?.txt("id") ?: throw ErreurYoutube(Panne.RESEAU, "réponse d'envoi illisible"))
            308 -> Reprise.Octets(r.entetes("Range")?.substringAfterLast('-')?.toLongOrNull()?.plus(1) ?: 0)
            404, 410 -> Reprise.Expiree
            else -> throw erreur(r)
        }
    }

    override suspend fun envoyer(uri: String, fichier: File, depuis: Long, avance: suspend (Long) -> Unit): String {
        val total = fichier.length(); var pos = depuis; val bloc = ByteArray(4 * 1024 * 1024)
        while (pos < total) {
            currentCoroutineContext().ensureActive()
            val n = minOf(bloc.size.toLong(), total - pos).toInt(); RandomAccessFile(fichier, "r").use { it.seek(pos); it.readFully(bloc, 0, n) }
            val r = appel("PUT", uri, 0, "video/mp4", if (n == bloc.size) bloc else bloc.copyOf(n), mapOf("Content-Range" to "bytes $pos-${pos + n - 1}/$total"), brut = true)
            when (r.code) {
                200, 201 -> return lireObjet(r.corps)?.txt("id") ?: throw ErreurYoutube(Panne.RESEAU, "réponse d'envoi illisible")
                308 -> { pos = r.entetes("Range")?.substringAfterLast('-')?.toLongOrNull()?.plus(1) ?: 0; avance(pos) }
                else -> throw erreur(r)
            }
        }
        return (etatEnvoi(uri, total) as? Reprise.Terminee)?.videoId ?: throw ErreurYoutube(Panne.RESEAU, "envoi non confirmé")
    }

    override suspend fun chercherParMarque(marque: String) = recentes().find { marque in (it.obj("snippet")?.textes("tags") ?: emptyList()) }?.txt("id")
    override suspend fun chercherParTitre(titre: String): List<String> { fun n(s: String?) = s.orEmpty().lowercase().filter { it.isLetterOrDigit() }
        return recentes().filter { n(it.obj("snippet")?.txt("title")) == n(titreSur(titre)) }.sortedByDescending { it.obj("snippet")?.txt("publishedAt").orEmpty() }.mapNotNull { it.txt("id") } }
    private suspend fun recentes(): List<JsonObject> {
        val ids = lire("playlistItems", 1, "part" to "contentDetails", "playlistId" to chaine().uploads, "maxResults" to 50).objets("items").mapNotNull { it.obj("contentDetails")?.txt("videoId") }
        return if (ids.isEmpty()) emptyList() else lire("videos", 1, "part" to "snippet", "id" to ids.joinToString(",")).objets("items")
    }

    override suspend fun miniature(id: String, jpeg: ByteArray) { appel("POST", "$envoi/thumbnails/set${q("videoId" to id, "uploadType" to "media")}", 50, "image/jpeg", jpeg) }

    override suspend fun sousTitres(id: String, srt: String) {
        val l = "plateau${System.nanoTime()}"; val meta = buildJsonObject { putJsonObject("snippet") { put("videoId", id); put("language", "fr"); put("name", "") } }
        val b = "--$l\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$l\r\nContent-Type: application/octet-stream\r\n\r\n$srt\r\n--$l--\r\n"
        appel("POST", "$envoi/captions${q("part" to "snippet", "uploadType" to "multipart")}", 400, "multipart/related; boundary=$l", b.toByteArray())
    }

    override suspend fun programmer(id: String, publierLe: Long?) { ecrire("PUT", "videos", "status", buildJsonObject { put("id", id); statut(publierLe) }) }

    override suspend fun etats(ids: List<String>) = ids.chunked(50).flatMap { l -> lire("videos", 1, "part" to "status,statistics", "id" to l.joinToString(","), "maxResults" to 50).objets("items").map { v ->
        val s = v.obj("statistics"); EtatVideo(v.txt("id")!!, v.obj("status")?.txt("privacyStatus").orEmpty(), v.obj("status")?.txt("publishAt")?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }, s?.lng("viewCount") ?: 0, s?.lng("likeCount") ?: 0, s?.lng("commentCount") ?: 0) } }

    override suspend fun modifier(id: String, f: Fiche) { ecrire("PUT", "videos", "snippet", buildJsonObject { put("id", id); fiche(f) }) }

    override suspend fun playlist(nom: String, videoId: String) {
        val l = lire("playlists", 1, "part" to "snippet", "mine" to true, "maxResults" to 50).objets("items").find { it.obj("snippet")?.txt("title").equals(nom, true) }?.txt("id")
            ?: ecrire("POST", "playlists", "snippet,status", buildJsonObject { putJsonObject("snippet") { put("title", titreSur(nom)) }; putJsonObject("status") { put("privacyStatus", "public") } }).txt("id") ?: return
        val deja = lire("playlistItems", 1, "part" to "id", "playlistId" to l, "videoId" to videoId).objets("items").isNotEmpty()
        if (!deja) ecrire("POST", "playlistItems", "snippet", buildJsonObject { putJsonObject("snippet") { put("playlistId", l); putJsonObject("resourceId") { put("kind", "youtube#video"); put("videoId", videoId) } } })
    }

    override suspend fun commentaires(chaineId: String): List<Commentaire> {
        val out = ArrayList<Commentaire>()
        fun un(o: JsonObject, fil: String, video: String) { val s = o.obj("snippet") ?: return; if (s.obj("authorChannelId")?.txt("value") == chaineId) return
            out += Commentaire(o.txt("id")!!, fil, video, s.txt("authorDisplayName").orEmpty().take(80), s.txt("textOriginal") ?: s.txt("textDisplay").orEmpty(), runCatching { Instant.parse(s.txt("publishedAt")).toEpochMilli() }.getOrDefault(0), auteurId = s.obj("authorChannelId")?.txt("value").orEmpty(), image = s.txt("imageUrl")) }
        lire("commentThreads", 1, "part" to "snippet,replies", "allThreadsRelatedToChannelId" to chaineId, "order" to "time", "maxResults" to 100, "textFormat" to "plainText").objets("items").forEach { f ->
            val s = f.obj("snippet") ?: return@forEach; val fil = f.txt("id")!!; val v = s.txt("videoId").orEmpty(); s.obj("topLevelComment")?.let { un(it, fil, v) }
            // Dans un fil, on ne suit que les réponses adressées à la chaîne : celles qui viennent après une de nos réponses.
            val rep = f.obj("replies")?.objets("comments").orEmpty().sortedBy { it.obj("snippet")?.txt("publishedAt") }; val nous = rep.indexOfFirst { it.obj("snippet")?.obj("authorChannelId")?.txt("value") == chaineId }
            if (nous >= 0) rep.drop(nous + 1).forEach { un(it, fil, v) }
        }
        return out
    }

    override suspend fun repondre(filId: String, texte: String) = ecrire("POST", "comments", "snippet", buildJsonObject { putJsonObject("snippet") { put("parentId", filId); put("textOriginal", texte) } }).txt("id").orEmpty()
    override suspend fun supprimer(commentaireId: String) { appel("DELETE", "$api/comments${q("id" to commentaireId)}", 50) }
    override suspend fun masquer(commentaireId: String) { appel("POST", "$api/comments/setModerationStatus${q("id" to commentaireId, "moderationStatus" to "rejected")}", 50, "application/json", ByteArray(0)) }

    override suspend fun majChaine(id: String, description: String, motsCles: String) {
        // L'API efface tout champ omis : on relit, on complète, on renvoie.
        val b = lire("channels", 1, "part" to "brandingSettings", "id" to id).objets("items").firstOrNull()?.obj("brandingSettings")?.obj("channel") ?: JsonObject(emptyMap())
        val c = JsonObject(b.filterKeys { it in setOf("country", "defaultLanguage", "trackingAnalyticsAccountId", "unsubscribedTrailer") } + mapOf("description" to JsonPrimitive(texteSur(description, 1000)), "keywords" to JsonPrimitive(motsCles.take(500)), "defaultLanguage" to JsonPrimitive("fr")))
        ecrire("PUT", "channels", "brandingSettings", buildJsonObject { put("id", id); putJsonObject("brandingSettings") { put("channel", c) } })
    }
    override suspend fun banniere(jpeg: ByteArray) {
        val u = lireObjet(appel("POST", "$envoi/channelBanners/insert${q("uploadType" to "media")}", 50, "image/jpeg", jpeg).corps)?.txt("url") ?: return
        // La doc dit que l'envoi suffit ; ce second appel couvre l'ancien comportement et n'est pas bloquant.
        runCatching { ecrire("PUT", "channels", "brandingSettings", buildJsonObject { put("id", chaine().id); putJsonObject("brandingSettings") { putJsonObject("image") { put("bannerExternalUrl", u) } } }) }
    }

    override suspend fun analyses(debut: String, fin: String): Map<String, Analyse> {
        val o = lireObjet(appel("GET", "$analytics/reports${q("ids" to "channel==MINE", "startDate" to debut, "endDate" to fin, "metrics" to "views,averageViewDuration,averageViewPercentage,subscribersGained", "dimensions" to "video", "sort" to "-views", "maxResults" to 50)}", 0).corps) ?: return emptyMap()
        return o.liste("rows").mapNotNull { r -> (r as? JsonArray)?.map { (it as JsonPrimitive).content } }.filter { it.size >= 5 }.associate { it[0] to Analyse(it[2].toDoubleOrNull() ?: 0.0, it[3].toDoubleOrNull() ?: 0.0, it[4].toDoubleOrNull()?.toLong() ?: 0) }
    }

    override suspend fun titresRecents(pseudos: List<String>) = pseudos.take(15).mapNotNull { p ->
        try {
            val u = lire("channels", 1, "part" to "contentDetails", "forHandle" to p).objets("items").firstOrNull()?.obj("contentDetails")?.obj("relatedPlaylists")?.txt("uploads") ?: return@mapNotNull null
            lire("playlistItems", 1, "part" to "snippet", "playlistId" to u, "maxResults" to 5).objets("items").mapNotNull { it.obj("snippet")?.txt("title") }.filter { it != "Private video" && it != "Deleted video" }.firstOrNull()
        } catch (e: ErreurYoutube) { if (e.panne != Panne.INTROUVABLE && e.panne != Panne.REFUS) throw e; null }
    }
    override suspend fun commenter(videoId: String, texte: String) = ecrire("POST", "commentThreads", "snippet", buildJsonObject { putJsonObject("snippet") { put("videoId", videoId); putJsonObject("topLevelComment") { putJsonObject("snippet") { put("textOriginal", texte) } } } }).txt("id").orEmpty()
    override suspend fun image(url: String): ByteArray? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val u = java.net.URL(url); if (u.protocol != "https" || HOTES_IMAGES.none { u.host == it || u.host.endsWith(".$it") }) return@withContext null
        val c = (u.openConnection() as java.net.HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 20_000; instanceFollowRedirects = false }
        val b = try { if (c.responseCode != 200) return@withContext null; c.inputStream.use { e -> val o = java.io.ByteArrayOutputStream(); val t = ByteArray(16_384); while (o.size() < 8_000_000) { val n = e.read(t); if (n < 0) break; o.write(t, 0, n) }; o.toByteArray() } } finally { c.disconnect() }
        // Réencodée en petit : rien du fichier d'origine ne passe tel quel.
        val d = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size, d); if (d.outWidth !in 1..12_000 || d.outHeight !in 1..12_000) return@withContext null
        val p = android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(d.outWidth, d.outHeight) / 700) }) ?: return@withContext null
        java.io.ByteArrayOutputStream().also { p.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
    }
    override suspend fun retention(id: String, debut: String, fin: String): List<Pair<Double, Double>> {
        val o = lireObjet(appel("GET", "$analytics/reports${q("ids" to "channel==MINE", "startDate" to debut, "endDate" to fin, "metrics" to "audienceWatchRatio", "dimensions" to "elapsedVideoTimeRatio", "filters" to "video==$id")}", 0).corps) ?: return emptyList()
        return o.liste("rows").mapNotNull { x -> (x as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull } }.filter { it.size >= 2 }.map { it[0] to it[1] }
    }

    override suspend fun publierPost(chaineId: String, texte: String) = ecrire("POST", "posts", "id,snippet", buildJsonObject { putJsonObject("snippet") { put("channelId", chaineId); put("textDisplay", texte.take(10_000)) } }, 1).txt("id").orEmpty()

    companion object {
        private val HOTES_IMAGES = listOf("ggpht.com", "googleusercontent.com", "ytimg.com")
        // YouTube refuse les chevrons dans titres et descriptions.
        fun titreSur(s: String) = s.replace('<', '‹').replace('>', '›').replace('\n', ' ').trim().take(100)
        fun texteSur(s: String, max: Int): String { val t = s.replace('<', '‹').replace('>', '›').trim(); var n = t.length; while (t.substring(0, n).toByteArray().size > max) n -= 10; return t.substring(0, n) }
        fun limiterTags(l: List<String>): List<String> { var c = 40; return l.map { it.trim().replace(Regex("[<>,\"]"), "") }.filter { it.isNotEmpty() }.distinct().takeWhile { c += it.length + 3; c < 480 } }
    }
}
