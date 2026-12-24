package com.orq.business.documents;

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
import io.minio.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.*;
import org.springframework.transaction.support.*;

@RestController
@RequestMapping("/api/v1/documents")
@Transactional
public class Documents {
    private static final String BUCKET="orq-private";
    private final JdbcTemplate db;
    private final MinioClient storage;
    Documents(JdbcTemplate db,@Value("${MINIO_ENDPOINT:http://minio:9000}") String url,
              @Value("${MINIO_ROOT_USER:}") String user,@Value("${MINIO_ROOT_PASSWORD:}") String password){
        this.db=db;
        storage=user.isBlank()||password.isBlank()?null:MinioClient.builder().endpoint(url).credentials(user,password).build();
    }
    private synchronized void ensureBucket() throws Exception{
        if(storage==null)throw new IOException();
        if(!storage.bucketExists(BucketExistsArgs.builder().bucket(BUCKET).build()))
            storage.makeBucket(MakeBucketArgs.builder().bucket(BUCKET).build());
    }
    static String validate(String name,byte[] data){
        if(name==null||name.isBlank()||name.length()>120||name.contains("..")||name.matches(".*[/\\\\:].*")
            ||name.chars().anyMatch(Character::isISOControl)||data.length<8||data.length>5242880)
            throw new ResponseStatusException(BAD_REQUEST);
        String lower=name.toLowerCase(Locale.ROOT);
        String magic=HexFormat.of().formatHex(data,0,8);
        if(lower.endsWith(".pdf")&&magic.startsWith("255044462d"))return "application/pdf";
        if(lower.endsWith(".png")&&magic.equals("89504e470d0a1a0a"))return "image/png";
        if((lower.endsWith(".jpeg")||lower.endsWith(".jpg"))&&magic.startsWith("ffd8ff"))return "image/jpeg";
        throw new ResponseStatusException(UNSUPPORTED_MEDIA_TYPE);
    }
    @GetMapping
    Object list(@AuthenticationPrincipal Actor a){
        return db.queryForList("""
           select d.id,d.name,d.mime,d.size_bytes,d.created_at,coalesce(c.name,s.name,p.name,v.kind||'-'||v.serial,'Général') linked
           from documents d left join customers c on c.tenant_id=d.tenant_id and c.id=d.customer_id
           left join suppliers s on s.tenant_id=d.tenant_id and s.id=d.supplier_id
           left join products p on p.tenant_id=d.tenant_id and p.id=d.product_id
           left join sales v on v.tenant_id=d.tenant_id and v.id=d.sale_id
           where d.tenant_id=? order by d.created_at desc
           """,a.tenant());
    }
    @PostMapping
    UUID upload(@AuthenticationPrincipal Actor a,@RequestParam MultipartFile file,
                @RequestParam(required=false) UUID customer,@RequestParam(required=false) UUID supplier,
                @RequestParam(required=false) UUID product,@RequestParam(required=false) UUID sale)throws IOException{
        a.require("COMMERCIAL","INVENTORY","ACCOUNTANT");
        var bytes=file.getBytes();
        String name=file.getOriginalFilename();
        String mime=validate(name,bytes);
        UUID id=UUID.randomUUID();
        String key=a.tenant()+"/"+id;
        db.update("""
           insert into documents(tenant_id,id,name,mime,size_bytes,actor,customer_id,supplier_id,product_id,sale_id)
           values(?,?,?,?,?,?,?,?,?,?)
           """,a.tenant(),id,name,mime,bytes.length,a.user(),customer,supplier,product,sale);
        db.update("insert into audit_logs(tenant_id,user_id,action) values(?,?,?)",a.tenant(),a.user(),"Document ajouté · "+id);
        try{
            ensureBucket();
            storage.putObject(PutObjectArgs.builder().bucket(BUCKET).object(key).contentType(mime)
                .stream(new ByteArrayInputStream(bytes),bytes.length,-1).build());
        }catch(Exception ex){throw new ResponseStatusException(SERVICE_UNAVAILABLE);}
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCompletion(int status){
                if(status==STATUS_ROLLED_BACK){
                    try{storage.removeObject(RemoveObjectArgs.builder().bucket(BUCKET).object(key).build());}
                    catch(Exception ex){org.slf4j.LoggerFactory.getLogger(Documents.class).warn("Orphan document {}",id);}
                }
            }
        });
        return id;
    }
    @GetMapping("/{id}")
    ResponseEntity<byte[]> download(@AuthenticationPrincipal Actor a,@PathVariable UUID id){
        return privateDownload(a.tenant(),id);
    }
    public ResponseEntity<byte[]> privateDownload(UUID tenant,UUID id){
        var doc=db.queryForList("select name,mime,size_bytes from documents where tenant_id=? and id=?",tenant,id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        try(var in=storage.getObject(GetObjectArgs.builder().bucket(BUCKET).object(tenant+"/"+id).build())){
            byte[] bytes=in.readNBytes(5242881);
            if(bytes.length!=(Integer)doc.get("size_bytes"))throw new IOException();
            return ResponseEntity.ok().contentType(MediaType.parseMediaType((String)doc.get("mime")))
                .header("Content-Disposition",ContentDisposition.attachment().filename((String)doc.get("name"),StandardCharsets.UTF_8).build().toString())
                .body(bytes);
        }catch(Exception ex){throw new ResponseStatusException(SERVICE_UNAVAILABLE);}
    }
}
