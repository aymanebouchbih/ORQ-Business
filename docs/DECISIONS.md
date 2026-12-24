# Décisions
Le dossier courant est la racine du dépôt. Une origine via Nginx. PostgreSQL partagé, clés composées avec tenant_id pour les relations métier. Différer les services optionnels jusqu’au besoin.
Sessions opaques hachées, rotation atomique, CSRF par origine exacte et en-tête personnalisé. Utiliser JDBC transactionnel pour contrôler explicitement les requêtes tenant. Surcharge Compose locale pour les builds hôtes.

- Les documents partagent sales et sale_items, avec type, numéro unique par organisation et source de conversion unique. Une facture directe est émise immédiatement.
- Les montants voyagent en chaînes décimales et les calculs sont réalisés sur le serveur. Les hauteurs des barres sont des pourcentages entiers calculés par PostgreSQL.
- Découpler les indicateurs commerciaux des phases stocks et dépenses. Ne montrer que les métriques disponibles.
- Démo amorcée dans le seul environnement development. Mot de passe aléatoire régénéré au démarrage. Les comptes et ventes de test sont fictifs.
- Les dates des indicateurs utilisent Africa/Casablanca. L’interface actuelle est en français et les prix en MAD.
Phase 5. Les stocks sont indépendants de la facturation commerciale. Les sorties sont explicites. Les rôles OWNER, ADMIN et INVENTORY gèrent les stocks. Le prospect est affecté au créateur. Une conversion est définitive. Le contexte entreprise de la page est comparé à la session via X-ORQ-Tenant.
Le compte principal est créé automatiquement et reçoit les règlements clients. Les flux incluent les paiements fournisseurs, jamais le montant commandé seul. CSV protégé contre les formules. Les documents privés sont servis par le backend après filtrage tenant, taille limitée à 5 Mo. Profil MinIO optionnel de développement.
