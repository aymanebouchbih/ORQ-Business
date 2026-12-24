# Suivi ORQ Business

## État local
- Installation. Retrait du modèle d’environnement du dépôt. Initialisation directe du fichier local avec Node 22.
- GitHub. Exclusions étendues aux variantes de fichiers d’environnement, clés privées et sauvegardes locales. Les migrations Flyway restent suivies.
- Phase 1 validée. Dockerfiles multi-stage, Compose standard avec dev-tools, Nginx, PostgreSQL, Next.js et Spring Boot. Cinq services healthy, sonde HTTP vérifiée. Les premiers délais de téléchargement sont résolus.
- Phase 2. Sessions opaques et rotation, BCrypt, inscription vérifiée, organisations multiples et rôles applicatifs. Contrôle du tenant et des droits en base. Administration plateforme et gestion fine des permissions à compléter.
- Phase 3. Interface française, clair/sombre, barre latérale, recherche et indicateurs calculés. Chrome vérifié à 375, 390, 768, 1024, 1440 et 1920 px sur connexion, tableau de bord, formulaire devis et factures.
- Phase 4. Clients, catalogue, archivage, devis multi-lignes, transitions, factures, PDF, paiements et indicateurs. Parcours inscription Mailpit → création → conversion → paiement partiel et solde validé dans Chrome.
- Phase 5. Prospects, conversion, commandes et réceptions partielles, transferts et inventaires. Contrôles concurrents et isolation vérifiés sur PostgreSQL.
- Phase 6. Trésorerie, dépenses, règlements fournisseurs, rapports CSV et PDF. Import privé et restitution d’un PDF sur MinIO avec contrôle interentreprises.
- Phase 7. Classification déterministe en français dans FastAPI, repli local, six règles quotidiennes et notifications internes. Aucun LLM, OCR ou RAG.
- Phase 8. Workflow GitHub Actions préparé, contrôle de restauration PostgreSQL réussi sur serveur temporaire en mémoire. Pas de déploiement public ni de CI distante exécutée.

## Extension SaaS
- A. Site public, aperçus de la démo, tarifs dynamiques, SEO, demandes de présentation et de contact.
- B. Inscription, vérification, configuration reprenable en deux étapes, préférences de langue et devise. Interface française et calculs en MAD.
- C. Équipe, accès par membre, invitations, profil, sessions et transfert de propriété. Seul le titulaire de l’adresse vérifiée peut répondre aux invitations.
- D. Console /admin et API de plateforme isolées. Provisionnement opérateur uniquement, voir docs/PLATFORM.md. Aucun administrateur réel créé.
- E. Formules et plafonds, abonnement manuel, support et pièces jointes partagées explicitement.
- F. Tests sur environnement de développement local. L’e-mail est capté par Mailpit. Les mots de passe et codes restent hors de la messagerie interne.

## Suite
Avant toute commercialisation, effectuer une revue de sécurité indépendante, renforcer le second facteur de la console, préparer SMTP et TLS, valider les textes contractuels et les règles fiscales, tester la restauration des objets MinIO et valider la CI sur une machine propre. Limites connues du cœur métier : certains sélecteurs limités à 50 fiches et ventes aux 100 derniers documents, PDF Helvetica sans couverture Unicode complète, avoirs et envoi commercial de PDF à compléter. L’essai est informatif et les abonnements restent manuels. Prévoir une politique de rétention pour les messages et journaux.

## Dernière validation locale
Six tests Java, deux tests Python et cinq scénarios Playwright réussis. Les scénarios vérifient notamment les six largeurs publiques, la reprise après rechargement, les invitations acceptées depuis Mailpit et depuis /app/inbox, le refus pour le mauvais compte, l’annulation et la non-réutilisation. Le test serveur couvre les privilèges de plateforme, les statuts et les pièces du support sont à approfondir dans la console avec un compte opérateur dédié. Les profils documents, ai et dev-tools sont activés pour les tests locaux.
