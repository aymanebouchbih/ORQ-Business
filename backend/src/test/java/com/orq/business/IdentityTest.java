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
        db.update("update organization_members set role='VIEWER'");
        mvc.perform(get("/api/v1/organizations/team").cookie(access)).andExpect(status().isForbidden());
        mvc.perform(send("auth/refresh","{}").cookie(refresh)).andExpect(status().isOk());
        mvc.perform(send("auth/refresh","{}").cookie(refresh)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users/me").cookie(access)).andExpect(status().isUnauthorized());
    }
}
