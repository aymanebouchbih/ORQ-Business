# Architecture
```mermaid
flowchart LR
 Navigateur --> Nginx
 Nginx -->|/| Next.js
 Nginx -->|/api/v1| Spring
 Spring --> PostgreSQL
 Spring -. SMTP local .-> Mailpit
```
Monolithe modulaire Java. Une origine HTTP, services internes sans port publié. Flyway possède le schéma.

## Accès
```mermaid
sequenceDiagram
 Navigateur->>Spring: Inscription avec organisation
 Spring->>Mailpit: Lien à usage unique
 Navigateur->>Spring: Vérification puis connexion
 Spring-->>Navigateur: Cookies HttpOnly
 Navigateur->>Spring: Requête API
 Spring->>PostgreSQL: Session, membre, rôle et tenant
 Spring-->>Navigateur: Données autorisées
 Navigateur->>Spring: Renouvellement après expiration
 Spring->>PostgreSQL: Rotation atomique
```

## Données
```mermaid
erDiagram
 users ||--o{ organization_members : appartient
 organizations ||--o{ organization_members : regroupe
 organization_members ||--o{ sessions : autorise
 organizations ||--o{ customers : gere
 organizations ||--o{ products : propose
 customers ||--o{ sales : recoit
 sales ||--|{ sale_items : contient
 products ||--o{ sale_items : reference
 sales ||--o{ payments : encaisse
```

## Vente
```mermaid
flowchart LR
 Brouillon --> Envoyé
 Envoyé --> Accepté
 Envoyé --> Refusé
 Accepté --> Converti --> Facture
 Facture --> Partielle --> Payée
 Facture --> Payée
```
Le statut envoyé est déclaré manuellement. La conversion fixe une échéance à 30 jours. Prix et taux du catalogue sont figés par ligne. Le serveur arrondit le net remisé puis la TVA au centime HALF_UP. Le numéro est attribué sous verrou de l’organisation. Le paiement verrouille la facture, rejette le dépassement et possède un identifiant unique.

## Achats et stocks
```mermaid
flowchart LR
 Fournisseur --> Commande
 Commande --> Lignes
 Lignes --> Réception
 Réception --> Mouvement
 Mouvement --> Disponibilité
 Disponibilité --> Alerte
```
Les quantités sont décimales à trois positions. La réception est partielle ou totale par ligne. Un verrou sur l’organisation sérialise les mouvements, le stock reste positif ou nul. L’identifiant unique du mouvement protège les réessais. Les transferts mettent à jour deux dépôts dans une transaction. La valorisation indicative utilise le dernier coût HT reçu pour le produit, tous dépôts de l’organisation confondus.

## Plateforme et habilitations
```mermaid
flowchart LR
 Nginx --> NextJS
 NextJS --> Public["/ et pages commerciales"]
 NextJS --> Entreprise["/app"]
 NextJS --> Console["/admin"]
 Nginx --> API["Spring /api/v1"]
 API --> Client["Session entreprise + droits + formule"]
 API --> Staff["Session plateforme + habilitation"]
 Client --> SQL[(PostgreSQL)]
 Staff --> SQL
 Client --> MinIO
 Client --> Classifieur["FastAPI facultatif"]
```
Les groupes de routes séparent les layouts. La console est protégée sur /api/v1/admin, avec une authentification distincte. Les outils d’assistance ne peuvent obtenir une pièce que via un message du ticket. Le rôle entreprise est vérifié à chaque requête avec les droits personnalisés. Les sessions sont révoquées à la modification des accès. Le filtre d’entreprise demeure obligatoire dans les requêtes métier.

## Invitations
```mermaid
sequenceDiagram
 Responsable->>API: Adresse et rôle
 API->>PostgreSQL: Vérifier la limite et créer le défi
 PostgreSQL->>PostgreSQL: Inscrire un message sans jeton
 API->>SMTP: Envoyer le lien nominatif
 Destinataire->>API: Connexion avec adresse vérifiée
 API->>Destinataire: Boîte personnelle
 Destinataire->>API: Accepter depuis le message ou le lien
 API->>PostgreSQL: Consommer le défi, vérifier les places, créer le membre et sélectionner son entreprise
```
La clé du message et le hachage du lien désignent le même défi. Un échec de la transaction annule l’ensemble des écritures. Les codes de connexion de la console restent exclusivement dans l’e-mail.
