package com.orq.business.support;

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

import com.orq.business.auth.Staff;
import com.orq.business.documents.Documents;
import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/api/v1")
@Transactional
class Support {
    private final JdbcTemplate db;
    private final Documents files;
    Support(JdbcTemplate db,Documents files){this.db=db;this.files=files;}
    record Ticket(@NotBlank @Size(max=120) String subject,@NotBlank @Size(max=80) String category,
                  @NotNull @Pattern(regexp="Normale|Haute|Urgente") String priority,
                  @NotBlank @Size(max=4000) String body,UUID document){}
    record Reply(@NotBlank @Size(max=4000) String body,UUID document,
                 @Pattern(regexp="Nouveau|En cours|En attente|Résolu|Fermé") String status){}
    @GetMapping("/support/tickets")
    Object own(@AuthenticationPrincipal Actor a){
        return db.queryForList("select id,subject,category,priority,status,updated_at from support_tickets where tenant_id=? order by updated_at desc",a.tenant());
    }
    @GetMapping("/admin/support")
    Object all(@AuthenticationPrincipal Staff staff){
        return db.queryForList("""
            select t.id,t.subject,t.category,t.priority,t.status,t.updated_at,o.name from support_tickets t
            join organizations o on o.id=t.tenant_id order by t.updated_at desc
            """);
    }
    private UUID tenant(UUID id){
        return db.queryForList("select tenant_id from support_tickets where id=?",UUID.class,id).stream()
            .findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
    }
    private Object thread(UUID t,UUID id){
        return db.queryForList("""
           select m.id,m.staff,m.body,m.created_at,d.name filename from support_messages m
           left join documents d on d.tenant_id=m.tenant_id and d.id=m.document_id
           where m.tenant_id=? and m.ticket_id=? order by m.created_at
           """,t,id);
    }
    @GetMapping("/support/tickets/{id}")
    Object history(@AuthenticationPrincipal Actor a,@PathVariable UUID id){return thread(a.tenant(),id);}
    @GetMapping("/admin/support/{id}")
    Object review(@AuthenticationPrincipal Staff staff,@PathVariable UUID id){return thread(tenant(id),id);}
    @GetMapping("/admin/support/{id}/{message}/file")
    ResponseEntity<byte[]> attachment(@AuthenticationPrincipal Staff staff,@PathVariable UUID id,@PathVariable UUID message){
        UUID t=tenant(id);
        UUID doc=db.queryForList("""
           select document_id from support_messages where tenant_id=? and ticket_id=? and id=? and document_id is not null
           """,UUID.class,t,id,message).stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        db.update("insert into platform_events(actor,action,target) values(?,'Pièce de support consultée',?)",staff.id(),id.toString());
        return files.privateDownload(t,doc);
    }
    @PostMapping("/support/tickets")
    UUID create(@AuthenticationPrincipal Actor a,@Valid @RequestBody Ticket ticket){
        UUID id=db.queryForObject("""
          insert into support_tickets(tenant_id,user_id,subject,category,priority) values(?,?,?,?,?) returning id
          """,UUID.class,a.tenant(),a.user(),ticket.subject,ticket.category,ticket.priority);
        write(a.tenant(),id,a.user(),ticket.body,ticket.document,false);
        return id;
    }
    private void write(UUID t,UUID id,UUID user,String body,UUID attachment,boolean staff){
        db.update("""
          insert into support_messages(tenant_id,ticket_id,user_id,body,document_id,staff) values(?,?,?,?,?,?)
          """,t,id,user,body,attachment,staff);
    }
    @PostMapping("/support/tickets/{id}")
    void reply(@AuthenticationPrincipal Actor a,@PathVariable UUID id,@Valid @RequestBody Reply r){
        if(db.update("update support_tickets set updated_at=now(),status='En cours' where tenant_id=? and id=? and status<>'Fermé'",a.tenant(),id)!=1)
            throw new ResponseStatusException(NOT_FOUND);
        write(a.tenant(),id,a.user(),r.body,r.document,false);
    }
    @PostMapping("/admin/support/{id}")
    void respond(@AuthenticationPrincipal Staff staff,@PathVariable UUID id,@Valid @RequestBody Reply r){
        UUID t=tenant(id);
        db.update("update support_tickets set updated_at=now(),status=coalesce(?,'En cours') where tenant_id=? and id=?",r.status,t,id);
        write(t,id,staff.id(),r.body,null,true);
        db.update("insert into platform_events(actor,action,target) values(?,'Réponse support',?)",staff.id(),id.toString());
    }
}
