import {spawn,execFileSync} from "node:child_process"
import {pipeline} from "node:stream/promises"
import {randomUUID} from "node:crypto"
import {once} from "node:events"
import {randomBytes} from "node:crypto"

// Temporary independent server. No host port and no persistent volume.
const name="orq-restore-"+randomUUID()
const args=["compose","exec","-T","postgres"]
const docker=(...cmd)=>execFileSync("docker",cmd,{encoding:"utf8",timeout:60000}).trim()
const sql="select (select count(*) from organizations),(select count(*) from users),(select coalesce(sum(total),0) from sales),(select count(*) from flyway_schema_history where success)"
const source=docker(...args,"sh","-c",'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -At -c "$1"',"check",sql)
let created=false
try{
 const password=randomBytes(32).toString("hex")
 execFileSync("docker",["run","--rm","-d","--name",name,"--network","none","--tmpfs","/var/lib/postgresql/data:rw,size=256m","-e","POSTGRES_PASSWORD","postgres:17-alpine"],{env:{...process.env,POSTGRES_PASSWORD:password}})
 created=true
 for(let i=0;i<60;i++){
   try{docker("exec",name,"pg_isready","-h","127.0.0.1","-U","postgres");break}
   catch{await new Promise(resolve=>setTimeout(resolve,1000))}
 }
 const dump=spawn("docker",[...args,"sh","-c",'pg_dump -U "$POSTGRES_USER" -Fc "$POSTGRES_DB"'],{stdio:["ignore","pipe","inherit"]})
 const restore=spawn("docker",["exec","-i",name,"pg_restore","--no-owner","--no-acl","--exit-on-error","-U","postgres","-d","postgres"],{stdio:["pipe","inherit","inherit"]})
 const [a,b]=await Promise.all([once(dump,"close"),once(restore,"close"),pipeline(dump.stdout,restore.stdin)])
 if(a[0]||b[0])throw new Error("Échec de la sauvegarde ou de la restauration")
 const result=docker("exec",name,"psql","-U","postgres","-At","-c",sql)
 if(source!==result)throw new Error("Contrôle de cohérence en échec. Vérifier les écritures simultanées.")
 console.log("Restauration vérifiée : organisations, utilisateurs, totaux commerciaux et migrations.")
}finally{
 if(created)docker("stop","-t","3",name)
}
