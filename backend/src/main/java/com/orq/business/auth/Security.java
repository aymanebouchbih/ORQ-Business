package com.orq.business.auth;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.io.IOException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

@Configuration
class Security {
    private static final SecureRandom RNG = new SecureRandom();
    static String token() {
        byte[] data = new byte[32];
        RNG.nextBytes(data);
        return HexFormat.of().formatHex(data);
    }
    static String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    static String cookie(HttpServletRequest req,String key) {
        Cookie c = WebUtils.getCookie(req,key);
        return c == null ? "" : c.getValue();
    }

    @Bean
    SecurityFilterChain chain(HttpSecurity http, JdbcTemplate db, Access policy, @Value("${APP_URL:http://localhost}") String origin) throws Exception {
        var sessions = new OncePerRequestFilter() {
            @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain next)
                    throws IOException, ServletException {
                res.setHeader("X-Request-ID", UUID.randomUUID().toString());
                String route=org.springframework.web.util.UrlPathHelper.defaultInstance.getPathWithinApplication(req);
                boolean platform=route.startsWith("/api/v1/admin/");
                if(platform){
                    String session=cookie(req,"orq_platform");
                    if(!session.isBlank())db.query("""
                      select p.user_id,p.authority,u.email from platform_sessions s
                      join platform_admins p on p.user_id=s.user_id join users u on p.user_id=u.id
                      where s.hash=? and s.expires>now() and p.active and not u.disabled and u.verified
                      """,(r,i)->new Staff(r.getObject(1,UUID.class),r.getString(2),r.getString(3)),hash(session))
                      .stream().findFirst().ifPresent(staff->SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(staff,null,List.of(
                            new org.springframework.security.core.authority.SimpleGrantedAuthority("PLATFORM")))));
                }
                String access = platform?"":cookie(req,"orq_access");
                if (!access.isBlank()) {
                    db.query("""
                        select s.user_id,s.tenant_id,s.id,m.role,u.email,m.custom_access,o.onboarded from sessions s
                        join organization_members m using(user_id,tenant_id) join users u on u.id=s.user_id
                        join organizations o on o.id=s.tenant_id where m.active and not m.removed and not u.disabled and not o.suspended and s.access_hash=? and s.access_until>now() and s.expires>now() and u.verified
                        """, (r,i)->policy.actor(new Actor(r.getObject(1,UUID.class),r.getObject(2,UUID.class),
                            r.getObject(3,UUID.class),r.getString(4),r.getString(5),Set.of(),Set.of(),false),r.getBoolean(6),r.getBoolean(7)),hash(access))
                        .stream().findFirst().ifPresent(a -> SecurityContextHolder.getContext()
                            .setAuthentication(new UsernamePasswordAuthenticationToken(a,null,List.of())));
                }
                var auth=SecurityContextHolder.getContext().getAuthentication();
                if(auth!=null && auth.getPrincipal() instanceof Actor a && !Access.allowed(a,req)){
                    res.setStatus(403);
                    return;
                }
                String expected=req.getHeader("X-ORQ-Tenant");
                if(expected!=null && auth!=null && auth.getPrincipal() instanceof Actor a
                        && !a.tenant().toString().equals(expected)){
                    res.setStatus(412);
                    return;
                }
                next.doFilter(req,res);
            }
        };
        return http.sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .requestCache(c->c.disable()).logout(l->l.disable())
            .csrf(c->c.requireCsrfProtectionMatcher(r-> !Set.of("GET","HEAD","OPTIONS").contains(r.getMethod())
                && !(origin.equals(r.getHeader("Origin")) && "1".equals(r.getHeader("X-ORQ")))))
            .addFilterBefore(sessions,AnonymousAuthenticationFilter.class)
            .exceptionHandling(e->e.authenticationEntryPoint((r,s,x)->s.setStatus(401))
                .accessDeniedHandler((r,s,x)->s.setStatus(403)))
            .authorizeHttpRequests(a->a.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers("/api/v1/health","/api/v1/auth/**","/api/v1/public/**","/api/v1/admin/login","/api/v1/admin/verify").permitAll()
                .requestMatchers("/api/v1/admin/**").hasAuthority("PLATFORM")
                .anyRequest().authenticated()).build();
    }
}
