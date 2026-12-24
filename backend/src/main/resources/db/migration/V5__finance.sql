create table treasury_accounts (
 id uuid primary key default gen_random_uuid(), tenant_id uuid not null references organizations,
 name varchar(120) not null, opening numeric(16,2) not null default 0,
 main boolean not null default false, created_at timestamptz not null default now(),
 unique(tenant_id,id), unique(tenant_id,name)
);
create unique index one_main_account on treasury_accounts(tenant_id) where main;
insert into treasury_accounts(tenant_id,name,main) select id,'Compte principal',true from organizations;
create function create_main_account() returns trigger language plpgsql as $$
begin
 insert into treasury_accounts(tenant_id,name,main) values(new.id,'Compte principal',true);
 return new;
end $$;
create trigger default_account after insert on organizations for each row execute function create_main_account();
alter table payments add column account_id uuid;
update payments p set account_id=a.id from treasury_accounts a where a.tenant_id=p.tenant_id and a.main;
alter table payments alter column account_id set not null;
alter table payments add foreign key(tenant_id,account_id) references treasury_accounts(tenant_id,id);
create function default_payment_account() returns trigger language plpgsql as $$
begin
 if new.account_id is null then
   select id into new.account_id from treasury_accounts where tenant_id=new.tenant_id and main;
 end if;
 return new;
end $$;
create trigger payment_account before insert on payments for each row execute function default_payment_account();
create table expenses (
 id uuid primary key, tenant_id uuid not null, account_id uuid not null,
 kind text not null check(kind in ('Dépense','Revenu')), label varchar(120) not null, category varchar(80) not null,
 amount numeric(16,2) not null check(amount>0), method text not null, booked date not null,
 actor uuid not null references users, created_at timestamptz not null default now(),
 foreign key(tenant_id,account_id) references treasury_accounts(tenant_id,id)
);
create index expenses_timeline on expenses(tenant_id,booked);
create table supplier_bills (
 id uuid primary key, tenant_id uuid not null, supplier_id uuid not null, order_id uuid not null,
 reference varchar(80) not null, due date not null, amount numeric(16,2) not null check(amount>0),
 paid numeric(16,2) not null default 0 check(paid between 0 and amount),
 created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
 unique(tenant_id,supplier_id,reference), unique(tenant_id,id),
 foreign key(tenant_id,supplier_id) references suppliers(tenant_id,id),
 foreign key(tenant_id,order_id) references purchase_orders(tenant_id,id)
);
create table supplier_payments (
 id uuid primary key, tenant_id uuid not null, bill_id uuid not null, account_id uuid not null,
 amount numeric(16,2) not null check(amount>0), method text not null, actor uuid not null references users,
 created_at timestamptz not null default now(),
 foreign key(tenant_id,bill_id) references supplier_bills(tenant_id,id),
 foreign key(tenant_id,account_id) references treasury_accounts(tenant_id,id)
);
create index supplier_payments_timeline on supplier_payments(tenant_id,created_at);
create view cash_flows as
 select p.id,p.tenant_id,p.account_id,(p.created_at at time zone 'Africa/Casablanca')::date booked,
 p.created_at,p.amount delta,'FAC-'||s.serial||' · '||s.customer_name label,'Encaissement' category,p.method
 from payments p join sales s on s.tenant_id=p.tenant_id and s.id=p.sale_id
 union all
 select e.id,e.tenant_id,e.account_id,e.booked,e.created_at,case when e.kind='Revenu' then e.amount else -e.amount end,
 e.label,e.category,e.method from expenses e
 union all
 select p.id,p.tenant_id,p.account_id,(p.created_at at time zone 'Africa/Casablanca')::date,
 p.created_at,-p.amount,b.reference||' · '||s.name,'Fournisseur',p.method
 from supplier_payments p join supplier_bills b on b.tenant_id=p.tenant_id and b.id=p.bill_id
 join suppliers s on s.id=b.supplier_id and s.tenant_id=b.tenant_id;
