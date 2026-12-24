# ORQ Business
Gestion commerciale des TPE et PME par ORQ SOLUTIONS. Projet en développement. Voir [suivi](docs/PROGRESS.md) et [architecture](docs/ARCHITECTURE.md).

## Installation locale
Docker Desktop en mode Linux avec Compose v2 ou supérieur. Node 22 pour initialiser le secret, ou remplir POSTGRES_PASSWORD manuellement avec une valeur aléatoire forte. À la racine, sur une installation neuve uniquement, copier .env.example vers .env avec `Copy-Item .env.example .env` sous PowerShell ou `cp .env.example .env` sous Linux et macOS.

```sh
node infrastructure/scripts/init.mjs
docker compose --profile dev-tools up -d --build --wait
docker compose ps
```
Ouvrir [ORQ](http://localhost), [santé](http://localhost/api/v1/health) et [Mailpit](http://localhost:8025). Sans le profil dev-tools, le SMTP de développement est absent. En cas de conflit sur le port 80, adapter HTTP_PORT et APP_URL ensemble. Ne pas modifier le mot de passe après initialisation de la base sans rotation dans PostgreSQL.

## Exploitation locale
```sh
docker compose logs --tail 80 backend
docker compose up -d --build frontend
docker compose up -d --build backend
docker compose --profile dev-tools down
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
