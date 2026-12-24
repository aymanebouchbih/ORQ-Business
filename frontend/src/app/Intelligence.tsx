import {FormEvent,useState} from "react"
import {useQueryClient} from "@tanstack/react-query"
import {Bell,ArrowRight} from "lucide-react"
import {api,Actor,message,date} from "./api"
import {useList} from "./Operations"

type Answer={source:string;result:{title:string;value:string}}
const subjects:Record<string,string>={sales:"Ventes de la veille",payments:"Encaissements de la veille",late:"Factures en retard",due:"Échéances à trois jours",quotes:"Devis proches de l’expiration",stock:"Alertes de stock"}
const questions=["Quel est mon chiffre d’affaires ce mois-ci ?","Quelles factures sont impayées ?","Quels produits sont en rupture ?","Quels décaissements cette semaine ?"]
export default function Intelligence({actor,page}:{actor:Actor;page:string}){
 const [question,change]=useState(""),[answer,reply]=useState<Answer>(),[busy,wait]=useState(false),[error,fail]=useState("")
 const admin=["OWNER","ADMIN"].includes(actor.role),config=admin&&page==="automations"
 const rules=useList(actor,"automations",config)
 const history=useList(actor,"automations/history",config)
 const feed=useList(actor,"notifications")
 const issue=[feed,rules,history].find(r=>r.isError)
 const cache=useQueryClient()
 async function submit(path:string,data:object){
   if(busy)return
   fail("");wait(true)
   try{
     if(path==="copilot"){reply(undefined);reply(await api<Answer>(path,data))}
     else {await api(path,data);await cache.invalidateQueries()}
   }catch(e){fail(message(e))}finally{wait(false)}
 }
 function configure(e:FormEvent<HTMLFormElement>,topic:string){
   e.preventDefault()
   const form=new FormData(e.currentTarget)
   submit("automations",{topic,enabled:form.has("enabled"),hour:Number(form.get("hour"))})
 }
 return <>
 {error&&<p role="alert">{error}</p>}{issue&&<p role="alert">{message(issue.error)}</p>}
 {page==="copilot"&&<section className="panel">
 <h3>Analyse déterministe <small>Sans modèle génératif</small></h3>
 <p>Ventes et décaissements du mois, de la semaine ou du jour. Les impayés et les stocks reflètent la situation actuelle.</p>
 <div className="tools">{questions.map(q=><button key={q} disabled={busy} onClick={()=>{change(q);submit("copilot",{text:q})}}>{q}</button>)}</div>
 <form className="upload" onSubmit={e=>{e.preventDefault();submit("copilot",{text:question})}}>
 <label>Votre question<input required maxLength={300} value={question} onChange={e=>change(e.target.value)} placeholder="Mes ventes cette semaine"/></label>
 <button className="primary" disabled={busy}>Analyser <ArrowRight/></button></form>
 {answer&&<div role="status" className="mt-6"><h3>{answer.result.title}</h3><div className="whitespace-pre-line">{answer.result.value}</div><small>{answer.source}</small></div>}
 </section>}
 {config&&<section className="panel"><h3>Alertes quotidiennes</h3>
 <p>Heure de Casablanca. Une vérification par jour et par règle. Les notifications restent dans cet espace.</p>
 {rules.isSuccess&&Object.entries(subjects).map(([key,title])=>{
   const r=rules.data.find(x=>x.topic===key)
   return <form key={key+String(r?.enabled)+r?.hour} className="line rule" onSubmit={e=>configure(e,key)}>
    <label><input type="checkbox" name="enabled" defaultChecked={!!r?.enabled}/>{title}</label>
    <label>Heure<input name="hour" type="number" min={0} max={23} required defaultValue={r?.hour??9}/></label>
    <button disabled={busy} className="secondary">Enregistrer</button>
   </form>
 })}
 <button className="primary" disabled={busy||!rules.data?.some(r=>r.enabled)} onClick={()=>submit("automations/run",{})}>Vérifier maintenant</button>
 </section>}
 <section className="panel"><h3>Notifications <Bell/></h3>
 {feed.isLoading&&<p>Chargement…</p>}{feed.data?.length===0&&<p>Aucune notification.</p>}
 {feed.data?.map(r=><div key={r.id} className="line"><span className="whitespace-pre-line">{r.message}</span><small>{date(r.created_at)}</small></div>)}
 </section>
 {config&&<section className="panel"><h3>Journal des exécutions</h3>{history.data?.length===0&&<p>Aucune exécution.</p>}
 {history.data?.map(r=><div className="line" key={r.id}><span>{subjects[r.topic]}<small>{date(r.created_at)}</small></span>{r.message}<b>{r.status}</b></div>)}</section>}
 </>
}
