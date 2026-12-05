# MLC Cameroun — séquence consolidée d'installation et de recette P0

**Statut : procédure proposée, NO GO exploitation.** Base contrôlée le 5 décembre 2026 :
[`169190c`](https://github.com/adoumabas-max/MLC-Gestion-RH/commit/169190c224e02287193b1ad90349ddbcd27bf97d).
[PR 3](https://github.com/adoumabas-max/MLC-Gestion-RH/pull/3) : `0c0436d97bf18b10c49c203a8f4f18ae232a13bb`, ouverte, brouillon.
Les seules différences de la PR 3 sont le workflow d'audit, le test SQL et son profil.
Aucune migration ni configuration de production n'est modifiée par cette notice.

## 1. Préconditions et ordre d'intégration (sur copie locale seulement)

- Reprendre la base contrôlée ; examiner le diff de la PR 3 sans déclencher ses workflows.
- Appliquer une seule fois le candidat unique de 50 chemins intégrant la sécurité et les deux configurations de test H2 sur la PR 3 vérifiée (`0c0436d97bf18b10c49c203a8f4f18ae232a13bb`). Ne pas superposer les anciens candidats, les patches M15 séparés, ni le raccord Backend. Le candidat contient déjà la version M15 complète, le moteur et le contrôleur de simulation/validation, les tests de recette Qualité V4 et les protections d’accès aux bulletins, déclarations et salariés disponibles. La présence du code n'est pas une preuve de compilation ou de conformité.
- Les validations serveur W3/W4 et la transaction W5 sont incluses ; les tests de rollback réels et les droits de départ à la date effective restent à valider. Le contrôle des droits MySQL et les procédures DevOps doivent être exécutés sur le candidat unique, jamais sur une variante obsolète.
- Aucun des trois patches accessibles ne contient de migration ou de procédure d’écriture approuvée pour le provisionnement initial à 15 clés. Ne pas présumer sa disponibilité, sa validation, ni son intégration.

## 2. Installation de recette uniquement

Utiliser une instance MySQL 8 neuve, isolée, avec données exclusivement fictives ; aucun montage, tunnel, identifiant ou réseau permettant un accès à une installation d'exploitation. Vérifier l'identité du serveur et du schéma depuis une console indépendante. Pour la recette automatisée V4, reprendre exactement l'identité de fixture `mlc_rh_quality_ci` / `mlc_quality_ci` prévue dans `docs/qualite-recette-demarrage-mysql.md` (avec son compte de migration de recette). Ne pas réutiliser cette identité pour l'exploitation.

L'installation cible MLC devra conserver une instance, une base, un compte d'exécution, un compte de migration, un secret JWT et des clés et sauvegardes propres ; suivre le contrôle des droits existant. Ne pas exécuter le GRANT de démonstration du README sur l'installation cible. Vérifier les privilèges effectifs et le refus d'accès à un deuxième schéma fictif. Séparer les comptes migration/exécution pour la future installation ; la recette V4 utilise un compte de fixture habilité à migrer et ne prouve pas encore cette séparation. Sur la fixture uniquement, le raccord prévu dans la procédure DevOps existante utilise SPRING_FLYWAY_URL, SPRING_FLYWAY_USER et SPRING_FLYWAY_PASSWORD distincts du compte applicatif ; vérifier la même identité de serveur et de schéma avant démarrage. Aucun secret ni valeur par défaut réelle ne doit être fourni.

`application.yml` active Flyway (`classpath:db/migration`) et Hibernate `ddl-auto: validate` ; `application-prod.yml` exige `DB_PASSWORD` et `JWT_SECRET`, mais ne retire pas les migrations de démonstration. Les variables de connexion Spring doivent être explicitement configurées pour chaque fixture ; vérifier l'identité JDBC effective avant tout démarrage. Ne pas imprimer les identifiants, mots de passe, secrets ou empreintes de mots de passe. Ne pas démarrer le profil par défaut à l'aveugle.

Sur le poste de recette, après vérification de l'environnement et des dépendances Maven locales :

```sh
mvn -o clean verify
```

Puis exécuter la commande opt-in de recette MySQL V4 documentée dans `docs/qualite-recette-demarrage-mysql.md`, avec mot de passe fictif, UUID vérifié et secret de recette indépendant. Le test ignoré par défaut n'est pas une réussite. Si Maven ou les dépendances locales manquent, arrêt : pas de CI distante sans vérification du quota gratuit. Aucun de ces démarrages n'a été exécuté pendant cette consolidation.

## 3. Migrations et provisionnement initial M15 : deux portes bloquantes

Migrations présentes dans main, vérifiées sur GitHub :

| Fichier | Blob Git |
|---|---|
| `V1__schema.sql` | `dc02a4d17181a60cca338cdca7e265068f77d854` |
| `V2__seed.sql` | `491b98879066f224e0971d10955f37cc2c74b694` |
| `V3__temps.sql` | `a3f77a631168cbabf7c66e0e8948e38a4e9b0032` |

Ne modifier ni rejouer manuellement ces migrations. Ne pas utiliser `clean`, `repair`, `baseline` ou `ddl-auto=update` pour masquer un problème. V1 crée `parametre(cle,valeur,date_effet)` avec unicité `(cle,date_effet)`. V2 insère des données de démonstration, deux sociétés (MLC et une autre), des salariés, contrats et comptes. Elle est donc acceptable uniquement pour la fixture de recette. Une installation cible ne doit jamais être exposée au réseau tant que le provisionnement MLC seul et la neutralisation des données/comptes de démonstration ne sont pas démontrés. La solution approuvée doit préserver les migrations existantes ; aucune suppression de données n'est proposée ici.

V2 insère seulement quatre clés M15 (`smig`, `plafond_cnps`, `pvid`, `cac`) au 1er janvier 2026. `DataInitializer.run` appelle `courant()` et ne crée aucun jeu complet approuvé. Le démarrage peut donc réussir avec les valeurs de compatibilité alors que le calcul strict `aLaDate`/`pourPeriode` échoue. Le patch d'édition exige une date au premier jour d'un mois **futur**. Au 5 décembre 2026, son premier jour possible est le 1er janvier 2027. Il ne permet pas à lui seul de provisionner décembre 2026 ou les périodes antérieures. Un provisionnement initial contrôlé, atomique, audité, validé par DRH/Finance et distinct de l'édition ordinaire reste nécessaire. Ne pas antidater, compléter au jugé, ni changer les taux ou barèmes. Ne pas réutiliser les paramètres fictifs de la recette pour la paie réelle.

## 4. Contrôles SQL non destructifs sur la fixture (après démarrage)

Après vérification indépendante de l'identité du serveur, contrôler les migrations attendues via Flyway validate et l'historique (ne pas imprimer les détails sensibles). Relever les seuls agrégats suivants ; ils ne montrent ni valeur de paie, ni compte individuel. Les noms de tables/colonnes correspondent à V1.

```sql
SELECT COUNT(*) AS societes_hors_mlc FROM societe WHERE code <> 'MLC';
SELECT COUNT(*) AS comptes_hors_mlc FROM utilisateur WHERE societe IS NULL OR societe <> 'MLC';
SELECT COUNT(*) AS salaries_hors_mlc FROM salarie WHERE societe <> 'MLC';
SELECT date_effet, COUNT(*) AS lignes, COUNT(DISTINCT cle) AS cles_distinctes,
       SUM(CASE WHEN cle IN ('pvid_sal','pvid_pat','alloc_fam','accident_travail',
          'cfc_sal','cfc_pat','fne','cac','part_frais_pro','plafond_cnps',
          'abatt_forfait_irpp','smig','bareme_irpp','bareme_rav','bareme_tdl')
          THEN 1 ELSE 0 END) AS cles_attendues
FROM parametre GROUP BY date_effet ORDER BY date_effet;
```

Pour l'exploitation cible : aucun enregistrement hors MLC ; aucun compte de démonstration (les trois compteurs ne détectent pas un compte de démonstration MLC, contrôle séparé obligatoire). Les versions modernes doivent avoir 15 lignes, 15 clés distinctes, 15 clés attendues, être valides selon `ParametresCodec`, posséder une référence d'approbation contrôlée et être applicables aux périodes réellement utilisées. Le jeu historique V2 est identifiable par ses quatre clés et ne vaut pas approbation. En outre, le 1er janvier 2026 est déjà occupé : ajouterVersion refuse toute date existante. Ne pas compléter les quatre lignes V2 sur place ni écraser leur historique. La recette V4 crée des versions futures fictives ; elle ne démontre pas la paie de décembre 2026 sur une installation neuve. Les agrégats sont des diagnostics structurels, jamais un visa métier ou une preuve d'atomicité. Exécuter aussi les tests de redémarrage, de rollback, de concurrence et d'accès croisés sur MySQL réel. Ne pas corriger les données à partir de ces requêtes.

## 5. Critères de remise au superviseur

GO recette seulement sur un candidat unique identifié par empreinte, compilé intégralement, ayant passé les tests P0 JUnit/Spring/MySQL/Flyway et la restauration indépendante. GO exploitation seulement après approbation des paramètres, provisionnement initial compatible avec les périodes à traiter, neutralisation des comptes/données de démonstration, preuve de séparation des comptes, sauvegarde restaurée et validation métier. Aucune procédure d'accès ou de démarrage production n'est exécutée ici. Le projet General Dispatch est hors périmètre.

## 6. Arbitrage des variantes accessibles

Le candidat sécurité à 50 chemins remplace les versions à 36 chemins. Les trois blocs divergents ont été comparés : le contrôleur de paie sécurisé est conservé, le test M15 reprend les propriétés H2 du superviseur, le test de journal de paie conserve le compte fictif et AccountAccess tout en rétablissant le dialecte H2 explicite. Aucune règle de paie, migration, configuration d’exploitation ou nouveau module modifié par cet arbitrage. Le démarrage JUnit/Spring/MySQL reste à prouver.
