package com.orq.business.crm;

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
@RequestMapping("/api/v1/leads")
@Transactional
class Leads {
    private final JdbcTemplate db;
    Leads(JdbcTemplate db){this.db=db;}
    record Lead(@NotBlank @Size(max=120) String name,@Email @Size(max=254) String email,
                @NotNull @PositiveOrZero @Digits(integer=14,fraction=2) BigDecimal estimate,
                @Size(max=500) String nextAction,LocalDate followUp){}
    record Update(@NotNull @Pattern(regexp="Nouveau|Qualifié|Proposition|Perdu|Converti") String stage,
                  @NotBlank @Size(max=500) String note,@Size(max=500) String nextAction,LocalDate followUp){}
    @GetMapping
    Object list(@AuthenticationPrincipal Actor a){
        return db.queryForList("""
          select l.id,l.name,l.stage,l.email,l.estimate::text,l.next_action,l.follow_up,u.email manager
          from leads l join users u on u.id=l.owner_id where l.tenant_id=? order by l.updated_at desc
          """,a.tenant());
    }
    @GetMapping("/{id}")
    Object history(@AuthenticationPrincipal Actor a,@PathVariable UUID id){
        return db.queryForList("""
          select e.id,e.note,e.created_at,u.email from lead_events e join users u on u.id=e.actor
          where e.tenant_id=? and e.lead_id=? order by e.created_at desc
          """,a.tenant(),id);
    }
    private void event(Actor a,UUID id,String note,String stage){
        db.update("insert into lead_events(tenant_id,lead_id,actor,note) values(?,?,?,?)",a.tenant(),id,a.user(),stage+" · "+note);
        db.update("insert into audit_logs(tenant_id,user_id,action) values(?,?,?)",a.tenant(),a.user(),"Prospect · "+stage);
    }
    @PostMapping
    UUID add(@AuthenticationPrincipal Actor a,@Valid @RequestBody Lead l){
        a.check("customers.create");
        UUID id=db.queryForObject("""
          insert into leads(tenant_id,name,email,estimate,next_action,follow_up,owner_id) values(?,?,?,?,?,?,?) returning id
          """,UUID.class,a.tenant(),l.name.strip(),l.email,l.estimate,l.nextAction,l.followUp,a.user());
        event(a,id,l.name,"Nouveau");
        return id;
    }
    @PostMapping("/{id}")
    void update(@AuthenticationPrincipal Actor a,@PathVariable UUID id,@Valid @RequestBody Update u){
        a.check("customers.update");
        if("Converti".equals(u.stage))a.check("customers.create");
        var lead=db.queryForList("select name,email,stage from leads where tenant_id=? and id=? for update",a.tenant(),id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        if("Converti".equals(lead.get("stage")))throw new ResponseStatusException(CONFLICT);
        UUID customer=null;
        if("Converti".equals(u.stage)){
            customer=db.queryForObject("insert into customers(tenant_id,name,email) values(?,?,?) returning id",
                UUID.class,a.tenant(),lead.get("name"),lead.get("email"));
        }
        db.update("update leads set stage=?,customer_id=?,next_action=?,follow_up=?,updated_at=now() where tenant_id=? and id=?",
            u.stage,customer,u.nextAction,u.followUp,a.tenant(),id);
        event(a,id,u.note,u.stage);
    }
}
