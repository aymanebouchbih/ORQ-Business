create table documents (
 id uuid primary key, tenant_id uuid not null references organizations, actor uuid not null references users,
 name varchar(120) not null, mime text not null, size_bytes int not null check(size_bytes between 1 and 5242880),
 customer_id uuid, supplier_id uuid, product_id uuid, sale_id uuid,
 created_at timestamptz not null default now(),
 check(num_nonnulls(customer_id,supplier_id,product_id,sale_id)<=1),
 foreign key(tenant_id,customer_id) references customers(tenant_id,id),
 foreign key(tenant_id,supplier_id) references suppliers(tenant_id,id),
 foreign key(tenant_id,product_id) references products(tenant_id,id),
 foreign key(tenant_id,sale_id) references sales(tenant_id,id)
);
create index documents_timeline on documents(tenant_id,created_at desc);
