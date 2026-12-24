create table invitation_messages (
 id uuid primary key,
 tenant_id uuid not null references organizations,
 email varchar(254) not null,
 role text not null,
 status text not null default 'En attente' check(status in ('En attente','Acceptée','Refusée','Annulée','Remplacée')),
 created_at timestamptz not null default now(),
 expires timestamptz not null,
 updated_at timestamptz not null default now()
);
create index inbox_by_recipient on invitation_messages(email,created_at desc);
insert into invitation_messages(id,tenant_id,email,role,created_at,expires)
 select id,tenant_id,email,role,created_at,expires from challenges where purpose='invite';
create function record_invitation_message() returns trigger language plpgsql as $$
begin
 if tg_op='INSERT' then
   insert into invitation_messages(id,tenant_id,email,role,created_at,expires)
     values(new.id,new.tenant_id,new.email,new.role,new.created_at,new.expires);
 else
   update invitation_messages set status='Annulée',updated_at=now() where id=old.id and status='En attente';
 end if;
 return null;
end $$;
create trigger invitation_received after insert on challenges for each row
 when(new.purpose='invite') execute function record_invitation_message();
create trigger invitation_removed after delete on challenges for each row
 when(old.purpose='invite') execute function record_invitation_message();
