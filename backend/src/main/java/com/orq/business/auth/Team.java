package com.orq.business.auth;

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

import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.*;

@RestController
@RequestMapping("/api/v1")
@Transactional
class Team {
    private final JdbcTemplate db;
    private final Access policy;
    private final Identity identity;
    Team(JdbcTemplate db,Access policy,Identity identity){this.db=db;this.policy=policy;this.identity=identity;}
    record Setup(@NotBlank @Size(max=120) String name,@NotBlank @Size(max=100) String sector,
                 @Size(max=40) String phone,@Size(max=300) String address,@Pattern(regexp="([0-9]{15})?") String ice,
                 @NotNull @Pattern(regexp="MAD|EUR|USD") String currency,@NotNull @Pattern(regexp="fr|en|ar") String language,
                 @NotBlank String plan,boolean finish){}
    record Profile(@NotBlank @Size(max=80) String firstName,@NotBlank @Size(max=80) String lastName){}
    record Member(@NotNull @Pattern(regexp="ADMIN|COMMERCIAL|ACCOUNTANT|INVENTORY|VIEWER") String role,
                  @NotNull Boolean active,Set<@NotBlank String> permissions){}
    record Confirm(@NotBlank @Size(max=72) String password){}
    @GetMapping("/organizations/subscription")
    Object subscription(@AuthenticationPrincipal Actor a){
        return db.queryForMap("""
          select o.name,o.sector,o.phone,o.address,o.ice,o.language,o.currency,o.onboarded,s.plan,p.name formula,
          s.mode,s.trial_until,coalesce(s.seat_override,p.seats) seats,u.first_name,u.last_name
          from organizations o join subscriptions s on s.tenant_id=o.id join subscription_plans p on p.code=s.plan
          join users u on u.id=? where o.id=?
          """,a.user(),a.tenant());
    }
    @PostMapping("/organizations/onboarding")
    void setup(@AuthenticationPrincipal Actor a,@Valid @RequestBody Setup s){
        if(!a.role().equals("OWNER"))throw new ResponseStatusException(FORBIDDEN);
        if(db.update("""
          update organizations set name=?,sector=?,phone=?,address=?,ice=?,currency=?,language=?,onboarded=?,updated_at=now()
          where id=? and not onboarded
          """,s.name.strip(),s.sector,s.phone,s.address,s.ice,s.currency,s.language,s.finish,a.tenant())!=1)throw new ResponseStatusException(CONFLICT);
        if(db.update("""
          update subscriptions s set plan=p.code,mode='Manuel',trial_until=current_date+p.trial,updated_at=now()
          from subscription_plans p where p.code=? and p.active and s.tenant_id=?
          and p.seats>=(select count(*) from organization_members m where m.tenant_id=s.tenant_id and m.active)
          """,s.plan,a.tenant())!=1)throw new ResponseStatusException(CONFLICT);
        identity.audit(a.tenant(),a.user(),s.finish?"Configuration terminée":"Configuration enregistrée");
    }
    @PutMapping("/users/profile")
    void profile(@AuthenticationPrincipal Actor a,@Valid @RequestBody Profile p){
        db.update("update users set first_name=?,last_name=?,updated_at=now() where id=?",p.firstName,p.lastName,a.user());
    }
    @PostMapping("/users/avatar")
    void upload(@AuthenticationPrincipal Actor a,@RequestParam MultipartFile file)throws java.io.IOException{
        if(file.getSize()>524288)throw new ResponseStatusException(PAYLOAD_TOO_LARGE);
        byte[] b=file.getBytes();
        if(b.length<8||!HexFormat.of().formatHex(b,0,8).equals("89504e470d0a1a0a"))throw new ResponseStatusException(UNSUPPORTED_MEDIA_TYPE);
        db.update("update users set avatar=? where id=?",b,a.user());
    }
    @GetMapping("/organizations/members/{id}/avatar")
    ResponseEntity<byte[]> avatar(@AuthenticationPrincipal Actor a,@PathVariable UUID id){
        a.check("team.manage");
        var bytes=db.queryForList("select avatar from users u join organization_members m on m.user_id=u.id where u.id=? and m.tenant_id=? and not m.removed and avatar is not null",byte[].class,id,a.tenant())
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(bytes);
    }
    @GetMapping("/organizations/roles")
    Object roles(@AuthenticationPrincipal Actor a){
        a.check("team.manage");
        Map<String,Set<String>> roles=new LinkedHashMap<>();
        for(String r:List.of("OWNER","ADMIN","COMMERCIAL","ACCOUNTANT","INVENTORY","VIEWER"))roles.put(r,Access.defaults(r));
        return roles;
    }
    @GetMapping("/organizations/permissions")
    Object permissions(@AuthenticationPrincipal Actor a){
        a.check("team.manage");
        return db.queryForList("select code from permissions order by code",String.class);
    }
    @GetMapping("/organizations/members")
    Object members(@AuthenticationPrincipal Actor a){
        a.check("team.manage");
        var rows=db.queryForList("""
          select u.id,u.email,u.first_name,u.last_name,u.avatar is not null photo,u.created_at,m.role,m.last_login,
          m.active and not u.disabled active,m.invited_at,m.custom_access,o.name organization
          from users u join organization_members m on u.id=m.user_id join organizations o on o.id=m.tenant_id
          where m.tenant_id=? and not m.removed order by m.created_at
          """,a.tenant());
        for(var r:rows)r.put("permissions",policy.rights(a.tenant(),(UUID)r.get("id"),(String)r.get("role"),(Boolean)r.get("custom_access")));
        return rows;
    }
    @GetMapping("/organizations/members/{id}/activity")
    Object activity(@AuthenticationPrincipal Actor a,@PathVariable UUID id){
        a.check("team.manage");
        return db.queryForList("select id,action,created_at from audit_logs where tenant_id=? and user_id=? order by created_at desc limit 30",a.tenant(),id);
    }
    @GetMapping("/organizations/invitations")
    Object invitations(@AuthenticationPrincipal Actor a){
        a.check("team.manage");
        return db.queryForList("select id,email,created_at,role,expires,expires<=now() expired from challenges where tenant_id=? and purpose='invite' order by created_at desc",a.tenant());
    }
    @PostMapping("/organizations/invitations/{id}/{action:resend|cancel}")
    void invitation(@AuthenticationPrincipal Actor a,@PathVariable UUID id,@PathVariable String action){
        a.check("team.manage");
        lock(a);
        var r=db.queryForList("delete from challenges where tenant_id=? and id=? and purpose='invite' returning email,role",a.tenant(),id)
           .stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        if("ADMIN".equals(r.get("role"))&&!a.role().equals("OWNER"))throw new ResponseStatusException(FORBIDDEN);
        if(action.equals("resend")){
            db.update("update invitation_messages set status='Remplacée',updated_at=now() where id=?",id);
            identity.invite(a,new Identity.Invite((String)r.get("email"),(String)r.get("role")));
        }
        identity.audit(a.tenant(),a.user(),"Invitation · "+action+" · "+id);
    }
    private void lock(Actor a){
        db.queryForObject("select id from organizations where id=? for update",UUID.class,a.tenant());
    }
    private Map<String,Object> target(Actor a,UUID id){
        a.check("team.manage");
        lock(a);
        if(id.equals(a.user()))throw new ResponseStatusException(FORBIDDEN);
        var r=db.queryForList("select role,active from organization_members where tenant_id=? and user_id=? and not removed for update",a.tenant(),id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        if("OWNER".equals(r.get("role"))||(!a.role().equals("OWNER")&&("ADMIN".equals(r.get("role"))||!a.role().equals("ADMIN"))))
            throw new ResponseStatusException(FORBIDDEN);
        return r;
    }
    private void invalidate(Actor a,UUID id,String action){
        db.update("delete from sessions where tenant_id=? and user_id=?",a.tenant(),id);
        identity.audit(a.tenant(),a.user(),action+" · "+id);
    }
    @PutMapping("/organizations/members/{id}")
    void change(@AuthenticationPrincipal Actor a,@PathVariable UUID id,@Valid @RequestBody Member m){
        var previous=target(a,id);
        Set<String> grants=m.permissions==null?Access.defaults(m.role):m.permissions;
        if(!Access.defaults("OWNER").containsAll(grants)||(!a.role().equals("OWNER")&&
            (m.role.equals("ADMIN")||grants.contains("team.manage")||grants.contains("settings.manage")||!a.permissions().containsAll(grants))))
            throw new ResponseStatusException(FORBIDDEN);
        if(m.active&&!Boolean.TRUE.equals(previous.get("active")))policy.seats(a.tenant(),"");
        db.update("update organization_members set role=?,active=?,custom_access=? where tenant_id=? and user_id=?",
            m.role,m.active,m.permissions!=null,a.tenant(),id);
        db.update("delete from member_permissions where tenant_id=? and user_id=?",a.tenant(),id);
        if(m.permissions!=null)for(String grant:grants)db.update("insert into member_permissions values(?,?,?)",a.tenant(),id,grant);
        invalidate(a,id,"Accès modifié · "+m.role+" · "+m.active);
    }
    @DeleteMapping("/organizations/members/{id}")
    void remove(@AuthenticationPrincipal Actor a,@PathVariable UUID id){
        target(a,id);
        db.update("update organization_members set removed=true,active=false where tenant_id=? and user_id=?",a.tenant(),id);
        invalidate(a,id,"Appartenance retirée");
    }
    @PostMapping("/organizations/members/{id}/transfer")
    void transfer(@AuthenticationPrincipal Actor a,@PathVariable UUID id,@Valid @RequestBody Confirm c){
        identity.limit("transfer:"+a.user());
        if(!a.role().equals("OWNER")||!Boolean.TRUE.equals(target(a,id).get("active"))||
           !identity.checkPassword(c.password,db.queryForObject("select password_hash from users where id=?",String.class,a.user())))
            throw new ResponseStatusException(FORBIDDEN);
        db.queryForObject("select id from users where id=? for update",UUID.class,id);
        if(db.update("""
             update organization_members set role='OWNER',custom_access=false where user_id=? and tenant_id=?
             and exists(select 1 from users where id=? and verified and not disabled)
             """,id,a.tenant(),id)!=1)throw new ResponseStatusException(CONFLICT);
        if(db.update("update organization_members set role='ADMIN' where tenant_id=? and user_id=? and role='OWNER'",a.tenant(),a.user())!=1)
            throw new ResponseStatusException(CONFLICT);
        invalidate(a,id,"Propriété transférée");
        invalidate(a,a.user(),"Transfert confirmé");
    }
}
