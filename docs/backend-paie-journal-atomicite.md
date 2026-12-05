# MLC Cameroun — atomicité de la validation de paie (P0)

Base contrôlée : `169190c224e02287193b1ad90349ddbcd27bf97d`.
Sur main, `PaieController.valider` enregistre le bulletin puis appelle
`AuditService.tracer`, qui écrit dans le repository d'audit. Sans transaction
englobante, une panne entre les deux écritures peut laisser un bulletin sans
trace, ou une réponse en erreur avec deux écritures pourtant validées.
La transaction Spring `REQUIRED` de `valider` doit englober les deux repositories.
Les exceptions non contrôlées doivent remonter au proxy transactionnel ; ne pas
les absorber ni modifier l'audit en `REQUIRES_NEW` lors de la consolidation.

Recette H2 fictive : `mvn -o -Dtest=PaieJournalAtomiciteTest test` uniquement
dans une copie de développement isolée avec dépendances déjà disponibles.
Le test de panne appelle réellement le service d'audit puis lève une exception.
Le test ne possède pas de transaction englobante (NOT_SUPPORTED). Deux autres
cas vérifient le commit normal et le refus du doublon par la contrainte unique.
Le moteur réel est utilisé pour préparer un résultat de référence, mais le
service injecté dans le contrôleur est simulé. H2 ne valide pas MySQL/Flyway.
Aucun effacement de données réelles ni connexion extérieure ; base embarquée.

Consolidation : ce delta ne remplace pas les patches de primes, gardes numériques,
M15, sécurité ni formulaire. Sur le contrôleur consolidé, conserver l'annotation
sur le point d'entrée transactionnel final et adapter la recette au contrat
final de simulation (simulationId, période, paramètres figés, primes, acteur).
Le test de doublon séquentiel n'est pas une preuve de sécurité concurrente.
Ne modifier aucune migration ni aucun taux. Ne pas appliquer aveuglément ce
patch à un contrôleur déjà modifié. MySQL réel, concurrence et autorisations
restent des portes de recette obligatoires avant mise en service.
