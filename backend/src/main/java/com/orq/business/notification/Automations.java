package com.orq.business.notification;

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

import java.time.ZonedDateTime;
import org.springframework.scheduling.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;

@EnableScheduling
@RestController
@RequestMapping("/api/v1")
class Automations {
    private final JdbcTemplate db;
    private final Insights insights;
    private final TransactionTemplate tx;
    Automations(JdbcTemplate db,Insights insights,TransactionTemplate tx){
        this.db=db;this.insights=insights;this.tx=tx;
    }
    record Rule(@NotNull @Pattern(regexp="sales|late|due|stock|quotes|payments") String topic,
                @NotNull Boolean enabled,@NotNull @Min(0) @Max(23) Integer hour){}
    @GetMapping("/notifications")
    Object feed(@AuthenticationPrincipal Actor a){
        return db.queryForList("select id,message,created_at from notifications where tenant_id=? order by created_at desc limit 50",a.tenant());
    }
    @GetMapping("/automations")
    Object rules(@AuthenticationPrincipal Actor a){
        a.require();
        return db.queryForList("select topic,enabled,hour from automation_rules where tenant_id=?",a.tenant());
    }
    @GetMapping("/automations/history")
    Object history(@AuthenticationPrincipal Actor a){
        a.require();
        return db.queryForList("select id,topic,status,created_at,message from automation_executions where tenant_id=? order by created_at desc limit 50",a.tenant());
    }
    @PostMapping("/automations")
    @Transactional
    void configure(@AuthenticationPrincipal Actor a,@Valid @RequestBody Rule r){
        a.require();
        db.update("""
          insert into automation_rules(tenant_id,topic,hour,enabled) values(?,?,?,?)
          on conflict(tenant_id,topic) do update set hour=excluded.hour,enabled=excluded.enabled,updated_at=now()
          """,a.tenant(),r.topic,r.hour,r.enabled);
        db.update("insert into audit_logs(tenant_id,user_id,action) values(?,?,?)",a.tenant(),a.user(),"Automatisation · "+r.topic+" · "+r.enabled);
    }
    @PostMapping("/automations/run")
    void run(@AuthenticationPrincipal Actor a){
        a.require();
        execute(a.tenant());
    }
    @Scheduled(cron="0 */10 * * * *",zone="Africa/Casablanca")
    void tick(){execute(null);}
    private void execute(UUID scope){
        var now=ZonedDateTime.now(Insights.ZONE);
        var rules=scope==null?db.queryForList("select r.tenant_id,r.topic from automation_rules r join organizations o on o.id=r.tenant_id join subscriptions s on s.tenant_id=r.tenant_id join plan_features f on f.plan=s.plan and f.feature='automation' where not o.suspended and r.enabled and r.hour<=?",now.getHour()):
            db.queryForList("select tenant_id,topic from automation_rules where enabled and tenant_id=?",scope);
        for(var r:rules){
            UUID t=(UUID)r.get("tenant_id");
            String topic=(String)r.get("topic");
            LocalDate today=now.toLocalDate();
            try{
                tx.executeWithoutResult(status->{
                    var ids=db.queryForList("""
                       insert into automation_executions(tenant_id,topic,run_date,status)
                       select tenant_id,topic,?,'OK' from automation_rules where tenant_id=? and topic=? and enabled
                       on conflict(tenant_id,topic,run_date) do nothing returning id
                       """,UUID.class,today,t,topic);
                    if(ids.isEmpty())return;
                    LocalDate target=Set.of("sales","payments").contains(topic)?today.minusDays(1):today;
                    var answer=insights.answer(t,topic,target,target);
                    if(answer.relevant())db.update("insert into notifications(tenant_id,execution_id,message) values(?,?,?)",
                        t,ids.getFirst(),answer.title()+"\n"+answer.value());
                    db.update("update automation_executions set message=? where tenant_id=? and id=?",
                        answer.relevant()?"Notification créée":"Aucun élément",t,ids.getFirst());
                });
            }catch(RuntimeException e){
                db.update("""
                  insert into automation_executions(tenant_id,topic,run_date,status,message)
                  values(?,?,?,'Erreur','Échec de la vérification') on conflict do nothing
                  """,t,topic,today);
            }
        }
    }
}
