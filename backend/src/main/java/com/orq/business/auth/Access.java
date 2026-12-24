package com.orq.business.auth;

import java.util.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Component
class Access {
    private final JdbcTemplate db;
    Access(JdbcTemplate db){this.db=db;}
    static Set<String> defaults(String role){
        var rights=new HashSet<>(List.of("customers.read","invoices.read","reports.read"));
        if(List.of("OWNER","ADMIN").contains(role))
            rights.addAll(List.of("customers.create","customers.update","customers.delete","invoices.create","invoices.update","payments.manage","products.manage","inventory.manage","expenses.manage","team.manage","settings.manage"));
        if(role.equals("COMMERCIAL"))rights.addAll(List.of("customers.create","customers.update","customers.delete","invoices.create","invoices.update","products.manage","payments.manage"));
        if(role.equals("INVENTORY"))rights.addAll(List.of("products.manage","inventory.manage"));
        if(role.equals("ACCOUNTANT"))rights.addAll(List.of("invoices.create","invoices.update","payments.manage","expenses.manage"));
        return rights;
    }
    Set<String> rights(UUID tenant,UUID user,String role,boolean custom){
        if(!custom||role.equals("OWNER"))return defaults(role);
        return new HashSet<>(db.queryForList("select permission from member_permissions where tenant_id=? and user_id=?",String.class,tenant,user));
    }
    Actor actor(Actor a,boolean custom,boolean ready){
        var features=db.queryForList("""
            select f.feature from subscriptions s join plan_features f on s.plan=f.plan where s.tenant_id=?
            """,String.class,a.tenant());
        return new Actor(a.user(),a.tenant(),a.session(),a.role(),a.email(),rights(a.tenant(),a.user(),a.role(),custom),Set.copyOf(features),ready);
    }
    static boolean allowed(Actor a,HttpServletRequest r){
        String uri=org.springframework.web.util.UrlPathHelper.defaultInstance.getPathWithinApplication(r);
        String path=uri.replaceFirst("^/api/v1/","").split("/",2)[0];
        if(!a.ready()&&!Set.of("users","auth","public","health","admin").contains(path)
           &&!Set.of("/api/v1/organizations/onboarding","/api/v1/organizations/subscription","/api/v1/organizations/join").contains(uri)
           &&!uri.matches("/api/v1/organizations/[a-fA-F0-9-]+/select"))return false;
        if(Set.of("inventory","purchases","warehouses","suppliers").contains(path)&&!a.features().contains("operations"))return false;
        if(path.equals("reports")&&uri.contains("/reports/cash")&&!a.features().contains("reports"))return false;
        if(path.equals("copilot")&&!a.features().contains("copilot"))return false;
        if(Set.of("notifications","automations").contains(path)&&!a.features().contains("automation"))return false;
        return switch(path){
            case "customers","leads"->a.can("customers.read");
            case "treasury","expenses"->a.can("reports.read")||a.can("expenses.manage");
            case "purchases"->!uri.contains("/bills")||a.can("reports.read")||a.can("expenses.manage");
            case "quotes","invoices","payments"->a.can("invoices.read");
            case "reports","copilot"->a.can("reports.read")&&(!uri.contains("/reports/cash")||a.features().contains("reports"));
            default->true;
        };
    }
    void seats(UUID tenant,String email){
        db.queryForObject("select id from organizations where id=? for update",UUID.class,tenant);
        boolean room=Boolean.TRUE.equals(db.queryForObject("""
          select (select count(*) from organization_members m where m.tenant_id=s.tenant_id and active and not removed)
            +(select count(*) from challenges c where c.tenant_id=s.tenant_id and purpose='invite' and email<>? and expires>now())
            <coalesce(s.seat_override,p.seats) from subscriptions s join subscription_plans p on p.code=s.plan where s.tenant_id=?
          """,Boolean.class,email,tenant));
        if(!room)throw new ResponseStatusException(CONFLICT);
    }
}
