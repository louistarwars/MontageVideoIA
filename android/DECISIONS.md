# Décisions

Chaque choix, sa raison, et ce qui pourrait le faire changer. Vérifié dans la documentation officielle en décembre 2026.

## Cerveau

- **Claude Code officiel, lancé par `claude -p` dans Ubuntu (proot-distro) sous Termux.** Claude Code demande un Linux classique (glibc), que Termux seul n'offre pas. Rien n'est modifié ni embarqué dans l'APK.
- **Une session par tâche**, jamais une conversation infinie. Le carnet sert de mémoire. C'est plus économe, et une coupure ne perd qu'une tâche.
- **Aucun outil interne**, sauf `WebSearch` et `WebFetch` pour les rôles qui font des recherches. `--tools` ferme la liste, `--permission-mode dontAsk` refuse le reste, `--setting-sources ""` ignore tout réglage local. Vérifié avec le vrai programme : `Bash` est refusé.
- **Jamais de facturation à part.** Le lanceur retire les clés API et les fournisseurs externes, exige une connexion par abonnement et n'accepte que `sonnet`, `haiku` et `opus`. L'usage supplémentaire payant se coupe dans le compte Claude : l'app ne peut pas lire ce réglage, donc l'assistant le demande clairement. Si Claude Code signale malgré tout un usage payant, la session est coupée.
- **Limite du forfait** : arrêt propre, reprise à l'heure de réinitialisation annoncée. Sans heure exploitable, nouvel essai après une heure.
- **Opus indisponible** : bascule vers Sonnet pour la tâche.
- **Part du forfait** : Claude Code ne donne pas de pourcentage fiable. L'app compte les sessions et les tours, avec un plafond quotidien réglable pour chacun.

- **Un million d'abonnés** : c'est son moteur, écrit dans sa personnalité et nourri par son vrai compteur à chaque décision et bilan. « Prête à tout » porte sur le travail, pas sur la triche : le spam, l'achat d'abonnés et les titres mensongers restent exclus, car YouTube supprime des chaînes pour ça. Elle garde le droit de ne pas publier.

- **Journal de coulisses, pas de raisonnement interne** : la première version demandait à l'IA de « penser à voix haute », et Claude refuse de livrer son raisonnement. Elle écrit maintenant de courts messages faits pour être lus, et l'app ignore les blocs de raisonnement.
- **Refonte (1.8)** : sorties, fabrication et réponses verrouillées dans le code, pas dans une consigne. Une vidéo programmée redevient privée et ne repart pas toute seule. Plan dans `REFONTE.md`.
- **Sessions sans plafond quotidien** : choix de l'utilisateur. Restent la limite du forfait, l'arrêt immédiat si un usage payant s'annonce, le nombre de décisions spontanées et le nombre de tours par session.
- **« Continuer de travailler »** : relève les chiffres, puis l'IA fait le point et décide librement, y compris de s'arrêter.
- **Une vidéo d'avance** : des chiffres trop jeunes empêchent de conclure, pas de travailler. Elle peut toujours refuser, avec une vraie raison. Elle n'entend parler du forfait qu'à partir de 99 %, à la demande de l'utilisateur.
- **Plusieurs décisions par jour** : dès qu'un travail est fini, ou trois heures après la dernière décision. Cinq au plus par défaut. Depuis la 2.3.1, les sorties sont sans limite par jour (demande de l'humain) et ne comptent pas dans ces cinq : après une sortie, s'il reste une vidéo prête, elle peut décider tout de suite. Le délai d'annulation de 3 h ou 24 h reste.
- **Elle assume d'être le youtubeur** : c'est l'identité de la chaîne. Elle affirme qu'aucun humain ne décide de son contenu, ce qui est vrai. Elle ne prétend pas que l'humain ne peut rien faire : il peut mettre en pause, annuler et parfois mettre en ligne. Le dire autrement serait un mensonge facile à démonter en public.
- **Grand public** : le concept et chaque sujet passent un test d'audience, et une idée trop niche doit être élargie ou abandonnée.

## Liaison entre l'app et Termux

- **Serveur MCP en HTTP sur 127.0.0.1**, jeton aléatoire par session, routes limitées aux outils du rôle. Le jeton d'appairage ne sert qu'une fois et expire au bout de 15 minutes.
- **`RUN_COMMAND`** est la voie officielle de Termux pour lancer une commande depuis une autre app.
- **Processus enfants** : aucune API publique ne lit ce réglage. L'étape se valide donc à la main.

## Travail de nuit

- **Service de premier plan `specialUse`** : `dataSync` et `mediaProcessing` sont coupés après six heures par jour. Google demande une justification pour le Play Store, sans objet ici.
- **Alarme toutes les quinze minutes, WorkManager en secours.** Chaque étape est notée en base, donc le travail reprend où il en était.

## Fabrique

- **Deux moteurs de rendu, départagés sur le téléphone.** A : WebCodecs dans la page. B : écran virtuel capturé puis encodé par MediaCodec. L'app mesure les deux et garde le plus rapide qui passe le contrôle.
- **Scènes en JavaScript déterministe** : l'image dépend seulement du temps `t`. Une scène coupée se refait à l'identique.
- **WebView isolée** : politique de sécurité stricte, toute requête hors des fichiers de l'app est refusée, fonctions sensibles masquées, une page neuve à chaque usage.
- **Bibliothèques lourdes chargées à la demande** (three.js, MathJax) : l'ouverture est plus rapide pour la plupart des scènes.
- **Affichage relancé une fois s'il meurt** : Android peut tuer le processus de la WebView faute de mémoire. La scène repart alors dans une page neuve. Vérifié en tuant le processus en plein rendu.
- **Voix embarquée** (2.0) : trois voix françaises libres (Piper SIWIS et UPMC, via sherpa-onnx), sans réseau, puis hauteur, vitesse et sept timbres. La synthèse d'Android ne sert plus que de secours en démo. Intelligibilité mesurée par reconnaissance vocale sur les 21 combinaisons : 4 à 13 % de mots mal reconnus, 22 % pour « pierre » en « metal », comme la voix nue à quelques points près. Mesuré sur une seule réplique.
- **Elle choisit sa voix sans l'entendre** : au moins six essais, avec des mesures (hauteur, clarté, variation). L'humain peut les écouter.
- **Musique composée par l'app**, pour n'avoir aucun droit à gérer.
- **Transitions en coupe franche entre scènes** : elles permettent d'assembler sans réencoder. Une scène peut animer son entrée et sa sortie.

## Refonte 2.0

- **Rien ne démarre sans un geste** : la renaissance attend « Lancer sa renaissance ». Ensuite tout s'enchaîne jusqu'aux trois pilotes, privés, puis attend l'avis de l'humain.
- **Anciennes vidéos** : c'est elle qui décide, à la renaissance, lesquelles passer en privé. Rien n'est supprimé.
- **Une copie est une session sans aucun outil**, qui ne reçoit que sa fiche et ce qui s'est dit devant elle. L'arbitre (ordre, votes, éliminations) est du code.
- **Citations vérifiées par le code** : une réplique de copie doit exister dans les rushes. On peut couper, jamais reformuler ni attribuer à une autre.
- **Test à l'aveugle** : cinq répliques à elle mêlées à cinq répliques génériques, un lecteur neuf doit en retrouver au moins quatre, sinon un second lecteur tranche (le même texte a eu 2 puis 4 ou 5). Cinq échecs et le script est jeté.
- **Jamais de « journal de ses pensées »** (2.1). Claude refuse les consignes qui demandent d'écrire ses réflexions mot pour mot ([catégorie `reasoning_extraction`](https://platform.claude.com/docs/en/build-with-claude/refusals-and-fallback/reference/categories#reasoning-extraction)). La 2.0 le faisait sans le vouloir : « note sur le vif, tes mots tels quels », « pensée secrète ». Reproduit ici deux fois sur deux avec les anciennes consignes. Elle parle maintenant à la caméra, pour le public, et ses copies ont des répliques face caméra au lieu de pensées. C'est aussi meilleur à l'écran.
- **Un refus n'est pas une panne** : la vidéo attend, de plus en plus longtemps, et elle passe à autre chose. On ne change pas de modèle pour contourner.
- **Enveloppes scellées** : son carnet est relu à chaque réveil, donc elle ne pouvait pas se cacher une surprise. L'app garde le contenu et ne montre que le nom jusqu'à l'ouverture en tournage.
- **Une erreur de formulaire ne coûte rien** : un champ trop long ou un nom de format mal écrit se corrige, sans éliminer d'idée ni perdre un choix.
- **Test « est-ce qu'un inconnu comprend ? »** (2.2). Un pilote passait tous les contrôles et personne ne le suivait : on testait si ça sonnait comme elle, jamais si ça se comprenait. Deux copies neuves entendent la vidéo une fois et la racontent ; le code vérifie qu'elles savent que c'est une IA, ce qu'elle tente, ce qu'elle risque, ce qui arrive, ce qui change, et qu'il ne reste pas plus de cinq mots jamais expliqués. Calibré avec Haiku, trois passages chacun : le pilote incompris est recalé 3 fois sur 3 (6 à 12 mots obscurs), deux histoires claires passent 6 fois sur 6 (3 à 5). Il passe avant le test à l'aveugle.
- **La première vidéo dit ce qu'est la chaîne** (demande de l'humain). L'app ouvre ce tournage d'office, avant les pilotes, sans passer par les 20 pitchs. Elle choisit comment le faire. Les deux inconnus doivent aussi savoir dire ce qu'on verra sur la chaîne. Rien d'autre ne sort avant elle. Trois tentatives au plus.
- **Les pilotes d'avant la 2.2** passent ce test une fois. Ceux qui ratent repartent au dérushage avec les mêmes rushes. Leur copie privée sur YouTube, s'il y en a une, n'est pas effacée.
- **Bouton « Envoyer vers YouTube »** : la vidéo est d'abord copiée dans la galerie, et c'est cette copie qu'on partage, plus un fichier privé de l'app.
- **Mesure des copies** : une vraie partie à quatre copies, deux tours et un vote a pris 12 sessions Haiku, 35 secondes, 27 275 jetons lus et 4 940 écrits. La part de forfait n'est pas lisible depuis la machine de développement, partagée avec d'autres usages. L'app la mesure donc sur le téléphone après chaque partie et règle le plafond (12 à 40 prises de parole) pour qu'une partie reste sous un dixième de la fenêtre de cinq heures. Si l'humain utilise Claude au même moment, la mesure est surestimée : le plafond devient plus prudent.
- **Dix chaînes du test du clic** : poignées vérifiées une à une le 30 décembre 2026. Une chaîne disparue est ignorée.
- **Pas de million dans son prompt** : le nouveau document le remplace par une quête qu'elle choisit.

## Divertissement (2.3)

- **Nouvelle direction, demandée par l'humain** : des vidéos grand public avec de vrais concepts, dont des longues. La cause du problème était le cadrage : le prompt la poussait à parler d'elle (carnet, mémoire, copies, téléphone). Le début du prompt système a donc été réécrit ; le texte d'origine est gardé dans REFONTE.md, section 9. Les règles de sécurité n'ont pas changé.
- **Elle trouve toujours les idées** : ni ses concepts, ni sa bande, ni ses blagues ne sont écrits dans l'app. L'app refuse seulement les idées centrées sur sa vie d'IA et celles que trois lecteurs « ado de 15 ans » ne cliqueraient pas (il faut deux oui sur trois).
- **Une bande de personnages** : deux à quatre, toujours les mêmes, avec leur dessin et leur voix.
- **Manches** : chaque joueur répond sans voir les réponses des autres, et l'app compte les points. Deux appels courts par joueur, donc bien moins cher qu'un débat.
- **Plateau généré par l'app** : question, réponses, bonne réponse, scores. Sans ça, une vidéo de dix minutes demanderait trente scènes dessinées à la main, trop cher pour le forfait.
- **Introduction obligatoire des vidéos longues** (demande de l'humain) : avant 45 secondes, elle dit son nom et qu'elle est une IA, et présente chaque membre de la bande. Vérifié par le code. Le concept et la règle sont demandés par la consigne, puis les deux spectateurs neufs disent s'ils ont compris.
- **Passage à la 2.3** : un personnage d'avant, sans bande, repart une seule fois en renaissance. Ses vidéos non publiées sont mises de côté, son carnet est archivé dans l'app, et les vidéos déjà en ligne ne bougent pas. La pause est respectée.

## YouTube

- **Publication à la main par défaut.** La documentation de [`videos.insert`](https://developers.google.com/youtube/v3/docs/videos/insert) précise que les vidéos envoyées par un projet non audité créé après le 28 juillet 2020 sont restreintes en privé. Un projet personnel neuf est donc concerné. Les solutions écartées :
  - envoyer quand même : la vidéo resterait bloquée en privé ;
  - simuler des clics dans l'app YouTube : interdit par le cahier des charges et par YouTube.

  La vidéo est donc confiée à l'humain, puis retrouvée par son titre. Le chemin automatique est complet et s'active d'un interrupteur une fois l'audit accepté.
- **Détection du blocage** : si une vidéo est encore privée trois heures après l'heure prévue, l'app le dit et repasse en publication à la main.
- **Compte et chaîne figés** : l'humain choisit le compte Google, puis confirme le nom de la chaîne trouvée. À chaque nouveau jeton, l'app vérifie que Google ouvre toujours cette chaîne ; sinon elle n'écrit rien et prévient.
- **Jamais de double envoi** : chaque envoi porte une marque unique dans ses mots-clés. En cas de doute, l'app cherche cette marque sur la chaîne avant de renvoyer.
- **Client HTTP écrit à la main** plutôt que la bibliothèque Google : dix appels suffisent, et la reprise d'envoi reste sous contrôle.
- **Quota** : les appels sont comptés avant d'être faits et bloqués à 9 600 unités par jour, sous la limite de 10 000.
- **Déclarations** : `containsSyntheticMedia=true` et `selfDeclaredMadeForKids=false` sur chaque envoi, y compris à la reprogrammation, car l'API efface les champs omis.
- **Vidéo privée devenue publique** (2.3.1) : l'app regarde une fois par heure la visibilité des vidéos envoyées en privé, prêtes ou à poster, retrouvées par identifiant ou par titre exact, avec ou sans « [Pilote] » (quatre unités de quota au plus), et la page de la vidéo a de nouveau « C'est en ligne ». Seule une vidéo réellement publique est acceptée. L'aide de YouTube dit qu'un envoi par un projet non audité peut être [verrouillé en privé](https://support.google.com/youtube/answer/7300965), sans appel : il faut alors la reposter, d'où le second chemin. Si elle n'avait pas choisi cette sortie, elle l'apprend dans sa décision suivante. Un épisode déjà public n'est jamais remis de côté par la refonte.
- **Posts** : préparés, puis « Copier et ouvrir YouTube ». L'envoi par l'API existe mais reste éteint.
- **Nom et photo de la chaîne** : aucune API ne les change. Ce sont les « deux gestes ».

## Commentaires

- **Session séparée, sans recherche web ni outil de publication.** Un commentaire piégé peut au pire provoquer une réponse.
- **Limites dans le code, pas dans la consigne** : trente réponses par jour, jamais deux identiques, réponse seulement aux commentaires reçus.

## Simulation

- **Fausse chaîne complète dans le téléphone**, avec spectateurs, commentaires pièges et statistiques. La démo ajoute un faux cerveau, sans compte ni réseau. Elle ne peut jamais passer en mode réel.
- **Simulation et réel ne se mélangent pas** : changer de mode ne republie pas les anciennes vidéos.

## Divers

- **Projet dans `android/`** : la racine du dépôt contient Bobine Studio, une app web sans rapport, laissée intacte.
- **Android 10 minimum**, pour les captures d'écran virtuel par tampon matériel et l'enregistrement dans la galerie sans autorisation.
- **Clé de signature hors de git.** Elle fixe l'empreinte SHA-1 donnée à Google.
