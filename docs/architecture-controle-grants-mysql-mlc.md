# MLC Cameroun — recette des droits MySQL d'une installation indépendante

Base de référence : `169190c224e02287193b1ad90349ddbcd27bf97d`.
Contrôle complémentaire au provisionnement et à l'inventaire d'isolation ;
aucune modification des migrations ou du moteur de paie.

## Risque constaté

Le GRANT de démonstration du README vise `mlc_rh.*`. En MySQL 8, avec
`partial_revokes=OFF`, `_` est un joker dans les droits au niveau du schéma :
le même motif peut correspondre, par exemple, au schéma fictif `mlcXrh`.
La correction documentaire échappe `_` dans le GRANT de démonstration.
Avec `partial_revokes=ON`, le nom non échappé est littéral. Ne pas modifier
ce réglage global pour appliquer le patch. Préférer un nom sans `%` ni `_`
pour une nouvelle installation, sans renommer de base existante.

Référence : https://dev.mysql.com/doc/refman/8.0/en/grant.html

## Politique de recette proposée (hors production)

- Un compte MySQL d'exécution propre à MLC, lié à un hôte explicite, uniquement
  SELECT/INSERT/UPDATE/DELETE sur son schéma. Aucun privilège global (hors USAGE),
  aucun rôle, aucune délégation, aucun droit sur un autre schéma.
- Compte de migration Flyway indépendant, à privilèges temporaires et contrôlés.
  La configuration actuelle ne sépare pas encore ces comptes : ne pas activer
  cette politique tant que ce raccord n'a pas été validé sur MySQL réel.
- Serveur/instance, identifiants, JWT et sauvegardes indépendants. Ce contrôle ne
  prouve pas à lui seul l'identité du serveur ni l'indépendance des installations.

Sur une instance **jetable et fictive uniquement**, collecter avec le compte
applicatif, via une session authentifiée et sans mot de passe sur la ligne de
commande, les résultats des lectures suivantes :

```sql
SELECT DATABASE(), CURRENT_USER(), @@GLOBAL.server_uuid;
SELECT @@GLOBAL.partial_revokes, @@GLOBAL.mandatory_roles;
SHOW GRANTS FOR CURRENT_USER();
```

Comparer les trois premières valeurs à l'inventaire d'installation vérifié.
Fournir au script uniquement les lignes de `SHOW GRANTS` sans en-tête (une par
ligne, sans point-virgule), avec les valeurs de la seconde lecture. Ne pas
conserver ni partager les captures contenant des données d'accès. Exemple
exclusivement fictif, pour les valeurs OFF et chaîne vide :

```sh
python3 scripts/architecture/check_mlc_mysql_grants.py \
  --schema mlc_rh --user mlcapp --host localhost \
  --partial-revokes OFF --mandatory-roles '' < grants-fictifs.txt
```

Le code retour 0 indique uniquement que le transcript fourni satisfait la
politique syntaxique restrictive ; il ne certifie pas la connexion réelle.
Tout format inconnu est refusé. Pour le test MySQL final, vérifier aussi que
le compte ne peut ni lire ni modifier un second schéma fictif aux noms
similaires, et que les objets à contexte DEFINER, vues et routines ne permettent
pas d'accès indirect. Ne jamais utiliser de données réelles. Les tests de
restauration, Spring Boot, Flyway et l'indépendance des secrets restent séparés.

## Tests locaux reproductibles sans service externe

```sh
python3 -m unittest discover -s scripts/architecture -p test_mlc_mysql_grants.py -v
```

Les tests utilisent des transcripts fictifs ; ils ne démontrent pas les
privilèges réellement attribués sur MySQL. Aucun SQL de création, suppression,
migration ou attribution de droits n'est exécuté par le script.
