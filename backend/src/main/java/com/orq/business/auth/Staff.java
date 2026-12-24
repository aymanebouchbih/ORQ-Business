package com.orq.business.auth;

import java.util.UUID;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.FORBIDDEN;

public record Staff(UUID id,String authority,String email){
    public void requireSuper(){if(!authority.equals("SUPER"))throw new ResponseStatusException(FORBIDDEN);}
}
