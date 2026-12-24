package com.orq.business.documents;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class DocumentsTest {
    @Test void rejectsUnsafeFiles(){
        byte[] pdf="%PDF-1.7".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        assertEquals("application/pdf",Documents.validate("fiche.pdf",pdf));
        for(String name:new String[]{"../fiche.pdf","a\\b.pdf","a/b.pdf","a:foo.pdf","image.png","fiche.exe","fiche\n.pdf"})
            assertThrows(ResponseStatusException.class,()->Documents.validate(name,pdf));
        assertThrows(ResponseStatusException.class,()->Documents.validate("too-large.pdf",new byte[5242881]));
    }
}
