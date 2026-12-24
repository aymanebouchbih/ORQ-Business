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
