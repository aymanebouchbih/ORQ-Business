package com.orq.business.sales;

import com.orq.business.auth.Actor;
import java.util.*;
import java.time.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
class Overview {
    private final JdbcTemplate db;
    Overview(JdbcTemplate db){this.db=db;}

    @GetMapping("/api/v1/reports")
    Object report(@AuthenticationPrincipal Actor a,@RequestParam LocalDate start,@RequestParam LocalDate end){
        long days=end.toEpochDay()-start.toEpochDay()+1;
        if(days<1 || days>366) throw new ResponseStatusException(BAD_REQUEST);
        ZoneId zone=ZoneId.of("Africa/Casablanca");
        var from=start.atStartOfDay(zone).toOffsetDateTime();
        var until=end.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        var previous=start.minusDays(days).atStartOfDay(zone).toOffsetDateTime();
        var totals=db.queryForMap("""
           select coalesce(sum(net) filter(where created_at>=?),0)::text revenue,
           coalesce(sum(net) filter(where created_at<?),0)::text previous,
           coalesce(sum(total-paid) filter(where created_at>=?),0)::text balance,
           count(*) filter(where created_at>=?) invoices,
           (select coalesce(sum(amount),0)::text from payments where tenant_id=? and created_at>=? and created_at<?) received
           from sales where tenant_id=? and kind='FAC' and created_at>=? and created_at<?
           """,from,from,from,from,a.tenant(),from,until,a.tenant(),previous,until);
        var series=db.queryForList("""
           with daily as (
             select (created_at at time zone 'Africa/Casablanca')::date d,sum(net) n
             from sales where tenant_id=? and kind='FAC' and created_at>=? and created_at<? group by 1
           ) select d::text label,n::text amount,round(n*100/max(n) over())::int height from daily order by d
           """,a.tenant(),from,until);
        var activities=db.queryForList("select action,created_at from audit_logs where tenant_id=? order by created_at desc limit 20",a.tenant());
        return Map.of("totals",totals,"series",series,"activities",activities);
    }
}
