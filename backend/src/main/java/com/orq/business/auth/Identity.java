package com.orq.business.auth;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.orq.business.auth.Security.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
@Transactional
class Identity {
    @Value("${SMTP_FROM:noreply@orq.test}") private String sender;
    String sender(){return sender;}
    private final JdbcTemplate db;
    private final Access accessPolicy;
    final JavaMailSender mail;
    final String base;
    final boolean secure;
    final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final String dummy = passwords.encode(token());
    private final Map<String,Deque<Long>> attempts = new ConcurrentHashMap<>();

    Identity(JdbcTemplate db,JavaMailSender mail,Access accessPolicy,@Value("${APP_URL:http://localhost}") String base,
             @Value("${APP_ENV:production}") String env) {
        this.db=db;this.accessPolicy=accessPolicy;
        this.mail=mail;
        this.base=base;
        secure=!env.equals("development");
        if (secure && !base.startsWith("https://")) throw new IllegalStateException("HTTPS required");
    }

    record Login(@Email @NotBlank @Size(max=254) String email,@NotBlank @Size(min=10,max=72) String password) {}
    record Signup(@Email @NotBlank @Size(max=254) String email,@NotBlank @Size(min=10,max=72) String password,
                  @Size(max=120) String name) {}
    record Address(@NotBlank @Email @Size(max=254) String email) {}
    record Code(@NotBlank @Size(max=64) String code) {}
    record Reset(@NotBlank @Size(max=64) String code,@NotBlank @Size(min=10,max=72) String password) {}
    record Org(@NotBlank @Size(max=120) String name) {}
    record Invite(@NotBlank @Email @Size(max=254) String email,
                  @NotNull @Pattern(regexp="ADMIN|COMMERCIAL|ACCOUNTANT|INVENTORY|VIEWER") String role) {}
    boolean checkPassword(String input,String digest){return passwords.matches(input,digest);}
    boolean secureCookies(){return secure;}
    void deliver(SimpleMailMessage msg){mail.send(msg);}
    String email(String s){return s.strip().toLowerCase(Locale.ROOT);}
    String encode(String s){
        if(s.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72) throw new ResponseStatusException(BAD_REQUEST);
        return passwords.encode(s);
    }
    synchronized void limit(String key) {
        long start=System.currentTimeMillis()-60000;
        attempts.values().removeIf(q->q.isEmpty() || q.getLast()<start);
        var q=attempts.computeIfAbsent(key,k->new ArrayDeque<>());
        while(!q.isEmpty() && q.getFirst()<start) q.removeFirst();
        if(q.size()>=12) throw new ResponseStatusException(TOO_MANY_REQUESTS);
        q.addLast(System.currentTimeMillis());
    }
    void challenge(String address,String purpose,UUID tenant,String role) {
        String raw=token();
        db.update("delete from challenges where email=? and purpose=? and tenant_id is not distinct from ?",address,purpose,tenant);
        db.update("insert into challenges(hash,email,purpose,tenant_id,role) values(?,?,?,?,?)",hash(raw),address,purpose,tenant,role);
        var msg=new SimpleMailMessage();
        msg.setFrom(sender);
        msg.setTo(address);
        String intro;
        if("invite".equals(purpose)){
            String org=db.queryForObject("select name from organizations where id=?",String.class,tenant);
            msg.setSubject("ORQ Business vous invite à rejoindre une entreprise");
            intro="Vous avez reçu une invitation à rejoindre "+org+" sur ORQ Business.\n"
                +"Connectez-vous avec cette adresse e-mail pour accepter l’invitation. Si vous n’avez pas de compte, créez-le avec cette même adresse.\n"
                +"Vous pouvez aussi ouvrir la boîte de réception dans votre espace ORQ Business.";
        }else{
            msg.setSubject(purpose.equals("verify")?"ORQ Business · Vérifiez votre adresse":"ORQ Business · Réinitialisez votre mot de passe");
            intro=purpose.equals("verify")?"Confirmez votre adresse e-mail pour activer votre compte.":"Vous avez demandé à modifier votre mot de passe.";
        }
        msg.setText(intro+"\n\nLien personnel valable 30 minutes : "+base+(purpose.equals("verify")?"/verify-email":purpose.equals("reset")?"/reset-password":"/login")+"#"+purpose+"="+raw);
        try {mail.send(msg);} catch(MailException e){throw new ResponseStatusException(SERVICE_UNAVAILABLE);}
    }
    private Map<String,Object> consume(String code,String purpose) {
        return db.queryForList("delete from challenges where hash=? and purpose=? and expires>now() returning *",
            hash(code),purpose).stream().findFirst().orElseThrow(()->new ResponseStatusException(BAD_REQUEST));
    }
    private UUID create(UUID user,String name) {
        UUID id=db.queryForObject("insert into organizations(name) values(?) returning id",UUID.class,name.strip());
        db.update("update subscriptions set plan='starter',mode='Manuel',trial_until=current_date+(select trial from subscription_plans where code='starter') where tenant_id=?",id);
        db.update("insert into organization_members(tenant_id,user_id,role) values(?,?,'OWNER')",id,user);
        audit(id,user,"Entreprise créée");
        return id;
    }
    void audit(UUID tenant,UUID user,String action) {
        db.update("insert into audit_logs(tenant_id,user_id,action) values(?,?,?)",tenant,user,action);
    }
    @PostMapping("/auth/register")
    void register(@Valid @RequestBody Signup input,HttpServletRequest req) {
        limit(req.getRemoteAddr());
        String address=email(input.email);
        UUID user=db.queryForObject("insert into users(email,password_hash) values(?,?) on conflict do nothing returning id",
            UUID.class,address,encode(input.password));
        db.update("update users set pending_signup=true where id=?",user);
        challenge(address,"verify",null,null);
    }
    @PostMapping("/auth/resend")
    void resend(@Valid @RequestBody Address input,HttpServletRequest req){
        limit("resend:"+req.getRemoteAddr());
        String address=email(input.email);
        if(Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from users where email=? and not verified and not disabled)",Boolean.class,address)))
            challenge(address,"verify",null,null);
    }
    @PostMapping({"/auth/verify","/auth/verify-email"})
    void verify(@Valid @RequestBody Code input) {
        var address=consume(input.code,"verify").get("email");
        UUID user=db.queryForObject("update users set verified=true where email=? returning id",UUID.class,address);
        if(Boolean.TRUE.equals(db.queryForObject("select pending_signup from users where id=?",Boolean.class,user))){
            UUID tenant=create(user,"Mon entreprise");
            db.update("update organizations set onboarded=false where id=?",tenant);
            db.update("update users set pending_signup=false where id=?",user);
        }
    }
    @PostMapping("/auth/forgot")
    void forgot(@Valid @RequestBody Address input,HttpServletRequest req) {
        limit(req.getRemoteAddr());
        String address=email(input.email);
        if(Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from users u where email=? and verified and not disabled and not exists(select 1 from platform_admins a where a.user_id=u.id and a.active))",Boolean.class,address)))
            challenge(address,"reset",null,null);
    }
    @PostMapping({"/auth/reset","/auth/reset-password"})
    void reset(@Valid @RequestBody Reset input) {
        var address=consume(input.code,"reset").get("email");
        if(Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from platform_admins a join users u on u.id=a.user_id where u.email=? and a.active)",Boolean.class,address)))
            throw new ResponseStatusException(FORBIDDEN);
        UUID user=db.queryForObject("update users set password_hash=?,updated_at=now() where email=? returning id",
            UUID.class,encode(input.password),address);
        db.update("delete from sessions where user_id=?",user);
        db.update("delete from platform_sessions where user_id=?",user);
        db.update("delete from challenges where purpose='platform' and email=?",address);
    }
    private void cookies(HttpServletResponse res,String access,String refresh) {
        res.addHeader("Set-Cookie",ResponseCookie.from("orq_access",access).httpOnly(true).secure(secure)
            .path("/api/v1").sameSite("Lax").maxAge(access.isEmpty()?0:900).build().toString());
        res.addHeader("Set-Cookie",ResponseCookie.from("orq_refresh",refresh).httpOnly(true).secure(secure)
            .path("/api/v1/auth").sameSite("Strict").maxAge(refresh.isEmpty()?0:604800).build().toString());
    }
    @PostMapping("/auth/login")
    void login(@Valid @RequestBody Login input,HttpServletRequest req,HttpServletResponse res) {
        limit(req.getRemoteAddr());
        var row=db.queryForList("""
            select u.id,u.password_hash,u.verified,m.tenant_id from users u join organization_members m on m.user_id=u.id
            join organizations o on o.id=m.tenant_id where u.email=? and m.active and not m.removed and not u.disabled and not o.suspended order by o.onboarded desc,m.last_login desc nulls last,m.created_at limit 1
            """,email(input.email)).stream().findFirst().orElse(Map.of());
        if(!passwords.matches(input.password,(String)row.getOrDefault("password_hash",dummy)) || !Boolean.TRUE.equals(row.get("verified")))
            throw new ResponseStatusException(UNAUTHORIZED);
        String access=token(),refresh=token();
        db.update("insert into sessions(user_id,tenant_id,access_hash,refresh_hash) values(?,?,?,?)",
            row.get("id"),row.get("tenant_id"),hash(access),hash(refresh));
        db.update("update users set last_login=now() where id=?",row.get("id"));
        db.update("update organization_members set last_login=now() where user_id=? and tenant_id=?",row.get("id"),row.get("tenant_id"));
        audit((UUID)row.get("tenant_id"),(UUID)row.get("id"),"Connexion");
        cookies(res,access,refresh);
    }
    @PostMapping("/auth/refresh")
    void refresh(HttpServletRequest req,HttpServletResponse res) {
        String access=token(),refresh=token();
        if(db.update("update sessions set access_hash=?,refresh_hash=?,access_until=now()+interval '15 minutes' where refresh_hash=? and expires>now()",
            hash(access),hash(refresh),hash(cookie(req,"orq_refresh")))==0) throw new ResponseStatusException(UNAUTHORIZED);
        cookies(res,access,refresh);
    }
    @PostMapping("/auth/logout")
    void logout(HttpServletRequest req,HttpServletResponse res) {
        db.update("delete from sessions where refresh_hash=? or access_hash=?",hash(cookie(req,"orq_refresh")),hash(cookie(req,"orq_access")));
        cookies(res,"","");
    }
    @GetMapping("/users/me")
    Object me(@AuthenticationPrincipal Actor a) {
        return Map.of("actor",a,"organizations",db.queryForList("""
            select o.id,o.name,m.role from organizations o join organization_members m on m.tenant_id=o.id
            where m.user_id=? and m.active and not m.removed and not o.suspended order by m.created_at
            """,a.user()));
    }
    @PostMapping("/organizations")
    void add(@AuthenticationPrincipal Actor a,@Valid @RequestBody Org input) {
        limit("org:"+a.user());
        UUID id=create(a.user(),input.name);
        db.update("update organizations set onboarded=false where id=?",id);
        select(a,id);
    }
    @PostMapping("/organizations/{id}/select")
    void select(@AuthenticationPrincipal Actor a,@PathVariable UUID id) {
        if(db.update("""
            update sessions set tenant_id=? where id=? and exists
            (select 1 from organization_members m join organizations o on o.id=m.tenant_id where m.user_id=? and m.tenant_id=? and m.active and not m.removed and not o.suspended)
            """,id,a.session(),a.user(),id)==0) throw new ResponseStatusException(FORBIDDEN);
    }
    @PutMapping("/organizations/current")
    void rename(@AuthenticationPrincipal Actor a,@Valid @RequestBody Org input) {
        a.check("settings.manage");
        db.update("update organizations set name=?,updated_at=now() where id=?",input.name.strip(),a.tenant());
        audit(a.tenant(),a.user(),"Entreprise renommée");
    }
    @PostMapping({"/organizations/invite","/organizations/invitations"})
    void invite(@AuthenticationPrincipal Actor a,@Valid @RequestBody Invite input) {
        a.check("team.manage");
        if(!a.permissions().containsAll(Access.defaults(input.role)))throw new ResponseStatusException(FORBIDDEN);
        if(input.role.equals("ADMIN")&&!a.role().equals("OWNER"))throw new ResponseStatusException(FORBIDDEN);
        if(Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from organization_members m join users u on u.id=m.user_id where tenant_id=? and email=? and not removed)",Boolean.class,a.tenant(),email(input.email))))throw new ResponseStatusException(CONFLICT);
        accessPolicy.seats(a.tenant(),email(input.email));
        limit(a.user().toString());
        challenge(email(input.email),"invite",a.tenant(),input.role);
        audit(a.tenant(),a.user(),"Invitation envoyée");
    }
    @PostMapping("/organizations/join")
    void join(@AuthenticationPrincipal Actor a,@Valid @RequestBody Code input) {
        var row=consume(input.code,"invite");
        accept(a,row);
    }
    @GetMapping("/users/inbox")
    Object inbox(@AuthenticationPrincipal Actor a){
        return db.queryForList("""
           select m.id,o.name,m.role,m.created_at,m.expires,
             case when m.status='En attente' and (m.expires<=now() or c.id is null) then 'Expirée'
                  when m.status='En attente' and o.suspended then 'Indisponible' else m.status end status
           from invitation_messages m join organizations o on o.id=m.tenant_id
           left join challenges c on c.id=m.id and c.purpose='invite' and c.email=m.email and c.tenant_id=m.tenant_id
           where m.email=? order by (m.status='En attente' and m.expires>now()) desc,m.created_at desc
           """,a.email());
    }
    @PostMapping("/users/inbox/{id}/{action:accept|decline}")
    void respond(@AuthenticationPrincipal Actor a,@PathVariable UUID id,@PathVariable String action){
        var row=db.queryForList("""
            delete from challenges where id=? and email=? and purpose='invite' and expires>now() returning *
            """,id,a.email()).stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        if(action.equals("accept"))accept(a,row);
        else{
            db.update("update invitation_messages set status='Refusée',updated_at=now() where id=?",id);
            audit((UUID)row.get("tenant_id"),a.user(),"Invitation refusée");
        }
    }
    private void accept(Actor a,Map<String,Object> row){
        if(!a.email().equals(row.get("email"))) throw new ResponseStatusException(FORBIDDEN);
        accessPolicy.seats((UUID)row.get("tenant_id"),a.email());
        if(db.update("""
            insert into organization_members(tenant_id,user_id,role,invited_at) values(?,?,?,?)
            on conflict(tenant_id,user_id) do update set removed=false,active=true,custom_access=false,role=excluded.role,invited_at=excluded.invited_at
            where organization_members.removed
            """,row.get("tenant_id"),a.user(),row.get("role"),row.get("created_at"))!=1)throw new ResponseStatusException(CONFLICT);
        UUID tenant=(UUID)row.get("tenant_id");
        select(a,tenant);
        db.update("update organization_members set last_login=now() where user_id=? and tenant_id=?",a.user(),tenant);
        db.update("update invitation_messages set status='Acceptée',updated_at=now() where id=?",row.get("id"));
        audit(tenant,a.user(),"Invitation acceptée");
    }
    @GetMapping("/organizations/team")
    Object team(@AuthenticationPrincipal Actor a) {
        a.check("team.manage");
        return db.queryForList("select u.email,m.role from users u join organization_members m on u.id=m.user_id where not m.removed and m.tenant_id=?",a.tenant());
    }
    @GetMapping("/users/sessions")
    Object sessions(@AuthenticationPrincipal Actor a) {
        return db.queryForList("select id,created_at,expires from sessions where user_id=? and expires>now()",a.user());
    }
    @DeleteMapping("/users/sessions/{id}")
    void revoke(@AuthenticationPrincipal Actor a,@PathVariable UUID id) {
        if(db.update("delete from sessions where user_id=? and id=?",a.user(),id)==0) throw new ResponseStatusException(NOT_FOUND);
    }
}
