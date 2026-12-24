package com.orq.business.auth;

import java.util.UUID;
import java.util.Set;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

public record Actor(UUID user, UUID tenant, UUID session, String role, String email, Set<String> permissions,Set<String> features,boolean ready) {
    public boolean can(String code){return permissions.contains(code);}
    public void check(String code){if(!can(code))throw new ResponseStatusException(HttpStatus.FORBIDDEN);}
    public void require(String... roles) {
        if (!Set.of("OWNER","ADMIN").contains(role) && !Set.of(roles).contains(role))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
}
