# MLC Cameroun — recette navigateur M05

Base vérifiée : `169190c224e02287193b1ad90349ddbcd27bf97d`, blob HTML `ee91017dd4db99791b4cdaab1501217f1a15cd1b`.

La sélection du salarié et de la sanction doit être explicite ; la date des faits et un motif non blanc sont obligatoires. La réponse du salarié reste facultative, conformément au contrat HTTP existant. Le candidat consolidé ajoute au contrôleur les contrôles serveur de ce contrat et une transaction englobant l’audit ; aucune nouvelle valeur de sanction, règle réglementaire ou migration.

Exécution locale, avec Python 3, beautifulsoup4, Playwright et Chromium déjà disponibles :

```sh
python scripts/test_discipline_form_browser.py
```

Si nécessaire, indiquer le chemin d'un Chromium local via `MLC_CHROMIUM`. Le test extrait le formulaire Thymeleaf, remplace la liste dynamique par une option fictive (ou aucune), bloque les requêtes et intercepte l'événement submit pour vérifier FormData sans POST réel. Aucun serveur ni donnée réelle. Le test n'est pas ajouté aux workflows distants.

Pour reproduire la régression avant correction : exporter le template du commit de base vers un fichier local et passer son chemin via `MLC_DISCIPLINE_TEMPLATE` en exécutant le même test ; six scénarios doivent échouer et les deux cas valides réussir.

À vérifier en recette intégrée : rendu Thymeleaf, CSRF, rôles DRH/MANAGER, exécution des contrôles serveur des identifiants, date, motif, sanction et appartenance MLC ; rollback réel de la persistance et de l’audit. Les contraintes HTML ne protègent pas contre les requêtes forgées. La réponse facultative ne constitue pas une décision sur la procédure disciplinaire légale. Aucun changement du contrat de simulation paie, qui dépend du Backend.
