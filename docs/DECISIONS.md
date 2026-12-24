# Décisions
Le dossier courant est la racine du dépôt. Une origine via Nginx. PostgreSQL partagé, clés composées avec tenant_id pour les relations métier. Différer les services optionnels jusqu’au besoin.
Sessions opaques hachées, rotation atomique, CSRF par origine exacte et en-tête personnalisé. Utiliser JDBC transactionnel pour contrôler explicitement les requêtes tenant. Surcharge Compose locale pour les builds hôtes.
