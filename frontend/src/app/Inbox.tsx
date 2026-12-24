import {useState} from "react"
import {Mail,MailOpen} from "lucide-react"
import {api,Row,message} from "./api"

export const roleLabels:Row={OWNER:"Propriétaire",ADMIN:"Administrateur",COMMERCIAL:"Commercial",ACCOUNTANT:"Comptable",INVENTORY:"Responsable des stocks",VIEWER:"Lecture"}
export function Inbox({items,reload,refresh}:{items:Row[];reload:()=>Promise<void>;refresh:()=>Promise<unknown>}){
 const [error,fail]=useState(""),[busy,wait]=useState(false)
 async function respond(item:Row,action:"accept"|"decline"){
   if(!confirm(action==="accept"?"Rejoindre "+item.name+" et ouvrir cet espace ?":"Refuser cette invitation ?"))return
   fail("");wait(true)
   try{
     await api("users/inbox/"+item.id+"/"+action,{})
     if(action==="accept"){history.replaceState(null,"","/app/dashboard");await reload()}
     else await refresh()
   }catch(e){fail(message(e));await refresh()}finally{wait(false)}
 }
 return <section className="panel">
 <h3>Invitations reçues</h3>
 {error&&<p role="alert">{error}</p>}
 {!items.length&&<p>Aucune invitation pour cette adresse.</p>}
 {items.map(item=><article className="line" key={item.id}>
 {item.status==="En attente"?<Mail/>:<MailOpen/>}
 <span><b>{item.name}</b> vous invite à rejoindre son espace ORQ Business.
 <small>{roleLabels[item.role]} · Reçue le {new Date(item.created_at).toLocaleString("fr-FR")}</small>
 {item.status==="En attente"&&<small>Valable jusqu’au {new Date(item.expires).toLocaleString("fr-FR")}</small>}</span>
 {item.status==="En attente"?<div className="tools">
 <button disabled={busy} onClick={()=>respond(item,"decline")}>Refuser</button>
 <button className="primary" disabled={busy} onClick={()=>respond(item,"accept")}>Accepter</button>
 </div>:<span className="pill">{item.status}</span>}
 </article>)}
 </section>
}
