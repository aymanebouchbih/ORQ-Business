create table automation_rules (
 tenant_id uuid not null references organizations, topic text not null, enabled boolean not null,
 hour int not null check(hour between 0 and 23), updated_at timestamptz not null default now(),
 primary key(tenant_id,topic)
);
create table automation_executions (
 id uuid primary key default gen_random_uuid(), tenant_id uuid not null, topic text not null,
 run_date date not null, status text not null, message text, created_at timestamptz not null default now(),
 foreign key(tenant_id,topic) references automation_rules(tenant_id,topic),
 unique(tenant_id,topic,run_date),unique(tenant_id,id)
);
create table notifications (
 id uuid primary key default gen_random_uuid(),tenant_id uuid not null, execution_id uuid not null unique,
 message text not null, created_at timestamptz not null default now(),
 foreign key(tenant_id,execution_id) references automation_executions(tenant_id,id)
);
create index notification_feed on notifications(tenant_id,created_at desc);
