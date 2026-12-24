import {randomBytes} from 'node:crypto';
import {readFileSync,writeFileSync,existsSync} from 'node:fs';
const current=existsSync('.env');
const config=current?readFileSync('.env','utf8'):'';
let output=config;
for(const key of ["POSTGRES_PASSWORD","MINIO_ROOT_PASSWORD"]){
  const pattern=new RegExp("^"+key+"=\\r?$","m")
  if(!new RegExp("^"+key+"=","m").test(output)){
    if(output && !output.endsWith("\n"))output+="\n";
    output+=key+"=\n";
  }
  if(pattern.test(output))output=output.replace(pattern,key+"="+randomBytes(32).toString("hex"))
}
if(output!==config)writeFileSync(".env",output,{mode:0o600,flag:current?'w':'wx'})
