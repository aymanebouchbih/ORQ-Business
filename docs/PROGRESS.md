# Suivi ORQ Business

## État local
- Phase 1 validée. Dockerfiles multi-stage, Compose standard avec dev-tools, Nginx, PostgreSQL, Next.js et Spring Boot. Cinq services healthy, sonde HTTP vérifiée. Les premiers délais de téléchargement sont résolus.
- Phase 2. Sessions opaques et rotation, BCrypt, inscription vérifiée, organisations multiples et rôles applicatifs. Contrôle du tenant et des droits en base. Administration plateforme et gestion fine des permissions à compléter.
- Phase 3. Interface française, clair/sombre, barre latérale, recherche et indicateurs calculés. Chrome vérifié à 375, 390, 768, 1024, 1440 et 1920 px sur connexion, tableau de bord, formulaire devis et factures.
- Phase 4. Clients, catalogue, archivage, devis multi-lignes, transitions, factures, PDF, paiements et indicateurs. Parcours inscription Mailpit → création → conversion → paiement partiel et solde validé dans Chrome.

## Limites et prochaine tâche
Priorité à la stabilisation du MVP. Étendre la pagination et la recherche aux sélecteurs (50 éléments) et aux ventes (100 dernières). Ajouter la prévisualisation chiffrée avant émission, l’envoi SMTP de documents, les avoirs et les exports. Compléter les fiches CRM, les tests concurrents et la protection contre les changements d’entreprise dans plusieurs onglets. Prévoir polices Unicode pour PDF, anglais et RTL. Les PDF actuels utilisent Helvetica et remplacent les glyphes absents.
Aucun lancement production validé. Prévoir audit de sécurité, tests de restauration, validation métier et fiscale, tests CI distants et revue des dépendances. Phases 5 à 8 non livrées.

## Dernière validation
Build Docker standard et contrôle TypeScript réussis. IdentityTest sur Testcontainers PostgreSQL : 1 test intégré réussi. Playwright Chrome : 3 scénarios réussis, dont invitation refusée au mauvais compte, lecture seule, réinitialisation à usage unique et révocation des sessions. Le traitement interne des erreurs conserve le code 403. Le workflow GitHub Actions est préparé, sans exécution distante.
Phase 5 : API et écrans prospects, stocks, fournisseurs et achats validés. 2 tests Java dont concurrence et isolation, 1 parcours Playwright avec stocks aux six largeurs. Suite : trésorerie et dettes fournisseurs.
Phase 6 : soldes, dettes fournisseurs, dépenses, rapports et exports testés. Documents : validation Java OK, intégration MinIO à confirmer. Phase 7 : classification déterministe uniquement.
