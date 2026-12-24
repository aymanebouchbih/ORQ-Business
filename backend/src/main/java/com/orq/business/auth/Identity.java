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
    private final JdbcTemplate db;
    private final JavaMailSender mail;
    private final String base;
    private final boolean secure;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final String dummy = passwords.encode(token());
    private final Map<String,Deque<Long>> attempts = new ConcurrentHashMap<>();

    Identity(JdbcTemplate db,JavaMailSender mail,@Value("${APP_URL:http://localhost}") String base,
             @Value("${APP_ENV:production}") String env) {
        this.db=db;
        this.mail=mail;
        this.base=base;
        secure=!env.equals("development");
        if (secure && !base.startsWith("https://")) throw new IllegalStateException("HTTPS required");
    }

    record Login(@Email @NotBlank @Size(max=254) String email,@NotBlank @Size(min=10,max=72) String password) {}
    record Signup(@Email @NotBlank @Size(max=254) String email,@NotBlank @Size(min=10,max=72) String password,
                  @NotBlank @Size(max=120) String name) {}
    record Address(@NotBlank @Email @Size(max=254) String email) {}
    record Code(@NotBlank @Size(max=64) String code) {}
    record Reset(@NotBlank @Size(max=64) String code,@NotBlank @Size(min=10,max=72) String password) {}
    record Org(@NotBlank @Size(max=120) String name) {}
    record Invite(@NotBlank @Email @Size(max=254) String email,
                  @NotNull @Pattern(regexp="ADMIN|COMMERCIAL|ACCOUNTANT|INVENTORY|VIEWER") String role) {}
    private String email(String s){return s.strip().toLowerCase(Locale.ROOT);}
    private String encode(String s){
        if(s.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72) throw new ResponseStatusException(BAD_REQUEST);
        return passwords.encode(s);
    }
    private synchronized void limit(String key) {
        long start=System.currentTimeMillis()-60000;
        attempts.values().removeIf(q->q.isEmpty() || q.getLast()<start);
        var q=attempts.computeIfAbsent(key,k->new ArrayDeque<>());
        while(!q.isEmpty() && q.getFirst()<start) q.removeFirst();
        if(q.size()>=12) throw new ResponseStatusException(TOO_MANY_REQUESTS);
        q.addLast(System.currentTimeMillis());
    }
    private void challenge(String address,String purpose,UUID tenant,String role) {
        String raw=token();
        db.update("delete from challenges where email=? and purpose=? and tenant_id is not distinct from ?",address,purpose,tenant);
        db.update("insert into challenges(hash,email,purpose,tenant_id,role) values(?,?,?,?,?)",hash(raw),address,purpose,tenant,role);
        var msg=new SimpleMailMessage();
        msg.setFrom("ORQ <noreply@orq.test>");
        msg.setTo(address);
        msg.setSubject("ORQ Business • "+purpose);
        msg.setText("Lien personnel valable 30 minutes : "+base+"/#"+purpose+"="+raw);
        try {mail.send(msg);} catch(MailException e){throw new ResponseStatusException(SERVICE_UNAVAILABLE);}
    }
    private Map<String,Object> consume(String code,String purpose) {
        return db.queryForList("delete from challenges where hash=? and purpose=? and expires>now() returning *",
            hash(code),purpose).stream().findFirst().orElseThrow(()->new ResponseStatusException(BAD_REQUEST));
    }
    private UUID create(UUID user,String name) {
        UUID id=db.queryForObject("insert into organizations(name) values(?) returning id",UUID.class,name.strip());
        db.update("insert into organization_members(tenant_id,user_id,role) values(?,?,'OWNER')",id,user);
        audit(id,user,"Entreprise créée");
        return id;
    }
    private void audit(UUID tenant,UUID user,String action) {
        db.update("insert into audit_logs(tenant_id,user_id,action) values(?,?,?)",tenant,user,action);
    }
    @PostMapping("/auth/register")
    void register(@Valid @RequestBody Signup input,HttpServletRequest req) {
        limit(req.getRemoteAddr());
        String address=email(input.email);
        UUID user=db.queryForObject("insert into users(email,password_hash) values(?,?) on conflict do nothing returning id",
            UUID.class,address,encode(input.password));
        create(user,input.name);
        challenge(address,"verify",null,null);
    }
    @PostMapping("/auth/verify")
    void verify(@Valid @RequestBody Code input) {
        db.update("update users set verified=true where email=?",consume(input.code,"verify").get("email"));
    }
    @PostMapping("/auth/forgot")
    void forgot(@Valid @RequestBody Address input,HttpServletRequest req) {
        limit(req.getRemoteAddr());
        String address=email(input.email);
        if(Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from users where email=? and verified)",Boolean.class,address)))
            challenge(address,"reset",null,null);
    }
    @PostMapping("/auth/reset")
    void reset(@Valid @RequestBody Reset input) {
        var address=consume(input.code,"reset").get("email");
        UUID user=db.queryForObject("update users set password_hash=?,updated_at=now() where email=? returning id",
            UUID.class,encode(input.password),address);
        db.update("delete from sessions where user_id=?",user);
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
            where u.email=? order by m.created_at limit 1
            """,email(input.email)).stream().findFirst().orElse(Map.of());
        if(!passwords.matches(input.password,(String)row.getOrDefault("password_hash",dummy)) || !Boolean.TRUE.equals(row.get("verified")))
            throw new ResponseStatusException(UNAUTHORIZED);
        String access=token(),refresh=token();
        db.update("insert into sessions(user_id,tenant_id,access_hash,refresh_hash) values(?,?,?,?)",
            row.get("id"),row.get("tenant_id"),hash(access),hash(refresh));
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
            where m.user_id=? order by m.created_at
            """,a.user()));
    }
    @PostMapping("/organizations")
    void add(@AuthenticationPrincipal Actor a,@Valid @RequestBody Org input) {select(a,create(a.user(),input.name));}
    @PostMapping("/organizations/{id}/select")
    void select(@AuthenticationPrincipal Actor a,@PathVariable UUID id) {
        if(db.update("""
            update sessions set tenant_id=? where id=? and exists
            (select 1 from organization_members where user_id=? and tenant_id=?)
            """,id,a.session(),a.user(),id)==0) throw new ResponseStatusException(FORBIDDEN);
    }
    @PutMapping("/organizations/current")
    void rename(@AuthenticationPrincipal Actor a,@Valid @RequestBody Org input) {
        a.require();
        db.update("update organizations set name=?,updated_at=now() where id=?",input.name.strip(),a.tenant());
        audit(a.tenant(),a.user(),"Entreprise renommée");
    }
    @PostMapping("/organizations/invite")
    void invite(@AuthenticationPrincipal Actor a,@Valid @RequestBody Invite input) {
        a.require();
        limit(a.user().toString());
        challenge(email(input.email),"invite",a.tenant(),input.role);
        audit(a.tenant(),a.user(),"Invitation envoyée");
    }
    @PostMapping("/organizations/join")
    void join(@AuthenticationPrincipal Actor a,@Valid @RequestBody Code input) {
        var row=consume(input.code,"invite");
        if(!a.email().equals(row.get("email"))) throw new ResponseStatusException(FORBIDDEN);
        db.update("insert into organization_members(tenant_id,user_id,role) values(?,?,?)",row.get("tenant_id"),a.user(),row.get("role"));
        audit((UUID)row.get("tenant_id"),a.user(),"Invitation acceptée");
    }
    @GetMapping("/organizations/team")
    Object team(@AuthenticationPrincipal Actor a) {
        a.require();
        return db.queryForList("select u.email,m.role from users u join organization_members m on u.id=m.user_id where m.tenant_id=?",a.tenant());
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

