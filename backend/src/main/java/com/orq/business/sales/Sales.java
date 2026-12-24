package com.orq.business.sales;

import com.orq.business.auth.Actor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import java.math.*;
import java.time.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
@Transactional
class Sales {
    private final JdbcTemplate db;
    Sales(JdbcTemplate db){this.db=db;}
    record Line(@NotNull UUID product,@NotNull @Positive @Digits(integer=9,fraction=3) BigDecimal quantity,
                @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer=3,fraction=2) BigDecimal discount){}
    record Order(@NotNull UUID customer,@NotNull LocalDate due,@Size(max=500) String terms,
                 @NotEmpty @Size(max=40) List<@NotNull @Valid Line> items){}
    record Payment(@NotNull UUID id,@NotNull UUID sale,@NotNull @Positive @Digits(integer=16,fraction=2) BigDecimal amount,
                   @NotNull @Pattern(regexp="Virement|Espèces|Chèque|Carte") String method){}
    record Item(Line line,String name,BigDecimal price,BigDecimal tax,BigDecimal net,BigDecimal total){}
    static BigDecimal money(BigDecimal n){return n.setScale(2,RoundingMode.HALF_UP);}
    static Item calculate(Line l,String name,BigDecimal price,BigDecimal tax){
        BigDecimal net=money(price.multiply(l.quantity).multiply(BigDecimal.ONE.subtract(l.discount.movePointLeft(2))));
        return new Item(l,name,price,tax,net,net.add(money(net.multiply(tax.movePointLeft(2)))));
    }
    private void log(Actor a,String action) {
        db.update("insert into audit_logs(tenant_id,user_id,action) values(?,?,?)",a.tenant(),a.user(),action);
    }
    private Map<String,Object> one(String sql,Object... args){
        return db.queryForList(sql,args).stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
    }
    private int next(Actor a,String kind){
        db.queryForObject("select id from organizations where id=? for update",UUID.class,a.tenant());
        return db.queryForObject("select coalesce(max(serial),0)+1 from sales where tenant_id=? and kind=?",Integer.class,a.tenant(),kind);
    }
    private String kind(String type){return type.equals("quotes")?"DEV":"FAC";}
    @PostMapping("/{type:quotes|invoices}")
    UUID create(@AuthenticationPrincipal Actor a,@PathVariable String type,@Valid @RequestBody Order order){
        a.check("invoices.create");
        String kind=kind(type);
        int seq=next(a,kind);
        var client=one("""
           select c.name,o.name issuer from customers c join organizations o on o.id=c.tenant_id
           where c.tenant_id=? and c.id=? and not c.archived
           """,a.tenant(),order.customer);
        List<Item> items=new ArrayList<>();
        BigDecimal net=BigDecimal.ZERO,total=BigDecimal.ZERO;
        for(Line l:order.items){
            var row=one("select name,price,tax from products where tenant_id=? and id=? and not archived",a.tenant(),l.product);
            Item item=calculate(l,(String)row.get("name"),(BigDecimal)row.get("price"),(BigDecimal)row.get("tax"));
            items.add(item);
            net=net.add(item.net);
            total=total.add(item.total);
        }
        if(total.signum()<=0 || total.precision()>18) throw new ResponseStatusException(BAD_REQUEST);
        UUID id=UUID.randomUUID();
        db.update("""
            insert into sales(id,tenant_id,customer_id,customer_name,issuer,kind,serial,status,due,terms,net,total)
            values(?,?,?,?,?,?,?,?,?,?,?,?)
            """,id,a.tenant(),order.customer,client.get("name"),client.get("issuer"),kind,seq,
            kind.equals("DEV")?"Brouillon":"Émise",order.due,order.terms,net,total);
        for(Item i:items) db.update("""
            insert into sale_items(tenant_id,sale_id,product_id,name,quantity,price,tax,discount,net,total)
            values(?,?,?,?,?,?,?,?,?,?)
            """,a.tenant(),id,i.line.product,i.name,i.line.quantity,i.price,i.tax,i.line.discount,i.net,i.total);
        log(a,kind+"-"+seq+" créé · "+client.get("name"));
        return id;
    }
    @PostMapping("/quotes/{id}/{action:send|accept|reject|convert}")
    UUID transition(@AuthenticationPrincipal Actor a,@PathVariable UUID id,@PathVariable String action) {
        a.check("invoices.update");
        if(action.equals("convert"))a.check("invoices.create");
        var r=one("""
          select serial,status,due < (now() at time zone 'Africa/Casablanca')::date expired
          from sales where tenant_id=? and id=? and kind='DEV' for update
          """,a.tenant(),id);
        String expected=switch(action){case "send"->"Brouillon";case "convert"->"Accepté";default->"Envoyé";};
        if(!expected.equals(r.get("status")) || Boolean.TRUE.equals(r.get("expired"))) throw new ResponseStatusException(CONFLICT);
        String status=switch(action){case "send"->"Envoyé";case "accept"->"Accepté";case "reject"->"Refusé";default->"Converti";};
        db.update("update sales set status=?,updated_at=now() where tenant_id=? and id=?",status,a.tenant(),id);
        log(a,"DEV-"+r.get("serial")+" · "+status);
        if(!action.equals("convert"))return id;
        UUID invoice=UUID.randomUUID();
        int seq=next(a,"FAC");
        db.update("""
          insert into sales(id,tenant_id,customer_id,customer_name,issuer,kind,serial,status,due,terms,net,total,source_id)
          select ?,tenant_id,customer_id,customer_name,issuer,'FAC',?,'Émise',(now() at time zone 'Africa/Casablanca')::date+30,terms,net,total,id
          from sales where tenant_id=? and id=?
          """,invoice,seq,a.tenant(),id);
        db.update("""
          insert into sale_items(tenant_id,sale_id,product_id,name,quantity,price,tax,discount,net,total)
          select tenant_id,?,product_id,name,quantity,price,tax,discount,net,total from sale_items
          where tenant_id=? and sale_id=? order by created_at
          """,invoice,a.tenant(),id);
        log(a,"FAC-"+seq+" émise");
        return invoice;
    }
    @PostMapping("/payments")
    void pay(@AuthenticationPrincipal Actor a,@Valid @RequestBody Payment p){
        a.check("payments.manage");
        var sale=one("select serial,total-paid balance from sales where tenant_id=? and id=? and kind='FAC' for update",a.tenant(),p.sale);
        if(p.amount.compareTo((BigDecimal)sale.get("balance"))>0) throw new ResponseStatusException(CONFLICT);
        db.update("insert into payments(id,tenant_id,sale_id,amount,method) values(?,?,?,?,?)",p.id,a.tenant(),p.sale,p.amount,p.method);
        db.update("""
          update sales set paid=paid+?,status=case when paid+?=total then 'Payée' else 'Partielle' end,updated_at=now()
          where tenant_id=? and id=?
          """,p.amount,p.amount,a.tenant(),p.sale);
        log(a,"Règlement · FAC-"+sale.get("serial"));
    }
    @GetMapping("/payments")
    Object payments(@AuthenticationPrincipal Actor a){
        return db.queryForList("""
          select p.id,p.created_at,p.method,p.amount::text,s.serial,s.customer_name from payments p
          join sales s on s.id=p.sale_id and s.tenant_id=p.tenant_id where p.tenant_id=? order by p.created_at desc limit 100
          """,a.tenant());
    }
    @GetMapping("/{type:quotes|invoices}")
    Object list(@AuthenticationPrincipal Actor a,@PathVariable String type){
        return db.queryForList("""
          select id,kind,serial,customer_name,customer_id,due,created_at,total::text,paid::text,(total-paid)::text balance,
          case when due < (now() at time zone 'Africa/Casablanca')::date and status in ('Brouillon','Envoyé','Accepté') then 'Expiré'
          when due < (now() at time zone 'Africa/Casablanca')::date and kind='FAC' and paid<total then 'En retard'
          else status end status from sales where tenant_id=? and kind=? order by serial desc limit 100
          """,a.tenant(),kind(type));
    }
    @GetMapping("/{type:quotes|invoices}/{id}/pdf")
    ResponseEntity<byte[]> pdf(@AuthenticationPrincipal Actor a,@PathVariable String type,@PathVariable UUID id) throws java.io.IOException{
        var row=one("select * from sales where tenant_id=? and id=? and kind=?",a.tenant(),id,kind(type));
        var lines=db.queryForList("select * from sale_items where tenant_id=? and sale_id=? order by created_at",a.tenant(),id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
            .header("Content-Disposition","inline; filename="+kind(type)+"-"+row.get("serial")+".pdf")
            .body(SalePdf.render(row,lines));
    }
}
