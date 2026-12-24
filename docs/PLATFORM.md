# Accès opérateur ORQ SOLUTIONS

## Attribution initiale
La table platform_admins est distincte des appartenances aux entreprises. Aucun compte réel n’a été habilité par les migrations. Le profil SUPPORT est limité aux tickets, à leurs pièces expressément partagées et aux demandes commerciales. SUPER accède en plus aux opérations globales. Aucun des deux profils ne confère une session client.

Un opérateur PostgreSQL autorisé contrôle l’identité et l’UUID d’un compte nominatif dédié déjà vérifié. En local seulement, ouvrir psql avec `docker compose exec postgres psql -U orq -d orq_business`. Utiliser une adresse et un UUID préalablement vérifiés. La procédure suivante est réservée à l’opérateur. Elle ne s’exécute ni au démarrage ni à l’inscription.

```sql
\prompt 'UUID du compte habilité ' uid
\prompt 'Adresse vérifiée ' mail
\prompt 'Profil autorisé (SUPER ou SUPPORT) ' profile
begin;
insert into platform_admins(user_id,authority)
 select id, :'profile' from users
 where id=:'uid'::uuid and email=lower(:'mail') and verified and not disabled
 and email not in ('demo@orq.test','lecture@orq.test');
insert into platform_events(actor,action,target)
 select user_id,'Habilitation opérateur',authority from platform_admins
 where user_id=:'uid'::uuid and authority=:'profile' and created_at=now();
commit;
```

Vérifier que chaque insertion a produit une ligne. Ne jamais attribuer de privilège à un compte client, partagé ou de démonstration. En cas de retrait, désactiver l’habilitation et révoquer les sessions dans une même transaction, puis contrôler le journal.

```sql
\prompt 'UUID à révoquer ' uid
begin;
update platform_admins set active=false where user_id=:'uid'::uuid;
delete from platform_sessions where user_id=:'uid'::uuid;
delete from challenges where purpose='platform' and email=(select email from users where id=:'uid'::uuid);
insert into platform_events(actor,action,target)
 select user_id,'Révocation opérateur',authority from platform_admins where user_id=:'uid'::uuid;
commit;
```

## Connexion
Ouvrir /admin, fournir le mot de passe puis le code à usage unique reçu par e-mail sous cinq minutes. Le cookie réservé à /api/v1/admin expire après 20 minutes. Les opérations sensibles demandent de nouveau le mot de passe. L’espace ne propose aucune usurpation de session. La récupération publique de mot de passe est bloquée pour les administrateurs actifs.

## Avant commercialisation
Les essais locaux utilisent Mailpit, consultable sur la machine. Le code e-mail ne constitue pas une validation de sécurité en production. Prévoir un second facteur indépendant renforcé, une procédure de récupération des comptes privilégiés, des journaux externes de l’opérateur, la revue des habilitations, le contrôle des sessions et des limites en concurrence. Configurer un SMTP et un domaine vérifiés, TLS, la rotation des secrets, la sauvegarde des objets privés et la supervision. Examiner les pages contractuelles et les conditions commerciales avant publication.
