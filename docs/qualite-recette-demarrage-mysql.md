# Recette P0 MLC Cameroun — paie et démarrage MySQL

Base inspectée : `169190c224e02287193b1ad90349ddbcd27bf97d` (main).
PR 3 : `0c0436d97bf18b10c49c203a8f4f18ae232a13bb`.
La PR 3 exécute Flyway et dix tests SQL avec JdbcTemplate, sans démarrer Spring Boot.
Ce patch ajoute seulement des tests et cette notice : aucune migration, règle métier,
configuration applicative, dépendance ou workflow n'est modifié.

## Paie

`mvn -o -Dtest=PaieComposantesRecetteTest test` (dépendances déjà disponibles).
Le test du coût employeur doit échouer sur main : le moteur omet 25 000 FCFA
non imposables dans le coût employeur. Le test doit devenir vert après correction
Backend. Ne pas neutraliser ce test pour obtenir une CI verte. Les trois autres
scénarios contrôlent la composition de l'assiette, le net et les deux PVID.
Les taux fictifs du quatrième test ne sont pas des taux réglementaires.

## Démarrage complet

Exécuter exclusivement sur un poste de recette isolé, sans identifiants ni tunnel
vers la production. Préparer une instance MySQL 8 neuve et jetable sur
127.0.0.1:3306, avec le schéma vide `mlc_rh_quality_ci` et un compte dédié
`mlc_quality_ci` limité à ce schéma, habilité à appliquer les migrations.
Aucun volume ou répertoire d'une autre installation ne doit être monté.
La base de la PR 3 (`mlc_rh_ci`) n'est pas utilisée. Les migrations V1/V2/V3
chargent leurs données historiques de démonstration uniquement dans cette fixture.
Ne pas utiliser cette procédure pour une installation d'exploitation.

Dans un shell de test propre, saisir le mot de passe fictif unique sans l'afficher.
Relever l'UUID de la nouvelle instance depuis sa console d'administration locale
(`SELECT @@server_uuid`), indépendamment de la connexion testée, et le saisir ci-dessous.
Ne jamais relever cet UUID sur une installation d'exploitation. Les noms de
variables sont compatibles avec le garde des secrets proposé par l'agent Sécurité.

```bash
(
  set -e
  read -r -s -p 'Mot de passe de recette : ' DB_PASSWORD; echo
  read -r -p 'UUID de la nouvelle instance locale : ' MLC_QUALITY_MYSQL_UUID
  JWT_SECRET=$(openssl rand -hex 32)
  export DB_PASSWORD JWT_SECRET MLC_QUALITY_MYSQL_UUID
  MLC_QUALITY_MYSQL=true mvn -o -Dtest=MlcMysqlBootRecetteTest test
)
```

Le test impose une adresse locale fixe, un compte dédié et un schéma vide avant
l'amorçage. Il impose également un UUID de serveur attendu avant et après démarrage
et vérifie le compte SQL effectivement utilisé par Spring. Il démarre le contexte servlet et Hibernate en mode validate, vérifie
la base réellement utilisée, la présence du moteur de paie, Flyway, V1/V2/V3 et
l'absence de migrations en attente. Le serveur HTTP écoute sur un port local libre.
Le test est ignoré sans consentement explicite `MLC_QUALITY_MYSQL=true` ; une
ignorance n'est pas une validation. Il ne purge pas la base, ne restaure aucun
volume et ne modifie aucune migration existante. Pour répéter, préparer une
nouvelle fixture vide, sans suppression automatique. L'isolation physique reste
une responsabilité de l'opérateur : le nom local du schéma n'est pas une preuve
suffisante à lui seul.

Les tests JUnit/Spring/MySQL doivent être exécutés sur le candidat consolidé.
Ne pas lancer de CI distante avant vérification des quotas et autorisation.

## Congés : tests de non-régression (hypothèses métier à valider)

`mvn -o -Dtest=CongeServiceRecetteTest test`

Les trois cas ordinaires vérifient la règle actuellement codée (18 jours pour
12 mois complets, déduction des jours validés, plancher à zéro). Le quatrième
cas interdit qu'un total de jours validés négatif augmente artificiellement le
solde. Ce test est rouge sur main : 21 jours au lieu d'au plus 18. Le contrôleur
`CongeController.valider` ne vérifie pas que `jours` est strictement positif
avant `save`. Faire valider par RH le traitement des corrections historiques :
refus explicite ou neutralisation du total négatif, sans masquer l'anomalie.
Aucune nouvelle interprétation légale, correction métier, migration ou écriture
SQL n'est introduite dans ce patch.

## Extension v3 : transaction JPA et redemarrage reel

Ce patch complet remplace `mlc-qualite-recette-conges-boot-paie-v2.patch` ;
ne pas appliquer les deux. La commande de lancement reste identique.
Le meme test opt-in ajoute, exclusivement dans la fixture neuve :

- une ecriture de journal via le vrai `AuditService` avec flush JPA, verification
  JDBC dans la transaction, puis rollback et controle d'absence ;
- une ecriture de journal validee, avec marqueur UUID fictif ;
- la fermeture du premier contexte, un nouveau controle JDBC de l'identite
  de la fixture et du marqueur valide, puis un second demarrage Spring Boot ;
- validation Flyway/Hibernate a chaque demarrage, absence de rejeu des migrations,
  conservation du marqueur valide et absence du marqueur annule.

La preuve concerne la transaction du service AuditService et le partage de la
connexion transactionnelle JPA/JDBC ; elle ne prouve pas l'atomicite des
controleurs RH, qui necessitent leurs propres tests. Le marqueur valide reste
volontairement dans la fixture ; aucune suppression automatique. Le test ne
redemarre pas le serveur MySQL lui-meme et ne constitue pas une recette de
restauration apres sinistre. Le deuxieme demarrage ne doit pas etre lance sur
une autre instance. Toutes les donnees de ce test sont fictives.

## Extension V4 — candidat consolidé M15 uniquement

**Prérequis de compilation :** le candidat unique consolidé contient déjà M15 immuable, le raccord Backend/M15 et cette recette V4. Ne réappliquer aucune variante V3/V4 ou M15 séparée. Ce helper utilise les nouvelles classes et ne compile pas sur main seul. Aucun changement des migrations, des taux, des workflows ou du moteur par cette notice.

Sur une **nouvelle fixture MySQL 8** comme ci-dessus, la même commande opt-in
exerce le vrai proxy Spring de `ParametreEditionService` avec un compte DRH
fictif créé dans cette fixture. Le contexte de sécurité est injecté pour tester
les autorisations du service, pas la connexion HTTP. Un espion Mockito sur le
vrai AuditService appelle la vraie écriture puis déclenche une panne ciblée ;
le test exige que les 15 lignes et la trace soient visibles avant la panne et
qu'elles disparaissent ensemble après rollback, sans transaction englobante
de test. Deux versions fictives sont ensuite validées, puis une tentative de
doublon est rejetée. Les 15 valeurs sont comparées à la base et à la lecture
historique, ainsi que les traces, avant et après le redémarrage du contexte.
Les montants utilisés ici ne sont pas des paramètres légaux. Aucun nettoyage
automatique ni suppression. Le test d'échec de journal de M15 sur H2 est
conservé : V4 ajoute le vrai journal et MySQL dans le contexte complet.

Limites : ce scénario ne vérifie pas encore deux éditions concurrentes,
les appels HTTP de paie, une restauration MySQL ni le provisionnement MLC
approuvé. L'espion et les dépendances Spring/JPA doivent être validés par
Maven sur le candidat complet ; aucune exécution réelle MySQL n'est annoncée.
