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
        db.update("update organization_members set role='VIEWER'");
        mvc.perform(get("/api/v1/organizations/team").cookie(access)).andExpect(status().isForbidden());
        mvc.perform(send("auth/refresh","{}").cookie(refresh)).andExpect(status().isOk());
        mvc.perform(send("auth/refresh","{}").cookie(refresh)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users/me").cookie(access)).andExpect(status().isUnauthorized());
    }
}
