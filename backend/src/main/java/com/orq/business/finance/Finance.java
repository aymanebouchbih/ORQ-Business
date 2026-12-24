package com.orq.business.finance;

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
import java.time.ZoneId;
import org.springframework.http.*;

@RestController
@RequestMapping("/api/v1")
@Transactional
class Finance {
    private final JdbcTemplate db;
    Finance(JdbcTemplate db){this.db=db;}
    record Account(@NotBlank @Size(max=120) String name,@NotNull @Digits(integer=14,fraction=2) BigDecimal opening){}
    record Entry(@NotNull UUID id,@NotNull UUID account,@NotNull @Pattern(regexp="Revenu|Dépense") String kind,
                 @NotBlank @Size(max=120) String label,@NotBlank @Size(max=80) String category,@NotNull LocalDate booked,
                 @NotNull @Positive @Digits(integer=14,fraction=2) BigDecimal amount,
                 @NotNull @Pattern(regexp="Carte|Virement|Espèces|Chèque") String method){}
    record Bill(@NotNull UUID id,@NotNull UUID orderId,@NotBlank @Size(max=80) String reference,
                @NotNull LocalDate due,@NotNull @Positive @Digits(integer=14,fraction=2) BigDecimal amount){}
    record Pay(@NotNull UUID id,@NotNull UUID account,@NotNull @Positive @Digits(integer=14,fraction=2) BigDecimal amount,
               @NotNull @Pattern(regexp="Carte|Virement|Espèces|Chèque") String method){}
    private void log(Actor a,String action){
        db.update("insert into audit_logs(tenant_id,user_id,action) values(?,?,?)",a.tenant(),a.user(),action);
    }
    private void period(LocalDate start,LocalDate end){
        if(end.isBefore(start)||end.toEpochDay()-start.toEpochDay()>365) throw new ResponseStatusException(BAD_REQUEST);
    }
    @GetMapping("/treasury/accounts")
    Object accounts(@AuthenticationPrincipal Actor a){
        return db.queryForList("""
            select a.id,a.name,a.main,(a.opening+coalesce(sum(f.delta),0))::text balance
            from treasury_accounts a left join cash_flows f on f.account_id=a.id and f.tenant_id=a.tenant_id
            where a.tenant_id=? group by a.id order by a.main desc,a.name
            """,a.tenant());
    }
    @PostMapping("/treasury/accounts")
    void account(@AuthenticationPrincipal Actor a,@Valid @RequestBody Account input){
        a.check("expenses.manage");
        db.update("insert into treasury_accounts(tenant_id,name,opening) values(?,?,?)",a.tenant(),input.name.strip(),input.opening);
        log(a,"Compte créé · "+input.name);
    }
    @PostMapping("/expenses")
    void entry(@AuthenticationPrincipal Actor a,@Valid @RequestBody Entry e){
        a.check("expenses.manage");
        if(e.booked.isAfter(LocalDate.now(ZoneId.of("Africa/Casablanca"))))throw new ResponseStatusException(BAD_REQUEST);
        db.update("""
           insert into expenses(id,tenant_id,account_id,kind,label,category,booked,amount,method,actor)
           values(?,?,?,?,?,?,?,?,?,?)
           """,e.id,a.tenant(),e.account,e.kind,e.label,e.category,e.booked,e.amount,e.method,a.user());
        log(a,e.kind+" · "+e.label);
    }
    @GetMapping("/purchases/bills")
    Object bills(@AuthenticationPrincipal Actor a){
        return db.queryForList("""
            select b.id,b.reference,b.due,b.amount::text,(b.amount-b.paid)::text remaining,s.name,o.serial
            from supplier_bills b join suppliers s on s.tenant_id=b.tenant_id and s.id=b.supplier_id
            join purchase_orders o on o.tenant_id=b.tenant_id and o.id=b.order_id
            where b.tenant_id=? order by (b.paid=b.amount),b.due
            """,a.tenant());
    }
    @PostMapping("/purchases/bills")
    void addBill(@AuthenticationPrincipal Actor a,@Valid @RequestBody Bill b){
        a.check("expenses.manage");
        if(db.update("""
           insert into supplier_bills(id,tenant_id,order_id,supplier_id,reference,due,amount)
           select ?,tenant_id,id,supplier_id,?,?,? from purchase_orders where tenant_id=? and id=?
           """,b.id,b.reference.strip(),b.due,b.amount,a.tenant(),b.orderId)!=1)throw new ResponseStatusException(NOT_FOUND);
        log(a,"Facture fournisseur · "+b.reference);
    }
    @PostMapping("/purchases/bills/{id}/payments")
    void pay(@AuthenticationPrincipal Actor a,@PathVariable UUID id,@Valid @RequestBody Pay p){
        a.check("expenses.manage");
        if(db.update("""
           update supplier_bills set paid=paid+?,updated_at=now() where tenant_id=? and id=? and paid+?<=amount
           """,p.amount,a.tenant(),id,p.amount)!=1)throw new ResponseStatusException(CONFLICT);
        db.update("insert into supplier_payments(id,tenant_id,bill_id,account_id,amount,method,actor) values(?,?,?,?,?,?,?)",
            p.id,a.tenant(),id,p.account,p.amount,p.method,a.user());
        log(a,"Paiement fournisseur · "+id);
    }
    private List<Map<String,Object>> movements(Actor a,LocalDate start,LocalDate end,int limit,int offset){
        period(start,end);
        return db.queryForList("""
          select f.id,f.booked,f.label,f.category,f.method,t.name,f.delta::text amount
          from cash_flows f join treasury_accounts t on t.id=f.account_id and t.tenant_id=f.tenant_id
          where f.tenant_id=? and f.booked between ? and ? order by f.booked desc,f.created_at desc,f.id limit ? offset ?
          """,a.tenant(),start,end,limit,offset);
    }
    @GetMapping({"/reports/cash","/treasury/flows"})
    Object report(@AuthenticationPrincipal Actor a,@RequestParam LocalDate start,@RequestParam LocalDate end,
                  @RequestParam(defaultValue="0") int page){
        if(page<0||page>100000) throw new ResponseStatusException(BAD_REQUEST);
        var rows=movements(a,start,end,50,page*50);
        var totals=db.queryForMap("""
           select coalesce(sum(delta) filter(where delta>0),0)::text incoming,
           coalesce(-sum(delta) filter(where delta<0),0)::text outgoing,
           coalesce(sum(delta),0)::text net,
           (select coalesce(sum(amount-paid),0)::text from supplier_bills where tenant_id=?) debt,
           (select coalesce(sum(total-paid),0)::text from sales where tenant_id=? and kind='FAC') owed
           from cash_flows where tenant_id=? and booked between ? and ?
           """,a.tenant(),a.tenant(),a.tenant(),start,end);
        var categories=db.queryForList("""
           select category,(-sum(delta))::text amount,round(100*sum(delta)/sum(sum(delta)) over())::int share
           from cash_flows where tenant_id=? and booked between ? and ? and delta<0 group by category order by sum(delta)
           """,a.tenant(),start,end);
        var top=db.queryForList("""
           select customer_name name,sum(net)::text amount from sales where tenant_id=? and kind='FAC'
           and (created_at at time zone 'Africa/Casablanca')::date between ? and ?
           group by customer_id,customer_name order by sum(net) desc limit 5
           """,a.tenant(),start,end);
        return Map.of("totals",totals,"categories",a.features().contains("reports")?categories:List.of(),"customers",a.features().contains("reports")?top:List.of(),"rows",rows);
    }
    @GetMapping("/reports/cash/{format:csv|pdf}")
    ResponseEntity<byte[]> export(@AuthenticationPrincipal Actor a,@RequestParam LocalDate start,@RequestParam LocalDate end,
                                  @PathVariable String format) throws java.io.IOException{
        var rows=movements(a,start,end,5001,0);
        if(rows.size()>5000)throw new ResponseStatusException(PAYLOAD_TOO_LARGE);
        return ResponseEntity.ok().header("Content-Disposition","attachment; filename=ORQ-"+start+"-"+end+"."+format)
            .contentType(format.equals("csv")?MediaType.parseMediaType("text/csv;charset=UTF-8"):MediaType.APPLICATION_PDF)
            .body(format.equals("csv")?CashExport.csv(rows):CashExport.pdf(rows,start,end));
    }
}
