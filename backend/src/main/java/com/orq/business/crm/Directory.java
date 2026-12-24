package com.orq.business.crm;

import com.orq.business.auth.Actor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import java.math.BigDecimal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
@Transactional
class Directory {
    private final JdbcTemplate db;
    Directory(JdbcTemplate db){this.db=db;}
    record Customer(@NotBlank @Size(max=120) String name,@Email @Size(max=254) String email,
                    @Size(max=40) String phone,@Pattern(regexp="([0-9]{15})?") String ice,@Size(max=2000) String notes){}
    record Product(@NotBlank @Size(max=120) String name,@NotBlank @Size(max=40) String sku,
                   @NotNull @Pattern(regexp="Produit|Service") String kind,
                   @NotNull @PositiveOrZero @Digits(integer=14,fraction=2) BigDecimal price,
                   @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer=3,fraction=2) BigDecimal tax){}
    private void changed(Actor a,int count,String action) {
        if(count!=1) throw new ResponseStatusException(NOT_FOUND);
        db.update("insert into audit_logs(tenant_id,user_id,action) values(?,?,?)",a.tenant(),a.user(),action);
    }
    @GetMapping("/{type:customers|products}")
    Object list(@AuthenticationPrincipal Actor a,@PathVariable String type,@RequestParam(defaultValue="") String q,
                @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="false") boolean archived) {
        if(page<0 || page>100000) throw new ResponseStatusException(BAD_REQUEST);
        String select=type.equals("customers")?"id,name,phone,email,ice,notes":"id,name,sku,kind,price::text,tax::text";
        return db.queryForList("select "+select+" from "+type+
            " where tenant_id=? and archived=? and name ilike ? order by name,id limit 50 offset ?",a.tenant(),archived,"%"+q+"%",page*50);
    }
    @PostMapping("/customers")
    UUID customer(@AuthenticationPrincipal Actor a,@Valid @RequestBody Customer c){
        a.require("COMMERCIAL");
        UUID id=UUID.randomUUID();
        changed(a,db.update("insert into customers(tenant_id,id,name,email,phone,ice,notes) values(?,?,?,?,?,?,?)",
            a.tenant(),id,c.name,c.email,c.phone,c.ice,c.notes),"Client créé · "+c.name);
        return id;
    }
    @PutMapping("/customers/{id}")
    void edit(@AuthenticationPrincipal Actor a,@PathVariable UUID id,@Valid @RequestBody Customer c){
        a.require("COMMERCIAL");
        changed(a,db.update("update customers set name=?,email=?,phone=?,ice=?,notes=?,updated_at=now() where tenant_id=? and id=?",
            c.name,c.email,c.phone,c.ice,c.notes,a.tenant(),id),"Client modifié · "+c.name);
    }
    @PostMapping("/products")
    UUID product(@AuthenticationPrincipal Actor a,@Valid @RequestBody Product p){
        a.require("COMMERCIAL","INVENTORY");
        UUID id=UUID.randomUUID();
        changed(a,db.update("insert into products(tenant_id,id,name,sku,kind,price,tax) values(?,?,?,?,?,?,?)",
            a.tenant(),id,p.name,p.sku,p.kind,p.price,p.tax),"Catalogue · "+p.name);
        return id;
    }
    @PutMapping("/products/{id}")
    void editProduct(@AuthenticationPrincipal Actor a,@PathVariable UUID id,@Valid @RequestBody Product p){
        a.require("COMMERCIAL","INVENTORY");
        changed(a,db.update("update products set name=?,sku=?,kind=?,price=?,tax=?,updated_at=now() where tenant_id=? and id=?",
            p.name,p.sku,p.kind,p.price,p.tax,a.tenant(),id),"Catalogue modifié · "+p.name);
    }
    @PostMapping("/{type:customers|products}/{id}/archive")
    void archive(@AuthenticationPrincipal Actor a,@PathVariable String type,@PathVariable UUID id,@RequestParam boolean value){
        if(type.equals("products")) a.require("COMMERCIAL","INVENTORY"); else a.require("COMMERCIAL");
        changed(a,db.update("update "+type+" set archived=?,updated_at=now() where tenant_id=? and id=?",value,a.tenant(),id),
            (value?"Archivage · ":"Restauration · ")+id);
    }
}
