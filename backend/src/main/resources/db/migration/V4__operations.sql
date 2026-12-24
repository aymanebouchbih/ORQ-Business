create table leads (
 id uuid primary key default gen_random_uuid(), tenant_id uuid not null references organizations,
 name varchar(120) not null, email varchar(254), estimate numeric(16,2) not null check(estimate>=0),
 stage text not null default 'Nouveau' check(stage in ('Nouveau','Qualifié','Proposition','Converti','Perdu')),
 owner_id uuid not null, next_action text, follow_up date, customer_id uuid,
 created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
 unique(tenant_id,id), foreign key(tenant_id,owner_id) references organization_members,
 foreign key(tenant_id,customer_id) references customers(tenant_id,id)
);
create table lead_events (
 id uuid primary key default gen_random_uuid(), tenant_id uuid not null, lead_id uuid not null,
 actor uuid not null references users, note text not null, created_at timestamptz not null default now(),
 foreign key(tenant_id,lead_id) references leads(tenant_id,id)
);
create index lead_history on lead_events(tenant_id,lead_id,created_at);
create table warehouses (
 id uuid primary key default gen_random_uuid(), tenant_id uuid not null references organizations,
 name varchar(120) not null, created_at timestamptz not null default now(),
 unique(tenant_id,name), unique(tenant_id,id)
);
create table suppliers (
 id uuid primary key default gen_random_uuid(), tenant_id uuid not null references organizations,
 name varchar(120) not null, email varchar(254), phone varchar(40), address varchar(300),
 created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
 unique(tenant_id,name), unique(tenant_id,id)
);
create table purchase_orders (
 id uuid primary key, tenant_id uuid not null references organizations, serial int not null,
 supplier_id uuid not null, warehouse_id uuid not null, expected date not null,
 created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
 unique(tenant_id,id), unique(tenant_id,serial),
 foreign key(tenant_id,supplier_id) references suppliers(tenant_id,id),
 foreign key(tenant_id,warehouse_id) references warehouses(tenant_id,id)
);
create table purchase_order_items (
 id uuid primary key default gen_random_uuid(), tenant_id uuid not null, order_id uuid not null,
 product_id uuid not null, quantity numeric(12,3) not null check(quantity>0),
 received numeric(12,3) not null default 0 check(received between 0 and quantity),
 cost numeric(14,2) not null check(cost>=0), created_at timestamptz not null default now(),
 unique(tenant_id,id), unique(tenant_id,order_id,product_id),
 foreign key(tenant_id,order_id) references purchase_orders(tenant_id,id),
 foreign key(tenant_id,product_id) references products(tenant_id,id)
);
create table stock_levels (
 tenant_id uuid not null, warehouse_id uuid not null, product_id uuid not null,
 quantity numeric(16,3) not null default 0 check(quantity>=0),
 threshold numeric(12,3) not null default 0 check(threshold>=0),
 updated_at timestamptz not null default now(),
 primary key(tenant_id,warehouse_id,product_id),
 foreign key(tenant_id,warehouse_id) references warehouses(tenant_id,id),
 foreign key(tenant_id,product_id) references products(tenant_id,id)
);
create table stock_movements (
 id uuid primary key, tenant_id uuid not null, warehouse_id uuid not null, product_id uuid not null,
 destination uuid, item_id uuid, actor uuid not null references users,
 kind text not null check(kind in ('Entrée','Sortie','Transfert','Inventaire','Réception')),
 delta numeric(16,3) not null, reason varchar(300) not null, created_at timestamptz not null default now(),
 foreign key(tenant_id,warehouse_id,product_id) references stock_levels,
 foreign key(tenant_id,destination,product_id) references stock_levels,
 foreign key(tenant_id,item_id) references purchase_order_items(tenant_id,id),
 check(destination is null or destination<>warehouse_id)
);
create index movements_timeline on stock_movements(tenant_id,created_at desc);
create index orders_timeline on purchase_orders(tenant_id,created_at desc);
