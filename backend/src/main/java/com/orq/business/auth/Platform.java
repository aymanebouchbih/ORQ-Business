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

import jakarta.servlet.http.*;
import org.springframework.http.ResponseCookie;
import org.springframework.mail.*;
import static com.orq.business.auth.Security.*;

@RestController
@RequestMapping("/api/v1/admin")
@Transactional
class Platform {
    private final JdbcTemplate db;
    private final Identity accounts;
    private final String dummy;
    Platform(JdbcTemplate db,Identity accounts){
        this.db=db;this.accounts=accounts;dummy=accounts.encode(token());
    }
    record Code(@Email @NotBlank String email,@Pattern(regexp="[0-9]{8}") @NotBlank String code){}
    record Reauth(@Size(max=72) @NotBlank String password){}
    record Change(@NotBlank @Size(max=72) String password,@NotBlank String action,String plan,@Min(1) @Max(1000000) Integer seats){}
    record Plan(@NotBlank @Size(max=72) String password,@NotBlank @Size(max=80) String name,
                @PositiveOrZero @Digits(integer=12,fraction=2) BigDecimal price,
                @NotNull @Pattern(regexp="MAD|USD|EUR") String currency,@NotNull @Pattern(regexp="mois|an") String period,
                @Min(1) @Max(1000000) int seats,@Min(0) @Max(365) int trial,boolean active,@NotEmpty Set<String> features){}
    private void event(UUID actor,String action,Object target){
        db.update("insert into platform_events(actor,action,target) values(?,?,?)",actor,action,target.toString());
    }
    private void authorize(Staff staff,String password){
        staff.requireSuper();
        accounts.limit("admin-confirm:"+staff.id());
        if(!accounts.checkPassword(password,db.queryForObject("select password_hash from users where id=?",String.class,staff.id())))
            throw new ResponseStatusException(FORBIDDEN);
    }
    private void platformCookie(HttpServletResponse res,String token){
        res.addHeader("Set-Cookie",ResponseCookie.from("orq_platform",token).httpOnly(true).secure(accounts.secureCookies())
            .sameSite("Strict").path("/api/v1/admin").maxAge(token.isEmpty()?0:1200).build().toString());
    }
    @PostMapping("/login")
    void login(@Valid @RequestBody Identity.Login login,HttpServletRequest req){
        accounts.limit("platform:"+req.getRemoteAddr());
        String email=accounts.email(login.email());
        var admin=db.queryForList("""
          select u.id,u.password_hash from users u join platform_admins p on p.user_id=u.id
          where u.email=? and u.verified and not u.disabled and p.active
          """,email).stream().findFirst().orElse(Map.of());
        if(!accounts.checkPassword(login.password(),(String)admin.getOrDefault("password_hash",dummy))||admin.isEmpty())
            throw new ResponseStatusException(UNAUTHORIZED);
        String code=String.format(Locale.ROOT,"%08d",new java.security.SecureRandom().nextInt(100000000));
        db.update("""
          insert into challenges(email,purpose,hash,expires) values(?,'platform',?,now()+interval '5 minutes')
          on conflict(email,purpose) where tenant_id is null do update set hash=excluded.hash,expires=excluded.expires
          """,email,hash(email+":"+code));
        var mail=new SimpleMailMessage();
        mail.setFrom(accounts.sender());mail.setTo(email);mail.setSubject("ORQ SOLUTIONS · Code de connexion");
        mail.setText("Code personnel valable cinq minutes : "+code);
        try{accounts.deliver(mail);}catch(MailException e){throw new ResponseStatusException(SERVICE_UNAVAILABLE);}
        event((UUID)admin.get("id"),"Code envoyé",email);
    }
    @PostMapping("/verify")
    void verify(@Valid @RequestBody Code input,HttpServletRequest req,HttpServletResponse res){
        String email=accounts.email(input.email);
        accounts.limit("otp:"+req.getRemoteAddr());
        accounts.limit("otp-user:"+email);
        if(db.update("delete from challenges where email=? and purpose='platform' and hash=? and expires>now()",email,hash(email+":"+input.code))!=1)
            throw new ResponseStatusException(UNAUTHORIZED);
        String raw=token();
        var actor=db.queryForList("""
          insert into platform_sessions(hash,user_id) select ?,u.id from users u join platform_admins p on u.id=p.user_id
          where u.email=? and p.active and not u.disabled and u.verified returning user_id
          """,UUID.class,hash(raw),email).stream().findFirst().orElseThrow(()->new ResponseStatusException(FORBIDDEN));
        event(actor,"Connexion console",actor);
        platformCookie(res,raw);
    }
    @GetMapping("/me")
    Staff me(@AuthenticationPrincipal Staff staff){return staff;}
    @PostMapping("/logout")
    void logout(@AuthenticationPrincipal Staff staff,HttpServletRequest req,HttpServletResponse res){
        db.update("delete from platform_sessions where hash=? and user_id=?",hash(cookie(req,"orq_platform")),staff.id());
        event(staff.id(),"Déconnexion console",staff.id());
        platformCookie(res,"");
    }
    @GetMapping("/statistics")
    Object statistics(@AuthenticationPrincipal Staff staff){
        staff.requireSuper();
        return db.queryForMap("""
          select count(*) organizations,count(*) filter(where suspended) suspended,count(*) filter(where not suspended) active,
          (select count(*) from users) users,(select count(*) from users where created_at>=now()-interval '30 days') recent,
          (select count(*) from challenges where purpose='invite' and expires>now()) invitations,
          (select count(*) from support_tickets where status not in ('Résolu','Fermé')) tickets,
          (select count(*) from platform_sessions where expires>now()) sessions,
          (select count(*) from subscriptions s join organizations o on o.id=s.tenant_id where not o.suspended and o.onboarded) subscriptions from organizations
          """);
    }
    @GetMapping({"/organizations","/subscriptions"})
    Object organizations(@AuthenticationPrincipal Staff staff,@RequestParam(defaultValue="") String q){
        staff.requireSuper();
        return db.queryForList("""
          select o.id,o.name,o.sector,o.currency,o.language,o.suspended,o.created_at,u.email owner,
          p.name formula,p.code,s.mode,s.trial_until,coalesce(s.seat_override,p.seats) seats,
          (select count(*) from organization_members where tenant_id=o.id and active and not removed) members
          from organizations o join organization_members m on m.tenant_id=o.id and m.role='OWNER' and not m.removed
          join users u on u.id=m.user_id join subscriptions s on s.tenant_id=o.id join subscription_plans p on p.code=s.plan
          where o.name ilike ? or u.email ilike ? order by o.created_at desc
          ""","%"+q+"%","%"+q+"%");
    }
    @PostMapping("/organizations/{id}")
    void organization(@AuthenticationPrincipal Staff staff,@PathVariable UUID id,@Valid @RequestBody Change c){
        authorize(staff,c.password);
        if(db.queryForList("select id from organizations where id=? for update",id).isEmpty())throw new ResponseStatusException(NOT_FOUND);
        switch(c.action){
            case "suspend","activate"->{
                db.update("update organizations set suspended=?,updated_at=now() where id=?",c.action.equals("suspend"),id);
                if(c.action.equals("suspend"))db.update("delete from sessions where tenant_id=?",id);
            }
            case "plan"->{
                if(db.update("""
                  update subscriptions s set plan=p.code,seat_override=?,trial_until=null,mode='Manuel',updated_at=now()
                  from subscription_plans p where p.code=? and s.tenant_id=?
                  and coalesce(?,p.seats)>=(select count(*) from organization_members m where m.tenant_id=s.tenant_id and m.active and not m.removed)
                  """,c.seats,c.plan,id,c.seats)!=1)throw new ResponseStatusException(CONFLICT);
            }
            default->throw new ResponseStatusException(BAD_REQUEST);
        }
        event(staff.id(),c.action.equals("plan")?"Formule · "+c.plan:c.action,id);
    }
    @GetMapping("/invitations")
    Object invitations(@AuthenticationPrincipal Staff staff){
        staff.requireSuper();
        return db.queryForList("""
            select c.id,c.email,c.role,c.created_at,c.expires,c.expires<=now() expired,o.name
            from challenges c join organizations o on o.id=c.tenant_id where c.purpose='invite'
            order by c.created_at desc
            """);
    }
    @GetMapping("/users")
    Object users(@AuthenticationPrincipal Staff staff,@RequestParam(defaultValue="") String q){
        staff.requireSuper();
        return db.queryForList("""
          select u.id,u.email,u.first_name,u.last_name,u.verified,u.disabled,u.created_at,u.last_login,
          (p.user_id is not null) protected_user,
          coalesce(string_agg(o.name||' · '||m.role||case when m.active then '' else ' (désactivé)' end,', '),'') memberships,
          (select count(*) from challenges where purpose='invite' and email=u.email and expires>now()) invitations
          from users u left join organization_members m on u.id=m.user_id and not m.removed
          left join organizations o on o.id=m.tenant_id left join platform_admins p on p.user_id=u.id
          where concat_ws(' ',u.email,u.first_name,u.last_name,o.name) ilike ?
          group by u.id,p.user_id order by u.created_at desc
          ""","%"+q+"%");
    }
    @PostMapping("/users/{id}/{action:disable|enable|revoke|reset}")
    void user(@AuthenticationPrincipal Staff staff,@PathVariable UUID id,@PathVariable String action,@Valid @RequestBody Reauth c){
        authorize(staff,c.password);
        var email=db.queryForList("""
           select email from users where id=? and not exists(select 1 from platform_admins where user_id=?) for update
           """,String.class,id,id).stream().findFirst().orElseThrow(()->new ResponseStatusException(FORBIDDEN));
        if(action.equals("disable")&&Boolean.TRUE.equals(db.queryForObject("""
            select exists(select 1 from organization_members where user_id=? and role='OWNER' and active and not removed)
            """,Boolean.class,id)))throw new ResponseStatusException(CONFLICT);
        if(action.equals("disable")||action.equals("enable"))
            db.update("update users set disabled=?,updated_at=now() where id=?",action.equals("disable"),id);
        if(action.equals("disable")||action.equals("revoke"))db.update("delete from sessions where user_id=?",id);
        if(action.equals("reset"))accounts.challenge(email,"reset",null,null);
        event(staff.id(),action,id);
    }
    @GetMapping("/plans")
    Object plans(@AuthenticationPrincipal Staff staff){
        staff.requireSuper();
        return db.queryForList("""
            select p.code,p.name,p.price::text,p.currency,p.period,p.seats,p.active,p.trial,
            string_agg(f.feature,',' order by f.feature) features,
            (select count(*) from subscriptions s where s.plan=p.code) organizations
            from subscription_plans p join plan_features f on f.plan=p.code group by p.code order by p.seats
            """);
    }
    @PutMapping("/plans/{code}")
    void plan(@AuthenticationPrincipal Staff staff,@PathVariable String code,@Valid @RequestBody Plan p){
        authorize(staff,p.password);
        if(!p.features.contains("core"))throw new ResponseStatusException(BAD_REQUEST);
        db.queryForList("select code from subscription_plans order by code for update");
        if(!p.active&&db.queryForList("select code from subscription_plans where active and code<>?",code).isEmpty())
            throw new ResponseStatusException(CONFLICT);
        if(db.update("""
           update subscription_plans set name=?,price=?,currency=?,period=?,seats=?,trial=?,active=?,updated_at=now()
           where code=? and not exists(select 1 from subscriptions s where s.plan=? and s.seat_override is null and
             (select count(*) from organization_members m where m.tenant_id=s.tenant_id and m.active and not m.removed)>?)
           """,p.name,p.price,p.currency,p.period,p.seats,p.trial,p.active,code,code,p.seats)!=1)
            throw new ResponseStatusException(CONFLICT);
        db.update("delete from plan_features where plan=?",code);
        for(String feature:p.features)db.update("insert into plan_features values(?,?)",code,feature);
        event(staff.id(),"Formule modifiée",code);
    }
    @GetMapping("/audit")
    Object audit(@AuthenticationPrincipal Staff staff){
        staff.requireSuper();
        return db.queryForList("""
          select e.id,e.created_at,u.email,e.action,e.target from platform_events e join users u on u.id=e.actor
          order by e.created_at desc limit 250
          """);
    }
    @GetMapping("/requests")
    Object requests(@AuthenticationPrincipal Staff staff){
        return db.queryForList("select id,kind,name,email,company,message,created_at from contact_requests order by created_at desc limit 250");
    }
}
