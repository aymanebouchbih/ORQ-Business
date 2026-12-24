create table organizations (
    id uuid primary key default gen_random_uuid(),
    name varchar(120) not null check (length(trim(name)) > 0),
    currency char(3) not null default 'MAD',
    zone varchar(64) not null default 'Africa/Casablanca',
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
