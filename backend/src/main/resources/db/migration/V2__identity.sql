create table users (
 id uuid primary key default gen_random_uuid(),
 email varchar(254) unique not null,
 password_hash text not null,
 verified boolean not null default false,
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now()
);
create table organization_members (
 tenant_id uuid references organizations not null,
 user_id uuid references users not null,
 role text not null check(role in ('OWNER','ADMIN','COMMERCIAL','ACCOUNTANT','INVENTORY','VIEWER')),
 created_at timestamptz not null default now(),
 primary key(tenant_id,user_id)
);
create index memberships_by_user on organization_members(user_id);
create table sessions (
 id uuid primary key default gen_random_uuid(),
 tenant_id uuid not null,
 user_id uuid not null,
 foreign key(tenant_id,user_id) references organization_members on delete cascade,
 access_hash text unique not null,
 refresh_hash text unique not null,
 access_until timestamptz not null default now()+interval '15 minutes',
 expires timestamptz not null default now()+interval '7 days',
 created_at timestamptz not null default now()
);
create index sessions_user on sessions(user_id);
create table challenges (
 hash text primary key,
 email text not null,
 purpose text not null,
 tenant_id uuid references organizations,
 role text,
 expires timestamptz not null default now()+interval '30 minutes',
 unique(email,purpose,tenant_id)
);
create table audit_logs (
 id uuid primary key default gen_random_uuid(),
 tenant_id uuid not null references organizations,
 user_id uuid not null references users,
 action text not null,
 created_at timestamptz not null default now()
);
create index audit_timeline on audit_logs(tenant_id,created_at desc);
