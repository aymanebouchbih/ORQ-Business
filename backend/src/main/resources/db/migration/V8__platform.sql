alter table organizations add column suspended boolean not null default false,
 add column onboarded boolean not null default true, add column sector varchar(100),
 add column language varchar(8) not null default 'fr', add column phone varchar(40), add column ice varchar(15),
 add column address varchar(300);
alter table users add column first_name varchar(80), add column last_name varchar(80), add column avatar bytea,
 add column disabled boolean not null default false, add column last_login timestamptz, add column pending_signup boolean not null default false;
alter table organization_members add column active boolean not null default true,
 add column removed boolean not null default false,add column invited_at timestamptz,
 add column last_login timestamptz, add column custom_access boolean not null default false;
alter table challenges add column id uuid default gen_random_uuid() unique,
 add column created_at timestamptz not null default now();
create unique index personal_challenge on challenges(email,purpose) where tenant_id is null;
create table permissions (code text primary key);
insert into permissions values ('customers.read'),('customers.create'),('customers.update'),('customers.delete'),
 ('invoices.read'),('invoices.create'),('invoices.update'),('payments.manage'),('products.manage'),
 ('inventory.manage'),('expenses.manage'),('reports.read'),('team.manage'),('settings.manage');
create table member_permissions (
 tenant_id uuid not null, user_id uuid not null, permission text not null references permissions,
 primary key(tenant_id,user_id,permission),foreign key(tenant_id,user_id) references organization_members on delete cascade
);
create table subscription_plans (
 code text primary key,name varchar(80) unique not null,price decimal(14,2) check(price>=0),
 currency varchar(3) not null default 'MAD',period text not null default 'mois',seats int not null check(seats>0),
 trial int not null default 14 check(trial>=0),active boolean not null default true,
 created_at timestamptz not null default now(),updated_at timestamptz not null default now()
);
insert into subscription_plans(code,name,seats) values ('starter','Starter',3),('business','Business',12),('pro','Pro',50);
create table plan_features(
 plan text references subscription_plans, feature text check(feature in ('core','operations','reports','automation','copilot')),
 primary key(plan,feature)
);
insert into plan_features values ('starter','core'),('business','core'),('business','operations'),('business','reports'),
 ('pro','core'),('pro','operations'),('pro','reports'),('pro','automation'),('pro','copilot');
create table subscriptions (
 tenant_id uuid primary key references organizations,plan text not null references subscription_plans,
 mode text not null default 'Manuel',seat_override int check(seat_override>0), trial_until date,
 created_at timestamptz not null default now(),updated_at timestamptz not null default now()
);
insert into subscriptions(tenant_id,plan,mode) select id,'pro','Démonstration' from organizations;
create function initial_plan() returns trigger language plpgsql as $$
begin
 insert into subscriptions(tenant_id,plan,mode,trial_until)
 select new.id,'pro','Démonstration',current_date+trial from subscription_plans where code='pro';
 return new;
end $$;
create trigger initial_subscription after insert on organizations for each row execute function initial_plan();
create table contact_requests(
 id uuid primary key default gen_random_uuid(), kind text not null, name varchar(120) not null,
 email varchar(254) not null, company varchar(120), message varchar(2000) not null,
 created_at timestamptz not null default now()
);
create table platform_admins(
 user_id uuid primary key references users, active boolean not null default true,
 authority text not null default 'SUPER' check(authority in ('SUPER','SUPPORT')),
 created_at timestamptz not null default now()
);
create table platform_sessions(
 hash text primary key,user_id uuid references platform_admins not null,
 expires timestamptz not null default now()+interval '20 minutes',created_at timestamptz not null default now()
);
create table platform_events(
 id uuid primary key default gen_random_uuid(), actor uuid not null references platform_admins,
 action text not null,target text not null,created_at timestamptz not null default now()
);
create table support_tickets(
 id uuid primary key default gen_random_uuid(),tenant_id uuid not null references organizations,
 user_id uuid not null references users, category varchar(80) not null,priority varchar(40) not null,
 subject varchar(120) not null,status text not null default 'Nouveau',
 created_at timestamptz not null default now(),updated_at timestamptz not null default now(),unique(tenant_id,id)
);
create index support_list on support_tickets(tenant_id,updated_at desc);
create table support_messages(
 id uuid primary key default gen_random_uuid(),tenant_id uuid not null,ticket_id uuid not null,
 user_id uuid not null references users,staff boolean not null,body varchar(4000) not null,
 document_id uuid,created_at timestamptz not null default now(),
 foreign key(tenant_id,ticket_id) references support_tickets(tenant_id,id)
);
alter table documents add unique(tenant_id,id);
alter table support_messages add foreign key(tenant_id,document_id) references documents(tenant_id,id);
create index support_thread on support_messages(tenant_id,ticket_id,created_at);
create index admin_activity on platform_events(created_at desc);
