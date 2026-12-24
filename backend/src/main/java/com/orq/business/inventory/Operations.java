package com.orq.business.inventory;

import com.orq.business.auth.Actor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
@Transactional
class Operations {
    private final JdbcTemplate db;
    Operations(JdbcTemplate db){this.db=db;}

    record Warehouse(@NotBlank @Size(max=120) String name){}
    record Supplier(@NotBlank @Size(max=120) String name,@Email @Size(max=254) String email,
                    @Size(max=40) String phone,@Size(max=300) String address){}
    record Item(@NotNull UUID product,@NotNull @Positive @Digits(integer=9,fraction=3) BigDecimal quantity,
                @NotNull @PositiveOrZero @Digits(integer=12,fraction=2) BigDecimal cost){}
    record Order(@NotNull UUID id,@NotNull UUID supplier,@NotNull UUID warehouse,@NotNull LocalDate expected,
                 @NotEmpty @Size(max=50) List<@NotNull @Valid Item> items){}
    record Receipt(@NotNull UUID id,@NotNull @Positive @Digits(integer=9,fraction=3) BigDecimal quantity){}
    record Move(@NotNull UUID id,@NotNull UUID product,@NotNull UUID warehouse,UUID destination,
                @NotNull @Pattern(regexp="Entrée|Sortie|Transfert|Inventaire|Seuil") String kind,
                @NotNull @PositiveOrZero @Digits(integer=9,fraction=3) BigDecimal quantity,
                @NotBlank @Size(max=300) String reason){}

    private UUID lock(Actor a){
        a.require("INVENTORY");
        return db.queryForObject("select id from organizations where id=? for update",UUID.class,a.tenant());
    }
    private void log(Actor a,String action){
        db.update("insert into audit_logs(tenant_id,user_id,action) values(?,?,?)",a.tenant(),a.user(),action);
    }
    private void exists(String sql,Object... args){
        if(db.queryForList(sql,args).isEmpty()) throw new ResponseStatusException(NOT_FOUND);
    }
    private void product(UUID tenant,UUID id){
        exists("select id from products where tenant_id=? and id=? and kind='Produit' and not archived for share",tenant,id);
    }
    @GetMapping("/warehouses")
    Object warehouses(@AuthenticationPrincipal Actor a){
        return db.queryForList("select id,name from warehouses where tenant_id=? order by name",a.tenant());
    }
    @PostMapping("/warehouses")
    UUID create(@AuthenticationPrincipal Actor a,@Valid @RequestBody Warehouse w){
        a.require("INVENTORY");
        log(a,"Dépôt créé · "+w.name);
        return db.queryForObject("insert into warehouses(tenant_id,name) values(?,?) returning id",UUID.class,a.tenant(),w.name.strip());
    }
    @GetMapping("/suppliers")
    Object suppliers(@AuthenticationPrincipal Actor a){
        return db.queryForList("select id,name,email,phone,address from suppliers where tenant_id=? order by name",a.tenant());
    }
    @PostMapping("/suppliers")
    UUID add(@AuthenticationPrincipal Actor a,@Valid @RequestBody Supplier s){
        a.require("INVENTORY","ACCOUNTANT");
        log(a,"Fournisseur créé · "+s.name);
        return db.queryForObject("insert into suppliers(tenant_id,name,email,phone,address) values(?,?,?,?,?) returning id",
            UUID.class,a.tenant(),s.name.strip(),s.email,s.phone,s.address);
    }
    @PutMapping("/suppliers/{id}")
    void edit(@AuthenticationPrincipal Actor a,@PathVariable UUID id,@Valid @RequestBody Supplier s){
        a.require("INVENTORY","ACCOUNTANT");
        if(db.update("update suppliers set name=?,email=?,phone=?,address=?,updated_at=now() where tenant_id=? and id=?",
            s.name.strip(),s.email,s.phone,s.address,a.tenant(),id)!=1)throw new ResponseStatusException(NOT_FOUND);
        log(a,"Fournisseur modifié · "+s.name);
    }
    @GetMapping("/inventory/products")
    Object products(@AuthenticationPrincipal Actor a){
        return db.queryForList("select id,name,sku from products where tenant_id=? and kind='Produit' and not archived order by name",a.tenant());
    }
    @GetMapping("/inventory")
    Object levels(@AuthenticationPrincipal Actor a){
        return db.queryForList("""
          select l.product_id,l.warehouse_id,p.name,p.sku,w.name warehouse,l.quantity::text,l.threshold::text,
          l.quantity<=l.threshold low, round(l.quantity*c.cost,2)::text valuation
          from stock_levels l join warehouses w on w.tenant_id=l.tenant_id and w.id=l.warehouse_id
          join products p on p.tenant_id=l.tenant_id and p.id=l.product_id
          left join lateral (
            select i.cost from purchase_order_items i join stock_movements m on m.tenant_id=i.tenant_id and m.item_id=i.id
            where i.tenant_id=l.tenant_id and i.product_id=l.product_id order by m.created_at desc limit 1
          ) c on true where l.tenant_id=? order by low desc,p.name,w.name
          """,a.tenant());
    }
    @GetMapping("/inventory/movements")
    Object history(@AuthenticationPrincipal Actor a,@RequestParam(defaultValue="0") int page){
        if(page<0||page>100000) throw new ResponseStatusException(BAD_REQUEST);
        return db.queryForList("""
          select m.id,m.kind,m.delta::text,m.reason,m.created_at,p.name,w.name warehouse,d.name destination,u.email
          from stock_movements m join products p on p.id=m.product_id and p.tenant_id=m.tenant_id
          join warehouses w on w.id=m.warehouse_id and w.tenant_id=m.tenant_id
          left join warehouses d on d.id=m.destination and d.tenant_id=m.tenant_id
          join users u on u.id=m.actor where m.tenant_id=? order by m.created_at desc,m.id limit 50 offset ?
          """,a.tenant(),page*50);
    }
    private BigDecimal level(UUID t,UUID w,UUID p){
        exists("select id from warehouses where tenant_id=? and id=?",t,w);
        db.update("insert into stock_levels(tenant_id,warehouse_id,product_id) values(?,?,?) on conflict do nothing",t,w,p);
        return db.queryForObject("select quantity from stock_levels where tenant_id=? and warehouse_id=? and product_id=? for update",
            BigDecimal.class,t,w,p);
    }
    private void adjust(UUID t,UUID w,UUID p,BigDecimal delta){
        if(db.update("""
            update stock_levels set quantity=quantity+?,updated_at=now()
            where tenant_id=? and warehouse_id=? and product_id=? and quantity+?>=0
            """,delta,t,w,p,delta)!=1) throw new ResponseStatusException(CONFLICT);
    }
    private void recordMove(Actor a,Move m,UUID item){
        UUID t=a.tenant();
        BigDecimal current=level(t,m.warehouse,m.product);
        if(m.kind.equals("Seuil")){
            db.update("update stock_levels set threshold=?,updated_at=now() where tenant_id=? and warehouse_id=? and product_id=?",
                m.quantity,t,m.warehouse,m.product);
            log(a,"Seuil modifié · "+m.product+" · "+m.quantity+" · "+m.reason);
            return;
        }
        boolean transfer=m.kind.equals("Transfert");
        if(transfer!=(m.destination!=null)||m.warehouse.equals(m.destination)
            ||(!m.kind.equals("Inventaire")&&m.quantity.signum()==0))throw new ResponseStatusException(BAD_REQUEST);
        BigDecimal delta=switch(m.kind){
            case "Inventaire" -> m.quantity.subtract(current);
            case "Sortie","Transfert" -> m.quantity.negate();
            default -> m.quantity;
        };
        adjust(t,m.warehouse,m.product,delta);
        if(transfer){
            level(t,m.destination,m.product);
            adjust(t,m.destination,m.product,m.quantity);
        }
        db.update("""
           insert into stock_movements(id,tenant_id,warehouse_id,product_id,destination,item_id,actor,kind,delta,reason)
           values(?,?,?,?,?,?,?,?,?,?)
           """,m.id,t,m.warehouse,m.product,m.destination,item,a.user(),m.kind,delta,m.reason);
        log(a,m.kind+" · "+delta+" · "+m.reason);
    }
    @PostMapping("/inventory/movements")
    void move(@AuthenticationPrincipal Actor a,@Valid @RequestBody Move m){
        product(lock(a),m.product);
        recordMove(a,m,null);
    }
    @PostMapping("/purchases")
    void order(@AuthenticationPrincipal Actor a,@Valid @RequestBody Order o){
        UUID t=lock(a);
        exists("select id from warehouses where tenant_id=? and id=?",t,o.warehouse);
        exists("select id from suppliers where tenant_id=? and id=?",t,o.supplier);
        Integer serial=db.queryForObject("""
          insert into purchase_orders(id,tenant_id,supplier_id,warehouse_id,expected,serial)
          select ?,?,?,?,?,coalesce(max(serial),0)+1 from purchase_orders where tenant_id=? returning serial
          """,Integer.class,o.id,t,o.supplier,o.warehouse,o.expected,t);
        for(Item i:o.items){
            product(t,i.product);
            db.update("insert into purchase_order_items(tenant_id,order_id,product_id,quantity,cost) values(?,?,?,?,?)",
                t,o.id,i.product,i.quantity,i.cost);
        }
        log(a,"Commande BC-"+serial+" créée");
    }
    @GetMapping("/purchases")
    Object orders(@AuthenticationPrincipal Actor a){
        return db.queryForList("""
          select o.id,o.serial,o.expected,i.id item,p.name,s.name supplier,w.name warehouse,
          i.quantity::text,i.received::text,(i.quantity-i.received)::text remaining,
          round(i.quantity*i.cost,2)::text total,case when i.received=i.quantity then 'Reçue'
          when i.received>0 then 'Partielle' else 'En attente' end status
          from purchase_orders o join purchase_order_items i on i.order_id=o.id and i.tenant_id=o.tenant_id
          join suppliers s on s.id=o.supplier_id and s.tenant_id=o.tenant_id
          join warehouses w on w.id=o.warehouse_id and w.tenant_id=o.tenant_id
          join products p on p.id=i.product_id and p.tenant_id=o.tenant_id
          where o.tenant_id=? order by o.serial desc,p.name
          """,a.tenant());
    }
    @PostMapping("/purchases/items/{id}/receive")
    void receive(@AuthenticationPrincipal Actor a,@PathVariable UUID id,@Valid @RequestBody Receipt r){
        UUID t=lock(a);
        var item=db.queryForList("""
           select o.serial,o.warehouse_id,i.product_id,i.quantity-i.received remaining
           from purchase_order_items i join purchase_orders o on o.tenant_id=i.tenant_id and o.id=i.order_id
           where i.tenant_id=? and i.id=? for update
           """,t,id).stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        if(r.quantity.compareTo((BigDecimal)item.get("remaining"))>0)throw new ResponseStatusException(CONFLICT);
        db.update("update purchase_order_items set received=received+? where tenant_id=? and id=?",r.quantity,t,id);
        recordMove(a,new Move(r.id,(UUID)item.get("product_id"),(UUID)item.get("warehouse_id"),null,
            "Réception",r.quantity,"BC-"+item.get("serial")),id);
    }
}
