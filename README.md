# ORQ Business
Gestion commerciale des TPE et PME par ORQ SOLUTIONS. Projet en développement. Voir [suivi](docs/PROGRESS.md) et [architecture](docs/ARCHITECTURE.md).

## Installation locale
Docker Desktop en mode Linux avec Compose v2 ou supérieur. Node 22 pour initialiser le secret, ou remplir POSTGRES_PASSWORD manuellement avec une valeur aléatoire forte. À la racine, sur une installation neuve uniquement, copier .env.example vers .env avec `Copy-Item .env.example .env` sous PowerShell ou `cp .env.example .env` sous Linux et macOS.

```sh
node infrastructure/scripts/init.mjs
docker compose --profile dev-tools up -d --build --wait
docker compose ps
```
Ouvrir [le site public](http://localhost), [la connexion](http://localhost/login), [l’inscription](http://localhost/register), [l’application](http://localhost/app), [la console réservée](http://localhost/admin), [santé](http://localhost/api/v1/health) et [Mailpit](http://localhost:8025). Sans le profil dev-tools, le SMTP de développement est absent. En cas de conflit sur le port 80, adapter HTTP_PORT et APP_URL ensemble. Ne pas modifier le mot de passe après initialisation de la base sans rotation dans PostgreSQL.

## Profils facultatifs
Pour les services supplémentaires, conserver les secrets initiaux et exécuter à nouveau le script d’initialisation si la configuration est antérieure à la phase 6.

```sh
node infrastructure/scripts/init.mjs
docker compose --profile dev-tools --profile documents --profile ai up -d --build --wait
docker compose --profile dev-tools --profile documents --profile ai ps
```

Configurer AI_ENABLED=true dans le fichier local pour utiliser le classifieur FastAPI. Les calculs restent dans Spring et la classification suit des règles en français. En cas d’indisponibilité, les règles locales prennent le relais. Aucun appel LLM. MinIO reste interne et stocke les pièces dans un volume séparé à sauvegarder en plus de PostgreSQL. L’image Bitnami Legacy est réservée aux essais locaux. Prévoir une distribution maintenue et des identifiants de service restreints pour toute autre utilisation.

## Invitations et e-mail
Dans Équipe, choisir Inviter puis saisir l’adresse et le rôle. Le message arrive dans Mailpit en développement. Le compte vérifié correspondant le retrouve dans son espace dès la première connexion, même pendant la configuration. L’enveloppe affiche les invitations en attente. La liste est actualisée toutes les 30 secondes dans l’espace métier. Le lien personnel est valable 30 minutes et ne crée pas de session. Les invitations acceptées, annulées, refusées ou remplacées ne sont plus utilisables. Aucun code de vérification ou de récupération n’est exposé dans la boîte interne.

L’application de développement n’envoie aucun e-mail public. Pour un environnement séparé, fournir APP_URL en HTTPS, SMTP_HOST, SMTP_PORT, SMTP_FROM et les identifiants SMTP_USERNAME et SMTP_PASSWORD via le gestionnaire de secrets. Activer SMTP_AUTH et SMTP_STARTTLS selon le serveur et exiger un transport sécurisé. Ne jamais exécuter les démonstrations ou tests sur ce serveur.

## Console ORQ SOLUTIONS
Aucun administrateur de plateforme n’est créé automatiquement. Le propriétaire d’une entreprise ne reçoit aucun droit sur la console. Seul un opérateur de base habilité peut rattacher un compte vérifié dédié, après vérification de son identité. Voir [la procédure d’accès](docs/PLATFORM.md). Aucun mot de passe administrateur par défaut.

## Exploitation locale
```sh
docker compose logs --tail 80 backend
docker compose up -d --build frontend
docker compose up -d --build backend
docker compose --profile dev-tools --profile documents --profile ai down
```
Le volume data persiste. Les migrations versionnées dans backend/src/main/resources/db/migration sont appliquées par Flyway au démarrage. Ne jamais modifier une migration appliquée.

## Sauvegarde et restauration
Avec les noms par défaut, conserver la sauvegarde hors dépôt dans un emplacement protégé. Tester la restauration dans une base distincte avant toute bascule.
```sh
docker compose exec postgres pg_dump -U orq -Fc -f /tmp/orq.dump orq_business
docker compose cp postgres:/tmp/orq.dump ./orq.dump
docker compose cp ./orq.dump postgres:/tmp/restore.dump
docker compose exec postgres createdb -U orq orq_restore
docker compose exec postgres pg_restore -U orq -d orq_restore --exit-on-error /tmp/restore.dump
```

## Préparation au déploiement
Utiliser un environnement et un volume neufs, des secrets distincts, un SMTP dédié et APP_URL en HTTPS. Prévoir un frontal TLS local transmettant X-Forwarded-Proto et Host. Vérifier avec `docker compose -f docker-compose.yml -f docker-compose.prod.yml config --quiet`. Aucun déploiement public validé.

## Essayer le MVP
Depuis [Connexion](http://localhost/login) dans l’environnement development, **Explorer la démo** ouvre un compte local partagé (demo@orq.test) sans mot de passe à copier. Ses données persistent. Utiliser uniquement des données fictives. Le sélecteur donne accès à Atlas Studio et Riad Design. Le bouton et la route de démo sont désactivés en production. Pour tester son propre espace, créer un compte puis ouvrir le lien reçu dans Mailpit. Les invitations nécessitent un compte vérifié à la même adresse. Elles sont visibles dans [la boîte de réception](http://localhost/app/inbox) et par e-mail. Le profil documents active le stockage des pièces.

Créer un client et un article, établir un devis, télécharger son PDF, déclarer son envoi, l’accepter et le convertir. Depuis Factures, enregistrer un premier paiement puis le solde. Le tableau de bord affiche le CA HT des factures émises sur la période, les encaissements selon leur date et le solde TTC actuel des factures de la période.

## Tests
À la racine avec Docker Desktop actif, Java 21, Maven 3.9, Node 22 et Chrome installé, démarrer la stack locale avec dev-tools puis exécuter les commandes suivantes. Les tests navigateur créent des comptes fictifs et des ventes dans la base de développement. Ne jamais les lancer sur des données réelles.
```sh
node infrastructure/scripts/health.mjs
node infrastructure/scripts/restore-check.mjs
mvn -f backend/pom.xml "-Dapi.version=1.44" verify
cd frontend
npm ci
npm run check
npm test
```
Sous PowerShell, utiliser npm.cmd et mvn.cmd si nécessaire. L’intégration Java démarre PostgreSQL via Testcontainers. Playwright teste l’application via Nginx. Le workflow CI installe Chromium. Les scénarios répétés rapidement peuvent déclencher la limite de tentatives, patienter une minute.

## Dépannage
Si le téléchargement d’une dépendance échoue, vérifier le réseau et le magasin de certificats puis relancer le build ciblé pour réutiliser le cache. Pour une erreur SMTP, contrôler le profil dev-tools. Pour un refus CSRF, vérifier que le navigateur utilise exactement APP_URL, port inclus. PostgreSQL reste interne. La surcharge docker-compose.local.yml permet un diagnostic avec les artefacts hôtes après mvn package et npm run build, en créant le répertoire frontend/.next/standalone/.next/static avant montage. Le démarrage standard utilise les Dockerfiles.
