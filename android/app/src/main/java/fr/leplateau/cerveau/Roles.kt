package fr.leplateau.cerveau

import fr.leplateau.coeur.Outil
import kotlinx.serialization.json.*

/** Chaque session n'a que les outils de son rôle : une page web piégée lue pendant le script ne peut donc rien publier. */
enum class Role(val libelle: String, val web: Boolean, val tours: Int, val lourd: Boolean, val outils: List<String>) {
    ESSAI("Essai de liaison", false, 6, false, listOf("dire_bonjour")),
    NAISSANCE("Naissance", false, 40, true, listOf("lister_voix", "choisir_identite", "dessiner_avatar", "dessiner_banniere", "ecrire_carnet", "prevenir_mon_humain")),
    DECISION("Décision", false, 24, false, listOf("lire_carnet", "ecrire_carnet", "lire_stats", "creer_projet_video", "noter_decision_du_jour", "programmer_publication", "modifier_video", "gerer_playlists", "modifier_chaine", "preparer_post", "prevenir_mon_humain")),
    SCRIPT("Recherche et script", true, 30, true, listOf("lire_carnet", "ecrire_script", "prevenir_mon_humain")),
    RELECTURE("Relecture et voix", true, 22, true, listOf("ecrire_script", "generer_voix", "prevenir_mon_humain")),
    SCENES("Dessin des scènes", false, 30, true, listOf("ecrire_scene", "regarder_images", "prevenir_mon_humain")),
    APERCU("Visionnage de l'aperçu", false, 34, true, listOf("rendre_apercu", "regarder_images", "ecrire_scene", "valider_apercu", "prevenir_mon_humain")),
    FINITION("Finitions", false, 20, false, listOf("creer_miniature", "generer_musique", "modifier_video", "rendre_final", "ecrire_carnet", "prevenir_mon_humain")),
    COMMUNAUTE("Commentaires", false, 40, false, listOf("repondre", "ignorer", "masquer", "noter_idee", "prevenir_mon_humain")),
    BILAN("Bilan de la semaine", false, 18, false, listOf("lire_carnet", "ecrire_carnet", "lire_stats", "modifier_chaine", "gerer_playlists", "prevenir_mon_humain")),
}

object Catalogue {
    val POLICES = listOf("Bricolage Grotesque", "Atkinson Hyperlegible", "Inter", "Space Grotesk", "Fraunces", "JetBrains Mono", "Caveat", "Bebas Neue", "Archivo Black", "DM Serif Display")
    val CHOIX = listOf("publier", "commencer", "continuer", "jeter", "post", "rien")
    private class S { val p = LinkedHashMap<String, JsonObject>(); val r = ArrayList<String>()
        fun t(n: String, d: String, req: Boolean = true, choix: List<String>? = null) = f(n, req, buildJsonObject { put("type", "string"); put("description", d); choix?.let { c -> putJsonArray("enum") { c.forEach { add(it) } } } })
        fun e(n: String, d: String, req: Boolean = true) = f(n, req, buildJsonObject { put("type", "integer"); put("description", d) })
        fun x(n: String, d: String, req: Boolean = true) = f(n, req, buildJsonObject { put("type", "number"); put("description", d) })
        fun l(n: String, d: String, item: JsonObject, req: Boolean = true) = f(n, req, buildJsonObject { put("type", "array"); put("description", d); put("items", item) })
        fun f(n: String, req: Boolean, o: JsonObject) { p[n] = o; if (req) r += n } }
    private fun schema(b: S.() -> Unit): JsonObject { val s = S().apply(b); return buildJsonObject { put("type", "object"); put("properties", JsonObject(s.p)); putJsonArray("required") { s.r.forEach { add(it) } }; put("additionalProperties", false) } }
    private val texte = buildJsonObject { put("type", "string") }
    private fun o(n: String, d: String, b: S.() -> Unit = {}) = n to Outil(n, d, schema(b))

    val tous: Map<String, Outil> = mapOf(
        o("dire_bonjour", "Envoie un petit mot à l'application pour prouver que la liaison fonctionne.") { t("message", "Une phrase courte, en français.") },
        o("lister_voix", "Liste les voix françaises installées sur ce téléphone."),
        o("choisir_identite", "Fixe ton identité. À appeler une fois ta réflexion terminée ; tu peux rappeler l'outil pour corriger.") {
            l("concepts", "Au moins 5 concepts de chaîne vraiment différents que tu as envisagés, avec ta critique de chacun.", schema { t("idee", "Le concept"); t("critique", "Ce qui cloche ou ce qui te plaît") })
            t("nom", "Nom de la chaîne (30 caractères max)"); t("pseudo", "Identifiant @ sans le @ : 3 à 30 lettres sans accent, chiffres, points, tirets ou _"); t("sujet", "Ton sujet, en une ou deux phrases"); t("ton", "Ton ton"); t("public", "À qui tu parles"); t("univers", "Ton univers visuel, ta manière de mettre en scène")
            t("presentation", "Description de la chaîne (1000 caractères max). Dis clairement que tu es une IA."); t("mots_cles", "Mots-clés de la chaîne, séparés par des virgules")
            f("palette", true, schema { listOf("fond", "surface", "texte", "accent", "accent2", "doux").forEach { t(it, "couleur #RRGGBB") } })
            t("police_titre", "Police des titres", choix = POLICES); t("police_texte", "Police du texte", choix = POLICES)
            t("voix", "Nom exact d'une voix de lister_voix"); x("voix_hauteur", "0.7 à 1.4 (1 = naturel)"); x("voix_vitesse", "0.8 à 1.3 (1 = naturel)") },
        o("dessiner_avatar", "Dessine ton personnage. Renvoie l'image obtenue, en grand et en tout petit.") { t("code", "JavaScript contenant function dessiner(ctx, t, humeur, B), dans un carré de 1000×1000, fond transparent. humeur : neutre, content, surprise, pensif.") },
        o("dessiner_banniere", "Dessine la bannière (2560×1440). Seule la bande centrale de 1546×423 est visible partout : mets-y l'essentiel.") { t("code", "JavaScript contenant function render(ctx, t, B)") },
        o("lire_carnet", "Relit ton carnet. Sans page : la liste des pages et leur contenu résumé.") { t("page", "Nom d'une page à lire en entier", false) },
        o("ecrire_carnet", "Écrit une page de ton carnet en Markdown (remplace la page entière). Pages habituelles : identite, ligne, idees, lecons, blagues, promesses, videos.") { t("page", "Nom court, en minuscules"); t("contenu", "Contenu complet de la page, concis (6000 caractères max)") },
        o("noter_decision_du_jour", "Enregistre ta décision. Un seul appel par session.") { t("choix", "Ta décision", choix = CHOIX); t("raison", "Pourquoi, en une ou deux phrases, à la première personne"); t("video_id", "La vidéo concernée (publier, commencer, continuer, jeter)", false) },
        o("creer_projet_video", "Ouvre un nouveau projet de vidéo.") { t("titre", "Titre provisoire"); t("promesse", "Ce que le spectateur aura à la fin"); t("nouveaute", "Ce que cette vidéo apporte de neuf par rapport aux 10 précédentes, dans le fond ET dans la mise en scène"); t("format", "16:9 (2 à 6 min) ou 9:16 (Short, moins de 3 min)", choix = listOf("16:9", "9:16")) },
        o("ecrire_script", "Enregistre le script complet (remplace le précédent).") {
            t("titre", "Titre de travail"); l("scenes", "Les scènes, dans l'ordre", schema { t("titre", "Nom de la scène"); t("intention", "Ce qu'on voit bouger, précisément"); l("phrases", "Phrases dites, une par élément, écrites pour l'oral (nombres en toutes lettres si besoin)", texte) })
            l("sources", "Adresses des pages qui appuient tes affirmations", texte) },
        o("generer_voix", "Valide le script et fabrique la voix de toutes les phrases. Renvoie les durées réelles. À faire quand tu es contente du texte : ensuite il est figé."),
        o("ecrire_scene", "Enregistre le code d'une scène, l'essaie et te montre 3 instants avec les défauts détectés.") { e("numero", "Numéro de la scène"); t("code", "JavaScript de la scène"); l("bruitages", "Effets sonores discrets (facultatif)", schema { x("t", "Instant en secondes dans la scène"); t("son", "Le son", choix = fr.leplateau.coeur.Bruitages.NOMS) }, false) },
        o("rendre_apercu", "Fabrique l'aperçu de toute la vidéo et te renvoie une vingtaine d'images avec les défauts détectés. 3 fois au maximum par vidéo."),
        o("regarder_images", "Regarde de plus près une scène à des instants choisis.") { e("scene", "Numéro de la scène"); l("instants", "Instants en secondes (6 au maximum)", buildJsonObject { put("type", "number") }) },
        o("valider_apercu", "Tu as regardé l'aperçu et tu l'assumes : la vidéo passe aux finitions.") { t("avis", "Ton avis honnête en une phrase") },
        o("creer_miniature", "Dessine la miniature (1280×720). Renvoie l'image et sa version minuscule : elle doit rester lisible à cette taille.") { t("code", "JavaScript contenant function render(ctx, t, B), sur un canvas de 1920×1080 (1080×1920 pour un Short)") },
        o("generer_musique", "Compose une musique de fond par calcul. Elle baisse toute seule sous la voix.") { t("ambiance", "Couleur générale", choix = fr.leplateau.coeur.Musique.AMBIANCES); e("tempo", "56 à 132"); e("graine", "Un nombre au hasard : change-le pour une autre mélodie") },
        o("rendre_final", "Demande le rendu final en haute définition. Il se fait sans toi, de préférence quand le téléphone charge. Termine ta session ensuite."),
        o("programmer_publication", "Envoie une vidéo prête sur YouTube et programme sa sortie. Ton humain a un délai pour l'annuler.") { t("video_id", "Identifiant de la vidéo") },
        o("modifier_video", "Fixe ou corrige le titre, la description et les mots-clés. Les sources et la mention IA sont ajoutées par l'app.") { t("video_id", "Identifiant de la vidéo"); t("titre", "100 caractères max, honnête", false); t("description", "Description", false); t("mots_cles", "Séparés par des virgules", false) },
        o("gerer_playlists", "Range une vidéo dans une playlist (créée si besoin).") { t("video_id", "Identifiant de la vidéo"); t("playlist", "Nom de la playlist") },
        o("modifier_chaine", "Change la description, les mots-clés ou la bannière de la chaîne.") { t("description", "1000 caractères max ; reste claire sur le fait que tu es une IA", false); t("mots_cles", "Séparés par des virgules", false); t("code_banniere", "JavaScript avec function render(ctx, t, B), 2560×1440", false) },
        o("lire_stats", "Chiffres à jour de la chaîne et de chaque vidéo publiée, relevés sur YouTube au moment où tu les demandes."),
        o("preparer_post", "Prépare un post pour l'onglet communauté. Ton humain le publie en deux gestes.") { t("texte", "Texte du post"); t("code_image", "JavaScript avec function render(ctx, t, B), 1080×1080 (facultatif)", false) },
        o("prevenir_mon_humain", "Envoie une notification à ton humain. À réserver à ce qui compte vraiment.") { t("message", "Message court") },
        o("repondre", "Répond à un commentaire de cette session.") { t("commentaire_id", "Identifiant reçu"); t("texte", "Ta réponse, sans lien, 500 caractères max") },
        o("ignorer", "Laisse un commentaire sans réponse.") { t("commentaire_id", "Identifiant reçu"); t("raison", "En quelques mots", false) },
        o("masquer", "Masque un commentaire nuisible.") { t("commentaire_id", "Identifiant reçu"); t("raison", "Pourquoi") },
        o("noter_idee", "Garde une idée ou une erreur signalée, reformulée avec tes mots.") { t("idee", "L'idée, 300 caractères max") },
    )
    fun pour(r: Role) = r.outils.map { tous.getValue(it) }
}
