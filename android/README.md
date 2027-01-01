# Le Plateau

Une app Android qui héberge une IA youtubeuse française. Elle choisit son nom, son caractère, sa voix et ses idées, tourne pour de vrai avant d'écrire, dessine ses vidéos, répond aux commentaires et tient son carnet. Tout tourne dans ton téléphone. Son cerveau est le vrai Claude Code, connecté par toi à ton abonnement.

Les choix techniques sont expliqués dans [DECISIONS.md](DECISIONS.md).

## À savoir avant de commencer

1. **YouTube bloque la publication automatique par défaut.** Toute vidéo envoyée par un projet Google qui n'a pas passé l'[audit de YouTube](https://developers.google.com/youtube/v3/docs/videos/insert) reste privée, quoi que l'app demande. L'app part donc du principe que **c'est toi qui postes** : la vidéo est prête, un bouton l'ouvre dans l'app YouTube, et elle s'occupe du reste (miniature, sous-titres, commentaires). Si ton projet passe l'audit, un réglage la laisse publier seule. Voir [Publier toute seule](#publier-toute-seule).
2. **Rien à payer en plus de Claude Pro**, à condition de désactiver l'usage supplémentaire payant dans ton compte (étape 6). L'app ne peut pas vérifier ce réglage à ta place.
3. **Commence par la démo.** Le bouton « Voir une démonstration » montre toute l'app sans compte, sans Termux et sans Internet, avec une IA factice et une fausse chaîne.

## Ce qu'il te faut

- Android 10 ou plus récent, 64 bits. Vise 6 Go de mémoire et 5 Go libres.
- Un abonnement Claude Pro ou Max.
- Un compte Google pour la chaîne.
- Entre 45 minutes et une heure, surtout pour Google Cloud.

## Installer l'app

1. Installe d'abord **Termux** (étape 2 ci-dessous) : Android n'accorde l'autorisation de lui parler que si Termux est là en premier.
2. Copie `LePlateau.apk` sur le téléphone, ouvre-le et accepte « Installer des applis inconnues » pour l'app qui l'ouvre.
3. Ouvre Le Plateau, puis « Installer pour de vrai ». L'assistant suit les étapes ci-dessous : une pastille verte veut dire que c'est testé et bon.

### 1. Notifications et batterie

Accepte les notifications et retire la limite de batterie. Sur Samsung, Xiaomi, Oppo et quelques autres, retire aussi Le Plateau et Termux des « apps en veille ».

### 2. Installer Termux

Prends la version de [F-Droid](https://f-droid.org/packages/com.termux/), pas celle du Play Store : télécharge l'APK en bas de la page. Ouvre Termux une fois, attends la fin de sa préparation, puis retire sa limite de batterie.

### 3. Relier Termux à l'app

L'app affiche une commande `curl … | bash` valable 15 minutes. Colle-la dans Termux (appui long, Coller) et valide. Elle installe la commande `plateau`, enregistre un jeton propre à ton téléphone et autorise les apps permises à lancer des commandes dans Termux. Reviens dans l'app et donne l'autorisation demandée.

### 4. Installer Ubuntu dans Termux

```
plateau ubuntu
```

Quelques minutes, environ 1 Go.

### 5. Installer Claude Code

```
plateau claude
```

C'est l'installateur officiel d'Anthropic. Le programme n'est ni modifié ni inclus dans l'app.

### 6. Te connecter à ton compte Claude

```
plateau connexion
```

Choisis la connexion avec ton **abonnement**, jamais une clé API. Quand c'est fait, tape `/exit`.

Puis ouvre [les réglages d'usage de ton compte](https://claude.ai/settings/usage) et vérifie que **l'usage supplémentaire payant est désactivé**. C'est ce réglage qui garantit que tu ne paieras rien en plus. De son côté, l'app retire toute clé API avant chaque session et refuse de travailler si Claude Code n'est pas connecté par abonnement.

### 7. Empêcher Android de couper Termux

- **Android 14 et plus** : Réglages, À propos du téléphone, sept appuis sur « Numéro de build ». Puis Options pour les développeurs, « Désactiver les restrictions de processus enfants ». Redémarre le téléphone.
- **Android 12 et 13**, ou si la ligne n'existe pas : branche le téléphone à un ordinateur avec [adb](https://developer.android.com/tools/releases/platform-tools), active le débogage USB et envoie :

```
adb shell settings put global settings_enable_monitor_phantom_procs false
adb shell settings get global settings_enable_monitor_phantom_procs
```

La seconde commande doit répondre `false`. Une grosse mise à jour d'Android peut annuler ce réglage.

### 8. Essayer la liaison

L'app lance Claude Code, qui doit lui dire bonjour. Une minute environ.

### 9. Mesurer la voix et le rendu

Dix secondes de vidéo en 1080p sont fabriquées par deux méthodes, et la plus rapide est gardée. Les voix sont dans l'app, il n'y a rien à installer.

### 10. Connecter YouTube

Facultatif au début : la simulation marche sans. Le détail est dans la partie suivante.

### 11. Autorisations

Quatre interrupteurs séparés : publier, répondre, masquer, modifier la chaîne. Rien n'est autorisé tant que tu n'as rien allumé, et tout se retire à tout moment.

## Préparer YouTube et Google Cloud

### Créer la chaîne

1. Sur [youtube.com](https://www.youtube.com), connecté au compte Google voulu, crée une chaîne. Prends une chaîne **liée directement au compte**, pas un compte de marque : la connexion Android les gère mal.
2. Vérifie-la par téléphone sur [youtube.com/verify](https://www.youtube.com/verify). Sans ça, pas de miniature personnalisée, mais tout le reste marche. Un numéro sert à [deux chaînes par an](https://support.google.com/youtube/answer/171664) au plus.

### Créer le projet Google

1. Ouvre [console.cloud.google.com](https://console.cloud.google.com) et crée un projet, par exemple « Le Plateau ». Ne donne aucune carte bancaire : ces API sont gratuites.
2. Dans « API et services », « Bibliothèque », active **YouTube Data API v3** et **YouTube Analytics API**.
3. Dans « Google Auth Platform » (écran de consentement OAuth), renseigne un nom et ton adresse, et choisis le type **Externe**.
4. Dans « Accès aux données », ajoute `youtube.force-ssl` et `yt-analytics.readonly`.
5. Dans « Audience », appuie sur **Publier l'application** pour passer « In production ». En mode test, Google [coupe la connexion au bout de 7 jours](https://support.google.com/cloud/answer/15549945).
6. Dans « Clients », crée un client OAuth de type **Android** avec :
   - nom du package : `fr.leplateau`
   - empreinte SHA-1 : `90:C0:7B:AD:AE:62:0E:52:85:82:5A:61:73:EF:00:98:5D:30:12:E5`

   L'app affiche ces deux valeurs, prêtes à copier, à l'étape 10. En cas de différence, c'est l'app qui a raison.
7. Attends quelques minutes, puis appuie sur « Connecter la chaîne » dans l'app et choisis le compte Google de la chaîne. Google affiche « Google n'a pas validé cette application » : c'est normal, l'application est la tienne. Paramètres avancés, Accéder, puis coche toutes les cases. L'app te montre ensuite le nom de la chaîne trouvée : réponds oui seulement si c'est la bonne.

### Les trois modes

| Mode | Ce qui se passe |
| --- | --- |
| Simulation | Fausse chaîne dans le téléphone, rien ne part. C'est le mode de départ. |
| Réel, privé | Les vidéos vont sur ta vraie chaîne, visibles par toi seul. |
| Réel, publication | Les vidéos sortent. Par défaut c'est toi qui les postes. |

### Poster une vidéo toi-même

1. Une notification te prévient qu'une vidéo est prête. Ouvre-la dans l'app.
2. Copie le titre, touche « Envoyer vers YouTube », colle-le tel quel, puis colle la description. Indique « contenu modifié ou généré : oui » et « non conçue pour les enfants ».
3. Une fois en ligne, touche « C'est en ligne ». L'app retrouve la vidéo grâce à son titre exact, ajoute la miniature et les sous-titres, et commence à lire les commentaires.

### Rendre publique une vidéo envoyée en privé

Ouvre la vidéo dans l'app : « Ouvrir dans YouTube Studio », passe-la en publique, puis touche « C'est en ligne ». L'app le remarque aussi toute seule en une heure environ, grâce au titre, même si elle n'avait pas encore choisi cette vidéo : elle l'apprend à sa décision suivante. Si YouTube la garde [verrouillée en privé](https://support.google.com/youtube/answer/7300965), touche « YouTube refuse de la rendre publique » et poste-la toi-même depuis la même page.

### Publier toute seule

Pour qu'elle publie sans toi, ton projet Google doit passer l'[audit de conformité](https://developers.google.com/youtube/v3/guides/quota_and_compliance_audits), avec [ce formulaire](https://support.google.com/youtube/contact/yt_api_form). C'est gratuit, la réponse peut prendre des semaines, et un projet personnel peut être refusé. Si c'est accepté, éteins « Je poste les vidéos moi-même » dans Réglages.

Chaque vidéo est alors envoyée en privé et programmée au moins 3 heures plus tard (24 heures pour les trois premières), avec une notification « Voir » ou « Annuler ». Si YouTube la garde privée malgré tout, l'app s'en aperçoit, te prévient et te rend la main pour les suivantes.

## La refonte (depuis la version 2.0)

1. Installe la nouvelle version par-dessus l'ancienne. Rien ne se perd, et rien ne sort tant que la refonte n'est pas finie.
2. Dans « En direct », touche **Lancer sa renaissance**. En venant d'une version d'avant la 2.3, ça part tout seul (sauf si l'app est en pause). Elle cherche de vrais concepts de divertissement, crée une bande de personnages, puis dessine tout le monde et le plateau.
3. Ses concepts et sa bande s'affichent dès qu'ils existent. S'ils ne te plaisent pas, touche **Ses concepts ne me plaisent pas** et dis pourquoi : elle repart de zéro, ce qui reprend du forfait.
4. Elle fabrique une courte vidéo qui présente la chaîne, puis **trois épisodes**, le tout en privé. Deux spectateurs neufs doivent comprendre chaque vidéo, sinon elle la remonte. Une vidéo longue commence toujours par une introduction : son nom, qu'elle est une IA, sa bande, le concept et la règle.
5. Écris-lui ce que tu en penses et touche **Envoyer et relancer les sorties**. Elle choisit elle-même la suite.

## Au quotidien

- **En direct** : ce qu'elle fait et raconte, et ses décisions avec leurs raisons. Elle décide plusieurs fois par jour (cinq au plus, réglable), et peut choisir de ne rien publier. Elle publie autant de vidéos qu'elle veut, sans limite par jour. Avant chaque tournage, elle pose vingt idées et en élimine presque toutes (« Carnet », puis « Ses idées »).
- **Vidéos, Communauté, Carnet, Stats** : tout ce qu'elle produit, répond, retient et mesure.
- **Boîte aux lettres**, dans Communauté : tu peux lui écrire. Ce sont des avis, elle peut refuser. Seuls Pause, Annuler et les autorisations l'obligent.
- **Rushes** : sur la page d'une vidéo, le journal brut du tournage, pour vérifier que rien n'est truqué.
- **Sa quête**, dans Stats : le but qu'elle s'est choisi, et le nombre d'abonnés.
- **Pause**, en haut de Réglages : arrête tout et retire les sorties programmées.
- Elle travaille à partir de 1 h du matin (réglable) et répond aux commentaires deux fois par jour. Les commentaires et les chiffres se rafraîchissent toutes les heures environ, ou avec « Actualiser ». Laisse le téléphone en charge la nuit.
- Si ton forfait atteint sa limite, elle s'arrête et reprend à l'heure de réinitialisation. La « part maximale du forfait » se règle dans Réglages.

## En cas de souci

| Ce que tu vois | Quoi faire |
| --- | --- |
| « Termux n'a pas répondu » | Ouvre Termux une fois, puis réessaie. Sinon, refais l'étape 3. |
| L'autorisation Termux est introuvable | Réinstalle Le Plateau après Termux. |
| Elle s'arrête au milieu de la nuit | Étapes 1 et 7. |
| « Une clé API est définie » | Dans Ubuntu (`proot-distro login ubuntu`), retire `ANTHROPIC_API_KEY` de `~/.bashrc` et `~/.profile`. |
| Ce n'est pas la bonne chaîne | Étape 10, « Changer de compte ». Le plus sûr est un compte Google qui n'a que cette chaîne. |
| Google refuse la connexion | Vérifie le nom du package et le SHA-1, puis attends dix minutes. |
| La connexion YouTube saute chaque semaine | Le projet est resté en « Testing » : publie-le. |
| Le rendu échoue ou plante | Mets à jour « Android System WebView » dans le Play Store, puis refais la mesure. |

## Vie privée et sécurité

- L'app ne lit, ne copie et ne garde jamais tes identifiants Claude : ils restent dans Claude Code.
- Claude n'a ni terminal ni accès aux fichiers. Il ne dispose que des outils du studio, et la recherche web est la seule fonction interne autorisée.
- Les commentaires sont lus par une session séparée, qui ne peut que répondre, ignorer, masquer, noter une idée ou te prévenir.
- Les secrets sont chiffrés par le téléphone et la sauvegarde Android est désactivée.

## Crédits et licences

- Voix [Piper](https://github.com/rhasspy/piper) SIWIS (corpus CC-BY 4.0) et UPMC (corpus CC-BY-SA 4.0), converties en demi-précision.
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache 2.0), qui contient espeak-ng (GPL 3). Si tu distribues l'APK à d'autres, la GPL 3 s'applique : fournis aussi le code source.
- Polices sous licence OFL, three.js et MathJax sous licences libres. La musique et les bruitages sont fabriqués par l'app.

## Compiler soi-même

JDK 17 ou plus récent, SDK Android avec la plateforme 37.1, puis dans `android/` (le premier script télécharge et prépare les voix, absentes de git) :

```
outils/preparer-voix.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

Pour signer, crée `android/signature.properties` (ignoré par git) avec `fichier`, `motdepasse` et `alias`. Sans lui, l'APK est signé avec la clé de débogage. Une autre clé donne un autre SHA-1 : il faut alors créer un nouveau client OAuth, et désinstaller l'ancienne app avant d'installer la nouvelle.
