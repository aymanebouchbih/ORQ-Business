package com.orq.business.auth;

import java.util.*;
import jakarta.servlet.http.*;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name="APP_ENV",havingValue="development")
@org.springframework.context.annotation.Profile("!test")
class Demo implements ApplicationRunner {
    private final JdbcTemplate db;
    private final Identity identity;
    private final String password=Security.token();
    private static final String EMAIL="demo@orq.test";
    Demo(JdbcTemplate db,Identity identity){this.db=db;this.identity=identity;}
    @PostMapping("/api/v1/auth/demo")
    void open(HttpServletRequest req,HttpServletResponse res){
        identity.login(new Identity.Login(EMAIL,password),req,res);
    }
    @Override @Transactional
    public void run(ApplicationArguments args){
        UUID owner=UUID.fromString("10000000-0000-4000-8000-000000000001");
        String digest=new BCryptPasswordEncoder(12).encode(password);
        if(db.update("update users set password_hash=? where id=? and email=?",digest,owner,EMAIL)>0)return;
        db.update("insert into users(id,email,password_hash,verified) values(?,?,?,true)",owner,EMAIL,digest);
        UUID viewer=db.queryForObject("insert into users(email,password_hash,verified) values('lecture@orq.test',?,true) returning id",UUID.class,digest);
        for(String org:List.of("Atlas Studio","Riad Design")){
            UUID tenant=db.queryForObject("insert into organizations(name) values(?) returning id",UUID.class,org);
            db.update("insert into organization_members(tenant_id,user_id,role) values(?,?,'OWNER'),(?,?,'VIEWER')",tenant,owner,tenant,viewer);
            UUID product=db.queryForObject("insert into products(tenant_id,name,kind,sku,price,tax) values(?,'Conseil design','Service','DS-01',750,20) returning id",UUID.class,tenant);
            db.update("insert into products(tenant_id,name,kind,sku,price,tax) values(?,'Carnet A5','Produit','CA-01',80,20)",tenant);
            int i=0;
            for(String client:List.of("Argan Atelier","Casa Mobilier","Tiziri Conseil","Noria Textile","Safran Studio","Medina Création")){
                i++;
                UUID customer=db.queryForObject("insert into customers(tenant_id,name,email) values(?,?,?) returning id",UUID.class,tenant,client,"client"+i+"@example.test");
                int qty=org.startsWith("Atlas")?i*2+1:i;
                int paid=i%3==0?0:i%2==0?qty*450:qty*900;
                int days=(6-i)*4;
                UUID sale=db.queryForObject("""
                   insert into sales(tenant_id,customer_id,customer_name,issuer,kind,serial,status,due,net,total,paid,created_at)
                   values(?,?,?,?,'FAC',?,?,current_date+10,?,?,?,now()-make_interval(days=>?)) returning id
                   """,UUID.class,tenant,customer,client,org,i,paid==0?"Émise":paid==qty*900?"Payée":"Partielle",qty*750,qty*900,paid,days);
                db.update("insert into sale_items(tenant_id,sale_id,product_id,name,quantity,price,tax,discount,net,total) values(?,?,?,'Conseil design',?,750,20,0,?,?)",
                    tenant,sale,product,qty,qty*750,qty*900);
                if(paid>0) db.update("insert into payments(id,tenant_id,sale_id,amount,method,created_at) values(gen_random_uuid(),?,?,?,'Virement',now()-make_interval(days=>?))",tenant,sale,paid,days);
                db.update("insert into audit_logs(tenant_id,user_id,action,created_at) values(?,?,?,now()-make_interval(days=>?))",tenant,owner,"FAC-"+i+" émise · "+client,days);
            }
        }
    }
}
