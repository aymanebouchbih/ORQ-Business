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

import java.time.*;
import java.text.Normalizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

@RestController
@RequestMapping("/api/v1/copilot")
class Insights {
    private final JdbcTemplate db;
    private final boolean enabled;
    private final RestClient classifier;
    static final ZoneId ZONE=ZoneId.of("Africa/Casablanca");
    record Question(@NotBlank @Size(max=300) String text){}
    record Intent(String topic,String period){}
    record Answer(String title,String value,boolean relevant){}
    Insights(JdbcTemplate db,@Value("${AI_ENABLED:false}") boolean enabled){
        this.db=db;
        this.enabled=enabled;
        var factory=new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(2000);
        classifier=RestClient.builder().baseUrl("http://ai-service:8000").requestFactory(factory).build();
    }
    static Intent local(String text){
        String s=Normalizer.normalize(text.toLowerCase(Locale.ROOT),Normalizer.Form.NFD).replaceAll("\\p{M}","");
        String period=s.contains("aujourd")?"today":s.contains("semaine")?"week":"month";
        String topic=s.matches("(?s).*(impaye|non regle|pas paye|retard|creance).*")?"unpaid":
            s.matches("(?s).*(stock|rupture|reapprovision).*")?"stock":
            s.matches("(?s).*(depense|decaissement|sorties).*")?"expenses":
            s.matches("(?s).*(vente|chiffre|\\bca\\b|commercial).*")?"sales":"unknown";
        return new Intent(topic,period);
    }
    @PostMapping
    Object ask(@AuthenticationPrincipal Actor a,@Valid @RequestBody Question q){
        Intent intent=local(q.text);
        String source="Règles locales";
        if(enabled){
            try{
                Intent result=classifier.post().uri("/intent").body(q).retrieve().body(Intent.class);
                if(result!=null&&Set.of("sales","stock","expenses","unpaid","unknown").contains(result.topic)
                    &&Set.of("today","week","month").contains(result.period)){
                    intent=result;
                    source="FastAPI · règles";
                }
            }catch(org.springframework.web.client.RestClientException ignored){source="Règles locales · FastAPI indisponible";}
        }
        LocalDate today=LocalDate.now(ZONE);
        LocalDate start=switch(intent.period){case "today"->today;case "week"->today.with(DayOfWeek.MONDAY);default->today.withDayOfMonth(1);};
        return Map.of("source",source,"result",answer(a.tenant(),intent.topic,start,today));
    }
    Answer answer(UUID tenant,String topic,LocalDate start,LocalDate end){
        var from=start.atStartOfDay(ZONE).toOffsetDateTime();
        var until=end.plusDays(1).atStartOfDay(ZONE).toOffsetDateTime();
        String period=start.equals(end)?start.toString():start+" → "+end;
        return switch(topic){
            case "sales"->new Answer("Ventes HT · "+period,db.queryForObject("""
              select count(*)||' facture(s) · '||coalesce(sum(net),0)::text||' MAD'
              from sales where tenant_id=? and kind='FAC' and created_at>=? and created_at<?
              """,String.class,tenant,from,until),true);
            case "expenses"->new Answer("Décaissements · "+period,db.queryForObject("""
              select coalesce(-sum(delta),0)::text||' MAD' from cash_flows where tenant_id=? and delta<0 and booked between ? and ?
              """,String.class,tenant,start,end),true);
            case "stock"->list("Stock au seuil ou en dessous",db.queryForList("""
              select p.name||' ('||w.name||') · '||l.quantity::text from stock_levels l
              join products p on p.id=l.product_id and p.tenant_id=l.tenant_id
              join warehouses w on w.id=l.warehouse_id and w.tenant_id=l.tenant_id
              where l.tenant_id=? and l.quantity<=l.threshold and not p.archived order by l.quantity,p.name limit 11
              """,String.class,tenant));
            case "unpaid","late","due","quotes"->{
                String condition=switch(topic){
                    case "quotes"->"kind='DEV' and status in ('Envoyé','Brouillon') and due between ? and ?+3";
                    case "late"->"kind='FAC' and paid<total and due<? and due<?";
                    case "due"->"kind='FAC' and paid<total and due between ? and ?+3";
                    default->"kind='FAC' and paid<total and ?::date=?::date";
                };
                String title=switch(topic){case "quotes"->"Devis expirant sous 3 jours";case "late"->"Factures en retard";case "due"->"Échéances sous 3 jours";default->"Factures non soldées";};
                yield list(title,db.queryForList("select customer_name||' · '||kind||'-'||serial||' · '||(total-paid)::text||' MAD' from sales where tenant_id=? and "+condition+" order by due,serial limit 11",String.class,tenant,end,end));
            }
            case "payments"->list("Paiements de la veille",db.queryForList("""
              select 'FAC-'||s.serial||' · '||p.amount::text||' MAD' from payments p join sales s on s.id=p.sale_id and s.tenant_id=p.tenant_id
              where p.tenant_id=? and p.created_at>=? and p.created_at<? order by p.created_at desc limit 11
              """,String.class,tenant,from,until));
            default->new Answer("Question non reconnue","Sujets disponibles : ventes, impayés, stock et décaissements.",false);
        };
    }
    private Answer list(String title,List<String> lines){
        return new Answer(title,lines.isEmpty()?"Aucun résultat.":String.join("\n",lines.stream().limit(10).toList())+
            (lines.size()>10?"\nListe limitée à 10 résultats.":""),!lines.isEmpty());
    }
}
