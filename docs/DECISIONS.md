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

- V7. Le service FastAPI ne reçoit que la question. Les calculs restent dans Spring, sans SQL produit par un modèle. Unicité par règle, entreprise et date locale. Aucun envoi externe automatique.
- V8. Le site, le compte, l’application et la console partagent Next.js et le proxy. Les habilitations de plateforme sont attribuées hors interface. Les offres sont manuelles. Les plafonds initiaux proposés sont 3, 12 et 50 places, avec 14 jours d’essai et prix non configurés.
- V9. Une invitation est délivrée par deux canaux. La boîte interne est personnelle et liée à l’adresse vérifiée. Le lien reçu par e-mail exige une authentification. Les invitations restent utilisables 30 minutes. Les e-mails de développement sont remis à Mailpit uniquement.
- Git. Seul le modèle `.env.example` à la racine est autorisé parmi les fichiers `.env*`. Laisser les mots de passe vides dans ce modèle. Le script d’initialisation génère les mots de passe PostgreSQL et MinIO en local.
