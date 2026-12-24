import {FormEvent,useState} from "react"
import {api,Row,message,date} from "./api"
import {useQuery,useQueryClient} from "@tanstack/react-query"
import {Field} from "./Operations"

export default function Support({staff=false}:{staff?:boolean}){
 const base=staff?"admin/support":"support/tickets"
 const [selected,set]=useState(""),[busy,wait]=useState(false),[error,fail]=useState("")
 const cache=useQueryClient()
 const list=useQuery({queryKey:[base],queryFn:()=>api<Row[]>(base)})
 const thread=useQuery({queryKey:[base,selected],queryFn:()=>api<Row[]>(base+"/"+selected),enabled:!!selected})
 const docs=useQuery({queryKey:["attachments"],queryFn:()=>api<Row[]>("documents"),enabled:!staff})
 const current=list.data?.find(t=>t.id===selected)
 async function submit(e:FormEvent<HTMLFormElement>){
   e.preventDefault();wait(true);fail("")
   const form=e.currentTarget
   const data=Object.fromEntries(new FormData(form))
   try{
     const id=await api<string>(base+(selected?"/"+selected:""),{...data,document:data.document||null})
     form.reset()
     if(id)set(id)
     await cache.invalidateQueries({queryKey:[base]})
   }catch(e){fail(message(e))}finally{wait(false)}
 }
 return <div className="grid2">
 <section className="panel"><div className="heading"><h3>Tickets</h3>{!staff&&<button className="link" onClick={()=>set("")}>Nouveau ticket</button>}</div>
 {list.isLoading&&<p>Chargement…</p>}{list.data?.length===0&&<p>Aucun ticket.</p>}
 {list.data?.map(t=><button key={t.id} className="line" onClick={()=>set(t.id)}><span>{t.subject}<small>{t.name} · {t.category} · {t.priority}</small></span><span className="pill">{t.status}</span></button>)}</section>
 <section className="panel"><h3>{current?.subject||(staff?"Sélectionnez un ticket":"Créer un ticket")}</h3>
 {selected&&thread.data?.map(r=><div className="mb-5" key={r.id}><small>{r.staff?"ORQ SOLUTIONS":"Entreprise"} · {date(r.created_at)}</small><p className="whitespace-pre-line">{r.body}</p>
 {r.filename&&(staff?<a href={"/api/v1/admin/support/"+selected+"/"+r.id+"/file"} download>{r.filename}</a>:<small>{r.filename}</small>)}</div>)}
 {(!staff||selected)&&(staff||current?.status!=="Fermé")&&<form key={selected} onSubmit={submit}>
 {!selected&&<><Field name="subject" title="Objet"/><label>Catégorie<select name="category"><option>Utilisation</option><option>Abonnement</option><option>Incident</option></select></label>
 <label>Priorité<select name="priority"><option>Normale</option><option>Haute</option><option>Urgente</option></select></label></>}
 <label>{selected?"Réponse":"Description"}<textarea name="body" required rows={4} maxLength={4000}/></label>
 {staff?<label>Statut<select name="status" defaultValue={current?.status||"En cours"}>{["Nouveau","En cours","En attente","Résolu","Fermé"].map(s=><option key={s}>{s}</option>)}</select></label>:
 <label>Partager une pièce avec le support<select name="document"><option value="">Aucune pièce</option>{docs.data?.map(d=><option value={d.id} key={d.id}>{d.name} · {d.linked}</option>)}</select><small>Ajoutez d’abord le fichier dans Documents. Seule la pièce choisie sera partagée avec ORQ SOLUTIONS.</small></label>}
 <button className="primary" disabled={busy}>{selected?"Envoyer la réponse":"Créer le ticket"}</button></form>}
 {(error||thread.error||list.error)&&<p role="alert">{error||message(thread.error||list.error)}</p>}</section></div>
}
