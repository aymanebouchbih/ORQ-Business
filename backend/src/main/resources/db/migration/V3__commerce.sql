create table customers (
 id uuid primary key default gen_random_uuid(),
 tenant_id uuid not null references organizations,
 name varchar(120) not null, email varchar(254), phone varchar(40), ice varchar(15), notes text,
 archived boolean not null default false,
 created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
 unique(tenant_id,id)
);
create index customers_search on customers(tenant_id,name);
create table products (
 id uuid primary key default gen_random_uuid(),
 tenant_id uuid not null references organizations,
 name varchar(120) not null, sku varchar(40) not null,
 kind text not null check(kind in ('Produit','Service')),
 price decimal(16,2) not null check(price>=0), tax decimal(5,2) not null check(tax between 0 and 100),
 archived boolean not null default false,
 created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
 unique(tenant_id,id), unique(tenant_id,sku)
);
create table sales (
 id uuid primary key default gen_random_uuid(),
 tenant_id uuid not null references organizations,
 customer_id uuid not null, customer_name text not null, issuer text not null,
 kind text not null check(kind in ('DEV','FAC')),
 serial int not null, source_id uuid unique,
 status text not null check(status in ('Brouillon','Envoyé','Accepté','Refusé','Converti','Émise','Partielle','Payée')),
 due date not null, terms text,
 net decimal(18,2) not null check(net>=0), total decimal(18,2) not null check(total>0),
 paid decimal(18,2) not null default 0 check(paid between 0 and total),
 created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
 unique(tenant_id,id),unique(tenant_id,kind,serial),
 foreign key(tenant_id,customer_id) references customers(tenant_id,id),
 foreign key(tenant_id,source_id) references sales(tenant_id,id)
);
create index sales_timeline on sales(tenant_id,created_at desc);
create table sale_items (
 id uuid primary key default gen_random_uuid(),
 tenant_id uuid not null, sale_id uuid not null, product_id uuid not null,
 name text not null, quantity decimal(12,3) not null check(quantity>0),
 price decimal(16,2) not null, tax decimal(5,2) not null, discount decimal(5,2) not null check(discount between 0 and 100),
 net decimal(18,2) not null, total decimal(18,2) not null,
 created_at timestamptz not null default clock_timestamp(),
 foreign key(tenant_id,sale_id) references sales(tenant_id,id),
 foreign key(tenant_id,product_id) references products(tenant_id,id)
);
create index items_sale on sale_items(tenant_id,sale_id);
create table payments (
 id uuid primary key, tenant_id uuid not null, sale_id uuid not null,
 amount decimal(18,2) not null check(amount>0), method text not null,
 created_at timestamptz not null default now(),
 foreign key(tenant_id,sale_id) references sales(tenant_id,id)
);
create index payments_timeline on payments(tenant_id,created_at desc);
