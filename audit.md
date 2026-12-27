# Audit du projet `dams-tunnel`

Date : 2026-12-27  
Commit audité : `0eefd7aa` (`master`, tag `v1.9.0`)  
Dépôt : `dems469-lab/dams-tunnel`  
Périmètre : dépôt complet, avec inspection statique du code Android, des ressources, des
dépendances, des sous-modules et des workflows GitHub Actions.

## Résumé exécutif

Le projet est une application Android Kotlin/Compose structurée autour de `V2rayNG/`, avec deux
distributions (`playstore` et `fdroid`), quatre ABI et deux sous-modules natifs. Le dépôt contient
des tests JVM et une chaîne de build reproductible sur GitHub Actions, mais l’audit n’a pas pu
valider la compilation ni l’exécution sur appareil dans cet environnement.

Les priorités recommandées sont :

1. durcir la politique réseau et TLS sans casser les usages explicitement locaux ou configurés par
   l’utilisateur ;
2. supprimer le contenu sensible des logs (URL avec identifiants, fragments et en-têtes) ;
3. réduire et cloisonner les permissions d’écriture des workflows de publication, puis épingler les
   actions externes sur des SHA immuables ;
4. remplacer les `CoroutineScope(...)` autonomes dans les services par des scopes possédés et
   annulés par leur cycle de vie ;
5. ajouter une validation CI des tests, du lint, des deux distributions et des artefacts natifs.

## Inventaire

- Application Android sous `V2rayNG/`.
- Namespace et identifiant d’application : `com.v2ray.ang`.
- `minSdk = 24`, `targetSdk = 37`, `compileSdk = 37`.
- Kotlin, Gradle Kotlin DSL, Compose, AndroidX, coroutines, OkHttp, MMKV et WorkManager.
- Version déclarée : `versionCode = 751`, `versionName = 2.3.11`.
- Distributions : `playstore` et `fdroid`.
- ABI déclarées par défaut : `arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`.
- 186 fichiers Kotlin/Java de production, 22 fichiers de test JVM et 147 ressources principales.
- Gitlinks de sous-modules déclarés, mais non initialisés dans ce checkout (`git submodule status`
  affiche `-`) :
  - `AndroidLibXrayLite` à `1f3e2c5df1c248ed42630cee2bf747643d303ecc` ;
  - `hev-socks5-tunnel` à `d9dca26c7ad0e494492244f0309e80ee583e739e`.
- Les bibliothèques générées de `V2rayNG/app/libs/` sont ignorées par Git, conformément au modèle
  de génération CI.

## État Git

- HEAD : `master`, aligné avec `origin/master` au début de l’audit.
- Commit le plus récent : `0eefd7aa ci: workflow de republication des APK`.
- Le seul changement local avant cet audit était le fichier non suivi `audit.md`.
- Aucun fichier de règles (`AGENTS.md`, `CLAUDE.md`, `GEMINI.md` ou
  `.github/copilot-instructions.md`) n’a été modifié.

## Constats de sécurité

### SEC-01 — Politique réseau globale permissive — priorité haute

Preuves :

- `V2rayNG/app/src/main/AndroidManifest.xml:44-53` active
  `android:usesCleartextTraffic="true"` et référence `network_security_config` ;
- `V2rayNG/app/src/main/res/xml/network_security_config.xml:3-8` autorise le trafic en clair pour
  toute l’application et les certificats fournis par l’utilisateur ;
- `V2rayNG/app/src/main/java/com/v2ray/ang/util/HttpUtil.kt:112-205,272-303` télécharge des
  abonnements et des fichiers, suit des redirections et accepte des URL configurées par
  l’utilisateur.

Risques : interception ou modification de configurations, exposition d’identifiants d’abonnement
et de configurations de proxy, et confiance élargie dans des autorités installées par l’utilisateur.
Le risque est particulièrement important pour les abonnements et WebDAV, car l’application manipule
des données d’authentification.

Recommandation : désactiver le clair par défaut et ne l’autoriser qu’à un périmètre explicitement
justifié (par exemple une boucle locale ou une option utilisateur clairement signalée). Ne pas
accepter les certificats utilisateur globalement ; si un cas d’entreprise l’exige, l’isoler par
domaine ou par connexion et le documenter. Ajouter des tests de configuration réseau et vérifier
les usages locaux avant changement.

### SEC-02 — Secrets potentiellement exposés dans les logs — priorité haute

Preuves :

- `UrlSchemeActivity.kt:65-78` journalise l’URL brute et l’URL décodée importée depuis un intent
  externe ;
- `AngConfigManager.kt:476-485` journalise l’URL complète d’un abonnement ;
- `HttpUtil.kt:168-170` journalise les noms et valeurs des en-têtes personnalisés ;
- `HttpUtil.kt:289-301` journalise l’URL complète en cas d’échec de téléchargement.

Une URL peut contenir un utilisateur, un mot de passe, un jeton ou un fragment de configuration.
Les en-têtes peuvent contenir des jetons d’accès. Les logs sont ensuite visibles par les outils de
diagnostic et peuvent être exportés depuis l’application.

Recommandation : supprimer ces logs ou les remplacer par une valeur redigée (schéma, hôte tronqué,
identifiant stable non secret). Ne jamais journaliser les valeurs d’en-tête. Ajouter des tests de
redaction pour les URL avec `userinfo`, query parameters et fragments.

### SEC-03 — Sauvegarde Android activée pour des données sensibles — priorité moyenne à haute

Preuve : `AndroidManifest.xml:44-53` contient `android:allowBackup="true"`. L’application persiste
des profils, mots de passe, clés WireGuard, paramètres SOCKS et abonnements via MMKV/settings.

Le comportement exact dépend du fournisseur de sauvegarde et des règles d’extraction effectivement
fusionnées. Sans exclusion explicite, une sauvegarde système peut inclure des données de connexion.

Recommandation : inventorier précisément les données MMKV et fichiers sauvegardés, puis exclure les
secrets ou désactiver la sauvegarde si la compatibilité produit le permet. Vérifier le manifeste
fusionné et tester restauration/suppression sur un appareil.

### SEC-04 — Entrées inter-applications privilégiées à tester — priorité moyenne

Preuves :

- `UrlSchemeActivity` est exportée pour `SEND` et `v2rayng://` ;
- `TaskerActivity` et `TaskerReceiver` sont exportés ;
- `BootReceiver` est exporté et lance éventuellement le service et la synchronisation ;
- `WidgetProvider` est exporté pour les actions de widget.

Ces surfaces sont attendues pour l’intégration Android, mais elles reçoivent des données externes
et peuvent déclencher import, démarrage ou arrêt. L’import d’URL doit rester strictement validé et
ne doit pas laisser de secret dans les logs.

Recommandation : tester les intents forgés, les bundles absents ou mal typés, les actions inconnues,
les URI très longues et les tentatives de démarrage répétées. Utiliser des permissions/signatures
quand une intégration externe n’est pas indispensable.

## Constats CI/CD et supply chain

### CI-01 — Droits d’écriture trop larges sur le workflow principal — priorité haute

Preuves : `.github/workflows/build.yml:13-14` accorde `contents: write` au workflow entier, y
compris au job `build` déclenché par chaque push sur `master`. Le même workflow charge des secrets de
signature aux lignes 89-102 et publie une release aux lignes 132-162.

Recommandation : utiliser `contents: read` pour le build, isoler la publication dans un workflow ou
un job protégé par environnement avec approbation, et limiter `contents: write` au seul job qui en a
besoin. Ajouter des règles de branche et d’environnement, et vérifier que les secrets ne sont
accessibles qu’au chemin de release manuel.

### CI-02 — Actions tierces non épinglées sur un SHA — priorité haute

Toutes les références `uses:` utilisent des tags ou versions, par exemple :

- `actions/checkout@v7` ;
- `robinraju/release-downloader@v1.13` ;
- `timheuer/base64-to-file@v2.0.0` ;
- `svenstaro/upload-release-action@v2` ;
- `ashutoshgngwr/validate-fastlane-supply-metadata@v2.1.0`.

Un tag mutable d’une action exécutée dans un workflow qui possède des secrets de signature ou des
droits d’écriture constitue une surface supply-chain significative.

Recommandation : épingler chaque action tierce sur un commit SHA, conserver le tag en commentaire
pour la maintenance, et automatiser la mise à jour contrôlée (Dependabot ou revue manuelle).

### CI-03 — Le pipeline de validation ne lance pas les tests ni le lint — priorité haute

`build.yml` assemble la release et produit un rapport de licence, mais ne lance pas explicitement
les tests JVM, le lint Android ou une compilation Kotlin de debug. `fastlane.yml` valide uniquement
les métadonnées Fastlane.

Recommandation : ajouter au minimum `:app:testPlaystoreDebugUnitTest`,
`:app:compilePlaystoreDebugKotlin`, `:app:lintPlaystoreDebug` et les contrôles F-Droid lorsque le
code ou les ressources divergent. Séparer le job de validation du job de signature/publication.

### CI-04 — Dépendances natives récupérées par tag — priorité moyenne à haute

`build.yml:67-81` dérive `CURRENT_TAG` du sous-module `AndroidLibXrayLite`, puis télécharge
`libv2ray.aar` depuis une release GitHub correspondant à ce tag. La résolution n’est pas une
référence d’artefact immuable vérifiée par checksum.

Recommandation : associer explicitement le gitlink à une release connue, vérifier le SHA-256 de
l’AAR, conserver la provenance dans le build et inspecter l’APK produit pour chaque ABI.

### CI-05 — Modification du script Gradle à la volée — priorité moyenne

`build.yml:40-42` insère `ndkVersion` avec `sed` dans `app/build.gradle.kts`. Cette mutation rend le
source de build différent de celui revu et fragile face à un changement de lignes.

Recommandation : déclarer la version NDK dans Gradle, ou passer une propriété dédiée contrôlée par le
script de build, sans réécrire le fichier source.

## Constats de cycle de vie et concurrence

Les guides du dépôt exigent que les opérations des services soient enfants d’un scope possédé et
annulé par le propriétaire. Plusieurs chemins ne satisfont pas clairement cette règle :

- `CoreServiceManager.kt:200-207` lance `CoroutineScope(Dispatchers.IO)` dans `stopCoreLoop()` ;
- `CoreServiceManager.kt:490-498` lance un scope autonome pour le redémarrage ;
- `CoreRootService.kt:58` lance le setup dans un scope autonome et utilise `runBlocking` dans
  `onDestroy` (`:68-79`) ;
- `NetworkMonitor.kt:105-117` crée un scope autonome pour le handover ;
- `NotificationManager.kt:52-56` crée un scope autonome pour la notification de vitesse.

Risques : travail qui survit au service, redémarrage après destruction, course entre teardown et
installation de routes, notification orpheline et fuite de ressources. Le code contient déjà des
annulations explicites dans certains chemins, mais elles ne prouvent pas que tous les jobs sont
enfants du même propriétaire.

Recommandation : introduire un scope de cycle de vie par service/manager, le conserver dans le
propriétaire, annuler puis joindre les jobs avant libération, et ajouter les scénarios de test
« démarrage double », « arrêt pendant setup », « arrêt répété » et « handover puis arrêt » dans les
modes VPN, proxy-only et root. Une validation appareil/émulateur est nécessaire.

## Qualité du code et couverture

- Les 22 classes de tests JVM couvrent notamment des parseurs, utilitaires, importations, sélection
  de serveurs et quelques composants de service/UI.
- Aucun test instrumenté Android n’a été identifié dans le périmètre inspecté.
- Les comportements de foreground service, VPN, routes root, permissions, notifications, intents
  externes, restauration et accessibilité ne sont pas vérifiables par les seuls tests JVM.
- Le manifeste expose correctement la majorité des services internes avec `exported="false"`, et
  le service VPN conserve `BIND_VPN_SERVICE` (`AndroidManifest.xml:217-235`). Cela constitue un point
  positif, mais les surfaces exportées doivent toujours être testées par intent.
- Les schémas de données/profils contiennent des secrets fonctionnels. Toute modification de champ
  persistant devra conserver une migration rétrocompatible et un test de lecture de l’ancien format.

## Contrôles exécutés

- `git status --short --branch` : OK ; branche `master` avec les changements locaux listés par
  `git status --short` et non encore validés par GitHub Actions.
- `git submodule status --recursive` : les gitlinks `AndroidLibXrayLite` et `hev-socks5-tunnel`
  sont déclarés, mais les sous-modules ne sont pas initialisés dans ce checkout local.
- Recherche statique de secrets codés en dur : aucun secret littéral évident détecté dans les chemins
  inspectés. Cette recherche ne remplace pas un scanner historique de secrets.
- `git diff --check` : OK après génération de ce document.
- Vérification des références d’actions GitHub : effectuée ; les actions des workflows modifiés sont
  épinglées sur des SHA immuables avec le tag conservé en commentaire.

## Not run

- `cd V2rayNG && ./gradlew :app:testPlaystoreDebugUnitTest :app:compilePlaystoreDebugKotlin` : non
  exécuté, car aucun exécutable `java` et aucun `JAVA_HOME` ne sont disponibles dans l’environnement.
- `cd V2rayNG && ./gradlew :app:assemblePlaystoreDebug` : non exécuté pour la même raison ; les
  artefacts natifs requis par la CI ne sont pas générés localement.
- `:app:lintPlaystoreDebug` et `:app:lintFdroidDebug` : non exécutés, faute de JDK/build Android.
- Validation F-Droid complète : non exécutée.
- Inspection ZIP des APK pour les bibliothèques `libhevtun`, `libhevsockstun` et `libgojni.so` : non
  exécutée, aucun APK n’a été produit.
- Tests sur émulateur ou appareil physique, notamment VPN, services foreground, root, handover,
  notifications, intents exportés, IME et accessibilité : non exécutés, aucun appareil disponible.
- Scan SCA/SBOM et scan historique de secrets : non exécutés ; aucun outil dédié n’est configuré dans
  le dépôt.

## Plan de remédiation recommandé

### P0 — avant publication

1. Redacter URL, fragments et en-têtes dans `LogUtil` et ajouter des tests de non-divulgation.
2. Revoir `usesCleartextTraffic` et `network_security_config.xml` avec une liste d’exceptions
   minimale et documentée.
3. Cloisonner `contents: write`, les secrets de signature et la publication derrière un environnement
   protégé.
4. Épingler les actions GitHub et vérifier l’intégrité de l’AAR téléchargé.

### P1 — fiabilité

1. Posséder tous les jobs de service dans des scopes annulables et supprimer les scopes autonomes.
2. Ajouter les tests JVM déterministes et les tests instrumentés des transitions de service.
3. Faire exécuter tests, lint et variantes nécessaires par CI avant assemblage/signature.

### P2 — défense en profondeur

1. Définir une politique de sauvegarde Android compatible avec les données sensibles.
2. Tester les intents exportés et appliquer des permissions lorsque possible.
3. Ajouter SCA, SBOM, secret scanning et vérification des checksums aux workflows.
4. Produire un rapport de provenance des artefacts natifs et inspecter chaque APK publié.

## Suivi du plan de travail VPN

### Phase 1 — validation exclusivement sur GitHub

État : implémentée dans `.github/workflows/vpn-validation.yml` ; validation effective en attente
du prochain run GitHub Actions.

Le workflow ajoute :

- exécution sur Pull Request, push `master` ou déclenchement manuel ;
- permission minimale `contents: read` ;
- initialisation récursive des sous-modules ;
- génération des bibliothèques HEV et téléchargement de l’AAR correspondant au sous-module ;
- tests JVM Play Store ;
- compilation Kotlin Play Store ;
- lint Play Store et F-Droid ;
- assemblage debug Play Store et F-Droid ;
- vérification des bibliothèques natives dans les APK pour les quatre ABI ;
- conservation des rapports et APK comme artefacts GitHub.

Aucune compilation, aucun test Gradle et aucun assemblage n’a été exécuté localement.

### Reste à faire après la phase 1

La phase 1 ne sera considérée comme vérifiée qu’après un run GitHub Actions réussi sur la branche
HEAD. Il reste ensuite :

1. redacter les URL, fragments et en-têtes sensibles dans les logs ;
2. durcir la politique cleartext/TLS ;
3. cloisonner les permissions et secrets de publication GitHub ;
4. épingler les actions GitHub sur des SHA immuables et vérifier les checksums de l’AAR ;
5. corriger les scopes de coroutines et fiabiliser le cycle de vie VPN ;
6. renforcer le routage full-tunnel, le DNS et les reconnexions ;
7. ajouter les tests runtime émulateur/Firebase Test Lab ;
8. mesurer puis optimiser les performances ;
9. finaliser la sauvegarde Android, les intents exportés, le SBOM et le secret scanning.

### Phase 2 — redaction des logs

État : implémentée ; validation effective en attente du prochain run GitHub Actions.

Les changements réalisés :

- ajout de `LogUtil.redactUrl()` qui conserve uniquement le schéma, l’hôte et le port ;
- suppression des valeurs d’en-têtes personnalisés des logs ;
- redaction des URL dans les imports `v2rayng`, les abonnements, les téléchargements, le WebDAV et
  le speedtest ;
- ajout de tests JVM couvrant les identifiants, query parameters, fragments, URL de schéma et URL
  malformées ;
- aucun secret ni URL complète n’est désormais écrit volontairement par les chemins corrigés.

Aucune compilation, aucun test Gradle et aucun assemblage n’a été exécuté localement.

### Reste à faire après la phase 2

La phase 2 sera considérée comme vérifiée après succès du workflow GitHub et revue des rapports.
Il reste ensuite :

1. durcir la politique cleartext/TLS ;
2. cloisonner les permissions et secrets de publication GitHub ;
3. épingler les actions GitHub sur des SHA immuables et vérifier les checksums de l’AAR ;
4. corriger les scopes de coroutines et fiabiliser le cycle de vie VPN ;
5. renforcer le routage full-tunnel, le DNS et les reconnexions ;
6. ajouter les tests runtime émulateur/Firebase Test Lab ;
7. mesurer puis optimiser les performances ;
8. finaliser la sauvegarde Android, les intents exportés, le SBOM et le secret scanning.

### Phase 3 — cloisonnement des permissions GitHub

État : implémentée ; validation effective en attente du prochain run GitHub Actions.

Les changements réalisés :

- le job de build principal ne possède plus que `contents: read` ;
- seuls les jobs de publication déclarent `contents: write` ;
- les jobs de publication déclarent explicitement `actions: read` pour leurs artefacts ;
- le workflow de republication utilise les noms d’artefacts réellement produits par le workflow de
  build (`arm64-v8a` et `universal-apk`).

Aucune compilation, aucun test Gradle et aucune publication n’a été exécuté localement ou depuis cet
  environnement.

### Reste à faire après la phase 3

La phase 3 sera considérée comme vérifiée après un run GitHub Actions de build et, séparément, un
test contrôlé du workflow de republication. Il reste ensuite :

1. épingler toutes les actions GitHub sur des SHA immuables ;
2. vérifier les checksums et la provenance de l’AAR ;
3. durcir la politique cleartext/TLS ;
4. corriger les scopes de coroutines et fiabiliser le cycle de vie VPN ;
5. renforcer le routage full-tunnel, le DNS et les reconnexions ;
6. ajouter les tests runtime émulateur/Firebase Test Lab ;
7. mesurer puis optimiser les performances ;
8. finaliser la sauvegarde Android, les intents exportés, le SBOM et le secret scanning.

### Phase 4 — immutabilité des actions CI

État : partiellement implémentée ; les actions sont épinglées, mais la vérification d’intégrité de
l’AAR reste bloquée par le gitlink natif de ce checkout.

Les changements réalisés :

- toutes les références `uses:` des workflows sont maintenant épinglées sur un SHA de commit ;
- les tags de maintenance sont conservés en commentaire à côté des SHA ;
- la vérification statique confirme qu’aucune action ne reste référencée uniquement par un tag.

Blocage constaté : le gitlink `AndroidLibXrayLite` pointe vers
`1f3e2c5df1c248ed42630cee2bf747643d303ecc`, mais le sous-module n’est pas initialisé dans ce
checkout et ce commit n’a pas été retrouvé dans les références publiques actuellement accessibles
du dépôt `2dust/AndroidLibXrayLite`. Il est donc impossible de calculer et d’enregistrer un checksum
fiable de `libv2ray.aar` sans connaître la révision native réellement attendue. Le workflow GitHub
devra d’abord résoudre ce gitlink ; aucune révision n’est remplacée automatiquement afin de ne pas
modifier le cœur natif ou le comportement des profils sans validation.

Aucune compilation, aucun test Gradle et aucun assemblage n’a été exécuté localement.

### Reste à faire après la phase 4

1. corriger ou confirmer le gitlink `AndroidLibXrayLite` sur GitHub ;
2. calculer puis vérifier le SHA-256 de l’AAR associé à cette révision ;
3. durcir la politique cleartext/TLS ;
4. corriger les scopes de coroutines et fiabiliser le cycle de vie VPN ;
5. renforcer le routage full-tunnel, le DNS et les reconnexions ;
6. ajouter les tests runtime émulateur/Firebase Test Lab ;
7. mesurer puis optimiser les performances ;
8. finaliser la sauvegarde Android, les intents exportés, le SBOM et le secret scanning.

### Phase 5 — protection contre les redirections TLS descendantes

État : implémentée ; validation effective en attente du prochain run GitHub Actions.

Les changements réalisés :

- ajout d’un intercepteur réseau OkHttp qui refuse une redirection HTTPS vers HTTP ;
- conservation des connexions HTTP initiales explicitement configurées, afin de ne pas casser les
  profils existants ;
- ajout d’un test JVM pour les redirections HTTPS→HTTP, HTTPS→HTTPS et HTTP→HTTP.

Cette phase ne supprime pas encore l’autorisation globale du cleartext ni la confiance globale dans
les certificats utilisateur : ces changements nécessitent d’abord un inventaire des usages locaux et
des profils afin de préserver la compatibilité.

Aucune compilation, aucun test Gradle et aucun assemblage n’a été exécuté localement.

### Reste à faire après la phase 5

La phase 5 sera considérée comme vérifiée après succès du workflow GitHub. Il reste ensuite :

1. inventorier les usages HTTP locaux et remplacer l’autorisation cleartext globale par des
   exceptions minimales ;
2. décider une politique ciblée pour les certificats utilisateur ;
3. corriger les scopes de coroutines et fiabiliser le cycle de vie VPN ;
4. renforcer le routage full-tunnel, le DNS et les reconnexions ;
5. ajouter les tests runtime émulateur/Firebase Test Lab ;
6. mesurer puis optimiser les performances ;
7. finaliser la sauvegarde Android, les intents exportés, le SBOM et le secret scanning.

### Phase 6 — ownership des jobs de handover VPN

État : partiellement implémentée ; validation effective en attente du prochain run GitHub Actions
et des scénarios runtime.

Les changements réalisés :

- `NetworkMonitor` reçoit désormais le scope possédé par `CoreServiceManager` ;
- les jobs de handover ne créent plus de `CoroutineScope` autonome ;
- l’arrêt annule les jobs du cycle de vie avant de libérer le monitor ;
- un numéro de génération invalide les callbacks tardifs après `unregister()` ;
- les callbacks réseau ignorent les événements reçus après désinscription ;
- les relances et l’arrêt du cœur utilisent le scope de cycle de vie partagé.
- la boucle de notification de débit utilise désormais le scope du cycle de vie partagé ;
- le setup et le teardown root sont exécutés dans un scope de service, sans `runBlocking` sur le
  thread principal.
- ajout d’un test JVM couvrant les générations de registration : handover courant accepté, callback
  après désinscription ou callback d’une ancienne génération refusé.
- `git diff --check` repassé après les changements de la phase 6 : OK.

Aucune compilation, aucun test Gradle et aucun test appareil/émulateur n’a été exécuté localement.

### Reste à faire après la phase 6

La phase 6 sera considérée comme vérifiée après le workflow GitHub et les scénarios runtime
démarrage, double démarrage, handover puis arrêt, arrêt répété et arrêt pendant setup. Il reste
ensuite :

1. ajouter les tests runtime des transitions de handover et teardown ;
2. inventorier les usages HTTP locaux et réduire l’autorisation cleartext ;
3. corriger la politique des certificats utilisateur ;
4. renforcer le routage full-tunnel, le DNS et les reconnexions ;
5. ajouter les tests runtime émulateur/Firebase Test Lab ;
6. mesurer puis optimiser les performances ;
7. finaliser la sauvegarde Android, les intents exportés, le SBOM et le secret scanning.

### Phase 7 — garde avant reload après handover

État : implémentée statiquement ; validation effective toujours en attente de GitHub Actions et
d’un appareil/émulateur.

Le callback de handover vérifie maintenant que le `NetworkMonitor` qui a déclenché l’action est
encore celui détenu par `CoreServiceManager` et que le cœur natif est toujours actif avant
d’appeler `reloadCore()`. Un test JVM couvre les quatre combinaisons de propriété et d’état du cœur.

Aucune compilation, aucun test Gradle et aucun test appareil/émulateur n’a été exécuté localement.

### Reste à faire après la phase 7

1. corriger puis relancer le workflow GitHub ;
2. tester le handover avec arrêt/remplacement du monitor sur appareil ou émulateur ;
3. inventorier puis réduire l’autorisation cleartext et les certificats utilisateur ;
4. renforcer le routage full-tunnel, le DNS et les reconnexions ;
5. ajouter les scénarios Firebase Test Lab, les contrôles SBOM et le secret scanning.

### Validation GitHub — run 52074813211

Le workflow a validé le checkout, le SDK Android, le NDK, la compilation HEV, la résolution de
l’AAR Xray et l’installation de Java. La compilation du code de production Kotlin a également été
atteinte. L’étape globale a échoué pendant `compilePlaystoreDebugUnitTestKotlin` pour deux causes
de tests introduites par la phase 7 : import JUnit 4 au lieu de JUnit Jupiter, et helper du
`NetworkMonitor` inaccessible depuis le test. Ces deux causes sont corrigées dans le commit suivant
et ont ensuite été corrigées. Le second run a compilé la production et les tests, puis a échoué sur
`CoreServiceManagerTest` avec `UnsatisfiedLinkError`, car le test initialisait le singleton natif.
Le helper est maintenant une fonction pure de niveau fichier ; un nouveau run GitHub doit valider
la correction.

### Validation GitHub — run 52076171159

Résultat : succès sur le commit `a4e3f846`. GitHub a exécuté avec succès les tests JVM, la
compilation Kotlin Play Store et F-Droid, le lint des deux variantes, l’assemblage des deux APK et
la vérification des bibliothèques natives dans les APK. La compilation GitHub est donc validée pour
ce commit ; aucune compilation n’a été exécutée localement.

Le workflow `Build APK` associé au même push a échoué séparément pendant `Decode Keystore` avec
`encodedString value is not set`. La publication signée reste bloquée par le secret GitHub de
keystore absent ou vide ; ce problème d’environnement doit être corrigé avant une release signée.

## Refonte professionnelle DAMS TUNNEL — analyse préalable et plan

### Architecture constatée

- `MainActivity` conserve les actions VPN existantes via `LauncherManager` et ne doit pas être
  remplacée par une nouvelle logique de démarrage.
- `MainScreen` affiche actuellement le tiroir, les groupes de Configs et le pager de serveurs ;
  `MainBottomBar` est un bandeau d’état avec FAB, pas une navigation multi-destinations.
- `MainViewModel` reçoit les événements du service et expose l’état `isRunning`/`MainStatus`, ce qui
  permet de moderniser l’affichage sans modifier le moteur VPN.
- `CoreServiceManager.queryAllOutboundTrafficStats()` fournit des compteurs réels par outbound,
  mais les réinitialise à chaque interrogation. Il n’existe pas encore de dépôt de compteurs
  journaliers persistants, de page Consommation ou d’export CSV.
- `NotificationManager` consomme déjà ces compteurs pour calculer les vitesses de notification,
  mais ne publie pas de flux d’état destiné à l’accueil.
- Aucun écran ou destination IP Finder autonome n’a été trouvé dans le code inspecté ; il faudra
  réutiliser la source IP existante avant d’ajouter une destination, sans inventer de valeur.
- Les profils, protocoles, sélection de serveur, mode VPN/proxy/root et logique de basculement ne
  doivent pas être modifiés par la refonte visuelle.

### Découpage de travail

1. **Fondations visuelles** : composants de cartes, en-tête compact, états VPN, bouton circulaire,
   grille de statistiques sans données simulées et navigation réservée aux destinations réellement
   disponibles.
2. **Collecte réelle** : dépôt local MMKV pour compteurs journaliers, session, reconnexions,
   changements de date, déduplication et conservation de 90 jours.
3. **Accueil complet** : serveur sélectionné, consommation/session, auto-switch et IP Finder en
   réutilisant les actions existantes.
4. **Page Consommation** : aujourd’hui/hier, synthèses 7/30 jours, graphique réel 7 jours, détail
   14 jours, export CSV partageable et purge automatique.
5. **Validation GitHub** : tests JVM déterministes, compilation/lint/assemblage Play Store et
   F-Droid, puis tests appareil/émulateur pour VPN, navigation, reconnexion et export.

### État de la phase de refonte

Phase 0 — analyse : terminée. Aucune modification du moteur VPN ou des protocoles n’est prévue.

Phase 1 — fondation de l’accueil : implémentée statiquement.

- ajout d’un panneau de connexion central réutilisable avec anneaux circulaires, animation
  discrète et bouton relié à `MainAction.ToggleService` ;
- affichage de l’état provenant de `MainViewModel`, sans état VPN simulé ;
- conservation du pager de Configs, des groupes, du tiroir, de la recherche et du bandeau d’état
  existants ;
- aucune modification du moteur, des protocoles, des profils ou de la sélection de serveur.

Reste à faire après la phase 1 : implémenter la collecte persistante réelle, la carte serveur, la
grille de statistiques avec valeurs absentes explicites, puis la page Consommation et son export.
La compilation et le rendu appareil doivent être validés par GitHub Actions et un émulateur ou un
appareil ; aucun build local n’est autorisé.

Phase 2 — collecte de trafic réelle : implémentée statiquement.

- ajout d’un collecteur unique branché sur `CoreServiceManager` ;
- séparation réelle download/upload et proxy/direct, avec exclusion des compteurs bloqués ;
- remplacement de la lecture concurrente de `NotificationManager` par le dernier intervalle partagé ;
- persistance des journées dans MMKV, accumulation par date et rétention maximale de 90 jours ;
- remise à zéro de la session courante à l’arrêt, sans toucher aux compteurs ni au moteur natif ;
- tests JVM purs pour l’agrégation et la rétention, sans initialiser le moteur natif.

Reste à faire après la phase 2 : construire la page Consommation et son export CSV. La validation
GitHub et les scénarios de reconnexion restent obligatoires.

Phase 3 — résumé d’accueil et page Consommation : implémentée statiquement.

- ajout d’une carte d’accueil cliquable affichant les volumes persistés et la durée de session,
  sans valeur simulée ;
- ajout de la page `TrafficHistoryActivity` avec données du jour, de la veille, synthèses 7/30 jours,
  graphique segmenté des 7 derniers jours, détail décroissant sur 14 jours, journées sans trafic,
  texte de rétention et export CSV via le sélecteur de fichiers Android ;
- ajout de la destination Consommation au tiroir et déclaration manifeste, sans remplacer la
  navigation Configs ni modifier l’action VPN ;
- ajout des chaînes nécessaires dans toutes les locales déclarées.

Reste à faire après la phase 3 : améliorer l’en-tête DAMS TUNNEL et la carte serveur, intégrer la
grille réseau avec vitesse réelle, présenter l’auto-switch et IP Finder à partir de leurs composants
existants, puis traiter la navigation inférieure demandée sans inventer une destination IP Finder
absente de l’architecture actuelle. Les tests GitHub, le contrôle du CSV et les scénarios appareil
/émulateur restent obligatoires. Aucun build ni test local n’a été exécuté.

## Conclusion

Le dépôt est exploitable comme projet Android et dispose d’une base de tests et de CI, mais il ne
doit pas être considéré comme entièrement vérifié tant que la compilation CI, le lint, les deux
variantes et les scénarios runtime ne sont pas passés. Les risques les plus urgents concernent la
confidentialité des URL/en-têtes, la politique TLS permissive et la combinaison permissions
d’écriture/secrets/actions non immuables dans GitHub Actions.
