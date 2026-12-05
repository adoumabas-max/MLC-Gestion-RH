# M11 — périmètre des postes MLC Cameroun

Base vérifiée : `169190c224e02287193b1ad90349ddbcd27bf97d`.

- Lister uniquement `MLC` après vérification du compte actuel en base.
- Créer seulement pour `MLC` avec rôle courant DRH ou MANAGER.
- Limiter la suppression existante au rôle courant DRH et à une requête unique
  conditionnée par l'identifiant ET la société. Identifiant inexistant ou étranger :
  même refus ; aucune opération de suppression de données réelles pendant la recette.
- Aucun changement des droits de lecture des comptes MLC, des règles métier,
  des migrations, des comptes de démonstration ou des secrets dans ce lot ciblé.

## Recette à exécuter sur une installation de test isolée

`mvn -Dtest=PosteCompanyAccessTest test` (JUnit/Mockito).
Puis vérifier avec Spring Security et MySQL fictif : session étrangère ou révoquée,
CSRF, rôles, absence de ligne étrangère dans la vue, comparaison des réponses pour
identifiants absents/étrangers, condition SQL de suppression et contraintes FK.
Utiliser le code société canonique `MLC` ; vérifier la collation MySQL et la politique
sur les codes non canoniques avant mise en service. Ne jamais utiliser la production.

La garde locale est autonome sur main ; lors de la consolidation, réutiliser la
politique AccountAccess commune si elle offre les mêmes garanties (compte actuel,
société et rôle), sans supprimer la condition SQL. Aucun fichier d'un autre lot
n'est modifié. Installations, bases, identifiants et sauvegardes indépendants.
