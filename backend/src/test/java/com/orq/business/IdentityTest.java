package com.orq.business;

import java.util.*;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ActiveProfiles("test")
@SpringBootTest(properties={"APP_ENV=development","APP_URL=http://localhost"})
@AutoConfigureMockMvc(printOnlyOnFailure=false, print=org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
class IdentityTest {
    static final PostgreSQLContainer<?> pg=new PostgreSQLContainer<>("postgres:17-alpine");
    @DynamicPropertySource static void props(DynamicPropertyRegistry r){
        pg.start();
        r.add("spring.datasource.url",pg::getJdbcUrl);
        r.add("spring.datasource.username",pg::getUsername);
        r.add("spring.datasource.password",pg::getPassword);
    }
    @AfterAll static void stop(){pg.stop();}
    @Autowired MockMvc mvc;
    @MockitoBean JavaMailSender mail;
    @Autowired org.springframework.jdbc.core.JdbcTemplate db;
    MockHttpServletRequestBuilder send(String path,String json){
        return post("/api/v1/"+path).header("Origin","http://localhost").header("X-ORQ","1")
            .contentType("application/json").content(json);
    }
    private UUID insert(String sql,Object... params){return db.queryForObject(sql+" returning id",UUID.class,params);}
    @Test void receiptsAndStockAreAtomic() throws Exception {
        UUID t=insert("insert into organizations(name) values('Depot')");
        UUID other=insert("insert into organizations(name) values('Autre')");
        UUID user=insert("insert into users(email,password_hash,verified) values('stock@orq.test','unused',true)");
        db.update("insert into organization_members(tenant_id,user_id,role) values(?,?,'INVENTORY')",t,user);
        String raw=UUID.randomUUID().toString();
        db.update("insert into sessions(tenant_id,user_id,access_hash,refresh_hash) values(?,?,encode(sha256(?::bytea),'hex'),?)",t,user,raw,raw);
        Cookie cookie=new Cookie("orq_access",raw);
        UUID w=insert("insert into warehouses(tenant_id,name) values(?,'A')",t);
        UUID v=insert("insert into warehouses(tenant_id,name) values(?,'B')",t);
        UUID foreign=insert("insert into warehouses(tenant_id,name) values(?,'C')",other);
        UUID s=insert("insert into suppliers(tenant_id,name) values(?,'F')",t);
        UUID p=insert("insert into products(tenant_id,name,kind,price,tax,sku) values(?,'Test','Produit',10,20,'sku')",t);
        String order="""
           {"id":"%s","warehouse":"%s","supplier":"%s","expected":"2030-01-01","items":[{"product":"%s","quantity":10,"cost":5}]}
           """.formatted(UUID.randomUUID(),w,s,p);
        mvc.perform(send("purchases",order).cookie(cookie).header("X-ORQ-Tenant",other)).andExpect(status().isPreconditionFailed());
        mvc.perform(send("purchases",order.replace(w.toString(),foreign.toString())).cookie(cookie)).andExpect(status().isNotFound());
        mvc.perform(send("purchases",order).cookie(cookie)).andExpect(status().isOk());
        UUID item=db.queryForObject("select id from purchase_order_items where tenant_id=?",UUID.class,t);
        String path="purchases/items/"+item+"/receive";
        String receipt="{\"quantity\":4,\"id\":\""+UUID.randomUUID()+"\"}";
        mvc.perform(send(path,receipt).cookie(cookie)).andExpect(status().isOk());
        mvc.perform(send(path,receipt).cookie(cookie)).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/purchases").cookie(cookie)).andExpect(jsonPath("$[0].remaining").value("6.000"));
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            java.util.concurrent.Callable<Integer> request=()->mvc.perform(send(path,"{\"quantity\":6,\"id\":\""+UUID.randomUUID()+"\"}").cookie(cookie)).andReturn().getResponse().getStatus();
            var first=pool.submit(request);
            var second=pool.submit(request);
            Assertions.assertEquals(Set.of(200,409),Set.of(first.get(),second.get()));
        }
        String move="""
            {"id":"%s","kind":"Transfert","quantity":3,"warehouse":"%s","destination":"%s","product":"%s","reason":"Test"}
            """.formatted(UUID.randomUUID(),w,v,p);
        mvc.perform(send("inventory/movements",move.replace(v.toString(),foreign.toString())).cookie(cookie)).andExpect(status().isNotFound());
        mvc.perform(send("inventory/movements",move).cookie(cookie)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/inventory").cookie(cookie)).andExpect(jsonPath("$[0].quantity").value("7.000")).andExpect(jsonPath("$[1].valuation").value("15.00"));
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            java.util.concurrent.Callable<Integer> request=()->mvc.perform(send("inventory/movements","""
               {"id":"%s","kind":"Sortie","quantity":6,"warehouse":"%s","product":"%s","reason":"Test"}
               """.formatted(UUID.randomUUID(),w,p)).cookie(cookie)).andReturn().getResponse().getStatus();
            var first=pool.submit(request);
            var second=pool.submit(request);
            Assertions.assertEquals(Set.of(200,409),Set.of(first.get(),second.get()));
        }
        Assertions.assertEquals(4,db.queryForObject("select count(*) from stock_movements where tenant_id=?",Integer.class,t));
        Assertions.assertEquals(4,db.queryForObject("select sum(quantity) from stock_levels where tenant_id=?",Integer.class,t));
    }
    @Test void treasuryAndSupplierPayments() throws Exception {
        UUID t=insert("insert into organizations(name) values('Finance')");
        UUID u=insert("insert into users(email,password_hash,verified) values('finance@orq.test','unused',true)");
        db.update("insert into organization_members(tenant_id,user_id,role) values(?,?,'ACCOUNTANT')",t,u);
        String raw=UUID.randomUUID().toString();
        db.update("insert into sessions(tenant_id,user_id,access_hash,refresh_hash) values(?,?,encode(sha256(?::bytea),'hex'),?)",t,u,raw,raw);
        Cookie cookie=new Cookie("orq_access",raw);
        UUID account=db.queryForObject("select id from treasury_accounts where tenant_id=?",UUID.class,t);
        UUID supplier=insert("insert into suppliers(tenant_id,name) values(?,'Local')",t);
        UUID warehouse=insert("insert into warehouses(tenant_id,name) values(?,'Depot')",t);
        UUID order=insert("insert into purchase_orders(id,tenant_id,serial,supplier_id,warehouse_id,expected) values(gen_random_uuid(),?,1,?,?,current_date)",t,supplier,warehouse);
        UUID bill=UUID.randomUUID();
        String invoice="""
          {"id":"%s","orderId":"%s","reference":"B-01","amount":"100.00","due":"2030-01-01"}
          """.formatted(bill,order);
        mvc.perform(send("purchases/bills",invoice).cookie(cookie)).andExpect(status().isOk());
        String path="purchases/bills/"+bill+"/payments";
        String pay="""
          {"id":"%s","account":"%s","amount":"40","method":"Carte"}
          """.formatted(UUID.randomUUID(),account);
        mvc.perform(send(path,pay).cookie(cookie)).andExpect(status().isOk());
        mvc.perform(send(path,pay).cookie(cookie)).andExpect(status().isConflict());
        mvc.perform(send(path,pay.replace("\"40\"","\"90\"")).cookie(cookie)).andExpect(status().isConflict());
        var today=java.time.LocalDate.now(java.time.ZoneId.of("Africa/Casablanca"));
        String entry="""
          {"id":"%s","account":"%s","label":"=test","amount":"12.25","kind":"Dépense","category":"Transport","booked":"%s","method":"Carte"}
          """.formatted(UUID.randomUUID(),account,today);
        mvc.perform(send("expenses",entry).cookie(cookie)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/treasury/accounts").cookie(cookie)).andExpect(jsonPath("$[0].balance").value("-52.25"));
        String query="?start="+today+"&end="+today;
        mvc.perform(get("/api/v1/reports/cash"+query).cookie(cookie)).andExpect(jsonPath("$.totals.debt").value("60.00"))
           .andExpect(jsonPath("$.totals.outgoing").value("52.25"));
        var csv=mvc.perform(get("/api/v1/reports/cash/csv"+query).cookie(cookie)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Assertions.assertTrue(csv.contains("'=test"));
        var pdf=mvc.perform(get("/api/v1/reports/cash/pdf"+query).cookie(cookie)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try(var doc=org.apache.pdfbox.Loader.loadPDF(pdf)){
            Assertions.assertTrue(new org.apache.pdfbox.text.PDFTextStripper().getText(doc).contains("-12.25"));
        }
    }
    @Test void membershipLifecycleAndTransfer() throws Exception {
        UUID t=insert("insert into organizations(name) values('Transfert')");
        UUID owner=insert("insert into users(email,password_hash,verified) values('ancien@example.test',?,true)",
            new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("old-owner-test"));
        UUID member=insert("insert into users(email,password_hash,verified) values('nouveau@example.test','unused',true)");
        db.update("insert into organization_members(tenant_id,user_id,role) values(?,?,'OWNER'),(?,?,'VIEWER')",t,owner,t,member);
        Cookie access=session(t,owner);
        mvc.perform(putMember(member,"{\"role\":\"COMMERCIAL\",\"active\":true}").cookie(access)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/organizations/members").cookie(access)).andExpect(jsonPath("$[?(@.role == 'COMMERCIAL')]").isNotEmpty());
        mvc.perform(send("organizations/members/"+member+"/transfer","{\"password\":\"wrong\"}").cookie(access)).andExpect(status().isForbidden());
        mvc.perform(send("organizations/members/"+member+"/transfer","{\"password\":\"old-owner-test\"}").cookie(access)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/users/me").cookie(access)).andExpect(status().isUnauthorized());
        Assertions.assertEquals(member,db.queryForObject("select user_id from organization_members where tenant_id=? and role='OWNER' and active",UUID.class,t));
        var fresh=session(t,member);
        mvc.perform(delete("/api/v1/organizations/members/"+owner).cookie(fresh).header("Origin","http://localhost").header("X-ORQ","1")).andExpect(status().isOk());
        Assertions.assertTrue(db.queryForObject("select exists(select 1 from users where id=?)",Boolean.class,owner));
        mvc.perform(get("/api/v1/organizations/members").cookie(fresh)).andExpect(jsonPath("$.length()").value(1));
    }
    @Test void platformTeamAndPlans() throws Exception {
        UUID t=insert("insert into organizations(name) values('Studio')");
        UUID owner=insert("insert into users(email,password_hash,verified) values('admin@orq.test',?,true)",
            new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("test-only-admin"));
        UUID viewer=insert("insert into users(email,password_hash,verified) values('viewer@orq.test','unused',true)");
        db.update("insert into organization_members(tenant_id,user_id,role) values(?,?,'OWNER'),(?,?,'VIEWER')",t,owner,t,viewer);
        Cookie access=session(t,owner),viewerAccess=session(t,viewer);
        mvc.perform(get("/api/v1/admin/statistics").cookie(access)).andExpect(status().isUnauthorized());
        String login="{\"email\":\"admin@orq.test\",\"password\":\"test-only-admin\"}";
        mvc.perform(send("admin/login",login)).andExpect(status().isUnauthorized());
        mvc.perform(send("organizations/invite","{\"email\":\"h@example.test\",\"role\":\"SUPER\"}").cookie(access)).andExpect(status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/organizations/members/"+owner)
            .cookie(access).header("Origin","http://localhost").header("X-ORQ","1")).andExpect(status().isForbidden());
        mvc.perform(send("public/contact","{\"name\":\"Test\",\"email\":\"contact@example.test\",\"message\":\"Bonjour\",\"website\":\"spam\"}")).andExpect(status().isBadRequest());
        mvc.perform(send("public/contact","{\"name\":\"Test\",\"email\":\"contact@example.test\",\"message\":\"Bonjour\"}")).andExpect(status().isOk());
        String permission="{\"role\":\"VIEWER\",\"active\":true,\"permissions\":[\"customers.read\",\"customers.create\"]}";
        mvc.perform(putMember(viewer,permission).cookie(access)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/users/me").cookie(viewerAccess)).andExpect(status().isUnauthorized());
        viewerAccess=session(t,viewer);
        mvc.perform(send("customers","{\"name\":\"Granular\"}").cookie(viewerAccess)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/invoices").cookie(viewerAccess)).andExpect(status().isForbidden());
        mvc.perform(putMember(viewer,permission.replace("true","false")).cookie(access)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/users/me").cookie(viewerAccess)).andExpect(status().isUnauthorized());
        mvc.perform(putMember(viewer,permission).cookie(access)).andExpect(status().isOk());
        db.update("update subscriptions set plan='starter',seat_override=2 where tenant_id=?",t);
        mvc.perform(get("/api/v1/inventory").cookie(access)).andExpect(status().isForbidden());
        mvc.perform(send("organizations/invite","{\"email\":\"more@example.test\",\"role\":\"VIEWER\"}").cookie(access)).andExpect(status().isConflict());
        db.update("insert into challenges(hash,email,purpose,tenant_id,role,expires) values(encode(sha256('expired'::bytea),'hex'),'admin@orq.test','invite',?,'VIEWER',now()-interval '1 hour')",t);
        mvc.perform(send("organizations/join","{\"code\":\"expired\"}").cookie(access)).andExpect(status().isBadRequest());
        db.update("insert into platform_admins(user_id) values(?)",owner);
        mvc.perform(send("admin/login",login)).andExpect(status().isOk());
        var capture=ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail,atLeastOnce()).send(capture.capture());
        String otp=capture.getValue().getText().split(" : ")[1];
        String verifyBody="{\"email\":\"admin@orq.test\",\"code\":\""+otp+"\"}";
        Cookie staff=mvc.perform(send("admin/verify",verifyBody)).andExpect(status().isOk()).andReturn().getResponse().getCookie("orq_platform");
        mvc.perform(send("admin/verify",verifyBody)).andExpect(status().isUnauthorized());
        for(String route:List.of("statistics","organizations","users","invitations","subscriptions","plans","audit","requests","support"))
            mvc.perform(get("/api/v1/admin/"+route).cookie(staff)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/customers").cookie(staff)).andExpect(status().isUnauthorized());
        String ticket=mvc.perform(send("support/tickets","{\"subject\":\"Help\",\"category\":\"Produit\",\"priority\":\"Normale\",\"body\":\"Test\"}").cookie(access))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString().replace("\"","");
        UUID another=insert("insert into organizations(name) values('Other support')");
        db.update("insert into organization_members(tenant_id,user_id,role) values(?,?,'OWNER')",another,viewer);
        Cookie stranger=session(another,viewer);
        mvc.perform(get("/api/v1/support/tickets/"+ticket).cookie(stranger)).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(send("support/tickets/"+ticket,"{\"body\":\"bad\"}").cookie(stranger)).andExpect(status().isNotFound());
        mvc.perform(send("admin/support/"+ticket,"{\"body\":\"ok\",\"status\":\"Résolu\"}").cookie(staff)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/support/tickets/"+ticket).cookie(access)).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(send("admin/organizations/"+t,"{\"action\":\"suspend\",\"password\":\"wrong\"}").cookie(staff)).andExpect(status().isForbidden());
        mvc.perform(send("admin/organizations/"+t,"{\"action\":\"suspend\",\"password\":\"test-only-admin\"}").cookie(staff)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/users/me").cookie(access)).andExpect(status().isUnauthorized());
    }
    private Cookie session(UUID t,UUID id){
        String raw=UUID.randomUUID().toString();
        db.update("insert into sessions(tenant_id,user_id,access_hash,refresh_hash) values(?,?,encode(sha256(?::bytea),'hex'),?)",t,id,raw,raw);
        return new Cookie("orq_access",raw);
    }
    private MockHttpServletRequestBuilder putMember(UUID id,String data){
        return put("/api/v1/organizations/members/"+id).header("Origin","http://localhost").header("X-ORQ","1").contentType("application/json").content(data);
    }
    @Test void isolationAndRotation() throws Exception {
        String body="{\"email\":\"owner@orq.test\",\"password\":\"test-only-password\",\"name\":\"Atlas\"}";
        mvc.perform(post("/api/v1/auth/register").contentType("application/json").content(body)).andExpect(status().isForbidden());
        mvc.perform(send("auth/register",body)).andExpect(status().isOk());
        var captor=ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(captor.capture());
        String code=captor.getValue().getText().split("#verify=")[1];
        mvc.perform(send("auth/verify","{\"code\":\""+code+"\"}")).andExpect(status().isOk());
        var login=mvc.perform(send("auth/login",body)).andExpect(status().isOk()).andReturn().getResponse();
        Cookie access=login.getCookie("orq_access"), refresh=login.getCookie("orq_refresh");
        Assertions.assertTrue(access.isHttpOnly());
        mvc.perform(send("organizations/onboarding","""
          {"name":"Atlas","sector":"Services","language":"fr","currency":"MAD","plan":"pro","finish":true}
          """).cookie(access)).andExpect(status().isOk());
        UUID other=db.queryForObject("insert into organizations(name) values('Other') returning id",UUID.class);
        mvc.perform(send("organizations/"+other+"/select","{}").cookie(access)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/users/me").cookie(access)).andExpect(jsonPath("$.organizations.length()").value(1));
        String client="{\"name\":\"Atlas\"}";
        String product="{\"name\":\"Conseil\",\"sku\":\"S-1\",\"price\":\"100.00\",\"tax\":\"20\",\"kind\":\"Service\"}";
        String customer=mvc.perform(send("customers",client).cookie(access)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String item=mvc.perform(send("products",product).cookie(access)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String order="{\"customer\":"+customer+",\"due\":\"2099-01-01\",\"items\":[{\"product\":"+item+",\"quantity\":2,\"discount\":10}]}";
        String quote=mvc.perform(send("quotes",order).cookie(access)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString().replace("\"","");
        mvc.perform(send("quotes/"+quote+"/convert","{}").cookie(access)).andExpect(status().isConflict());
        for(String step:List.of("send","accept","convert"))
            mvc.perform(send("quotes/"+quote+"/"+step,"{}").cookie(access)).andExpect(status().isOk());
        mvc.perform(send("quotes/"+quote+"/convert","{}").cookie(access)).andExpect(status().isConflict());
        UUID inv=db.queryForObject("select id from sales where kind='FAC'",UUID.class);
        byte[] pdf=mvc.perform(get("/api/v1/invoices/"+inv+"/pdf").cookie(access)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try(var doc=org.apache.pdfbox.Loader.loadPDF(pdf)){
            Assertions.assertTrue(new org.apache.pdfbox.text.PDFTextStripper().getText(doc).contains("216.00"));
        }
        for(int amount:List.of(100,117,116)){
            String payment="{\"id\":\""+UUID.randomUUID()+"\",\"sale\":\""+inv+"\",\"method\":\"Carte\",\"amount\":"+amount+"}";
            mvc.perform(send("payments",payment).cookie(access)).andExpect(status().is(amount==117?409:200));
            if(amount==100) mvc.perform(get("/api/v1/invoices").cookie(access)).andExpect(jsonPath("$[0].balance").value("116.00"));
        }
        mvc.perform(get("/api/v1/invoices").cookie(access)).andExpect(jsonPath("$[0].balance").value("0.00"));
        var today=java.time.LocalDate.now(java.time.ZoneId.of("Africa/Casablanca"));
        mvc.perform(get("/api/v1/reports?start="+today+"&end="+today).cookie(access)).andExpect(jsonPath("$.totals.received").value("216.00"));
        UUID foreignId=db.queryForObject("insert into customers(tenant_id,name) values(?,'Hidden') returning id",UUID.class,other);
        mvc.perform(get("/api/v1/customers").cookie(access)).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(send("customers/"+foreignId+"/archive?value=true","{}").cookie(access)).andExpect(status().isNotFound());
        Assertions.assertFalse(db.queryForObject("select archived from customers where id=?",Boolean.class,foreignId));
        mvc.perform(send("copilot","{\"text\":\"Mes ventes du mois\"}").cookie(access))
            .andExpect(status().isOk()).andExpect(jsonPath("$.result.value").value("1 facture(s) · 180.00 MAD"));
        mvc.perform(send("copilot","{\"text\":\"Supprimer les clients\"}").cookie(access))
            .andExpect(jsonPath("$.result.relevant").value(false));
        for(String topic:List.of("late","quotes","due","sales","payments","stock")){
            mvc.perform(send("automations","{\"topic\":\""+topic+"\",\"enabled\":true,\"hour\":23}").cookie(access)).andExpect(status().isOk());
        }
        for(int i=0;i<2;i++)mvc.perform(send("automations/run","{}").cookie(access)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/automations/history").cookie(access)).andExpect(jsonPath("$.length()").value(6));
        Assertions.assertEquals(0,db.queryForObject("select count(*) from automation_executions where status='Erreur'",Integer.class));
        mvc.perform(get("/api/v1/notifications").cookie(access)).andExpect(jsonPath("$.length()").value(1));
        db.update("update organization_members set role='VIEWER' where user_id=(select id from users where email='owner@orq.test')");
        mvc.perform(send("automations/run","{}").cookie(access)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/organizations/team").cookie(access)).andExpect(status().isForbidden());
        mvc.perform(send("auth/refresh","{}").cookie(refresh)).andExpect(status().isOk());
        mvc.perform(send("auth/refresh","{}").cookie(refresh)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users/me").cookie(access)).andExpect(status().isUnauthorized());
    }
}
