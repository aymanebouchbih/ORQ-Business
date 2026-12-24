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

import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/v1/public")
class PublicApi {
    private final JdbcTemplate db;
    private final Identity identity;
    PublicApi(JdbcTemplate db,Identity identity){this.db=db;this.identity=identity;}
    @GetMapping("/plans")
    Object plans(){
        return db.queryForList("""
          select p.code,p.name,p.price::text,p.currency,p.period,p.seats,p.trial,string_agg(f.feature,',' order by f.feature) features
          from subscription_plans p join plan_features f on f.plan=p.code where p.active group by p.code order by p.seats,p.name
          """);
    }
    record Request(@NotBlank @Size(max=120) String name,@NotBlank @Email @Size(max=254) String email,
                   @Size(max=120) String company,@NotBlank @Size(min=5,max=2000) String message,@Size(max=0) String website){}
    @PostMapping("/{kind:contact|demo-requests}")
    void contact(HttpServletRequest req,@PathVariable String kind,@Valid @RequestBody Request r){
        identity.limit("public:"+req.getRemoteAddr());
        identity.limit("form:"+r.email.toLowerCase(Locale.ROOT));
        db.update("insert into contact_requests(kind,name,email,company,message) values(?,?,?,?,?)",kind,r.name,r.email,r.company,r.message);
    }
}
