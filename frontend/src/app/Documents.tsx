import {FormEvent,useState} from "react"
import {Download,Upload} from "lucide-react"
import {useQueryClient} from "@tanstack/react-query"
import {api,Actor,date,message} from "./api"
import {Choice,useList} from "./Operations"

const links:Record<string,string>={customers:"Client",suppliers:"Fournisseur",products:"Article",quotes:"Devis",invoices:"Facture"}
export default function Documents({actor}:{actor:Actor}){
 const [type,select]=useState(""),[error,fail]=useState(""),[busy,wait]=useState(false)
 const docs=useList(actor,"documents")
 const targets=useList(actor,type,!!type)
 const cache=useQueryClient()
 async function upload(e:FormEvent<HTMLFormElement>){
   e.preventDefault()
   const form=e.currentTarget
   const data=new FormData(form)
   const file=data.get("file") as File
   if(file.size>5242880){fail("Taille maximale de 5 Mo.");return}
   fail("");wait(true)
   try{
     await api("documents",data)
     await cache.invalidateQueries({queryKey:[actor.tenant,"documents"]})
     form.reset();select("")
   }catch(err){fail(message(err))}finally{wait(false)}
 }
 return <>
 {actor.role!=="VIEWER"&&<section className="panel">
 <h3>Ajouter une pièce</h3>
 <form onSubmit={upload} className="upload">
 <label>PDF, PNG ou JPEG · 5 Mo maximum<input name="file" required type="file" accept=".pdf,.png,.jpg,.jpeg"/></label>
 <label>Rattachement<select value={type} onChange={e=>select(e.target.value)}><option value="">Général</option>{Object.entries(links).map(([key,value])=><option key={key} value={key}>{value}</option>)}</select></label>
 {type&&<Choice key={type} title={links[type]} name={["invoices","quotes"].includes(type)?"sale":type.slice(0,-1)} items={targets.data?.map(r=>({id:r.id,name:r.name||r.kind+"-"+r.serial+" · "+r.customer_name}))}/>}
 <button className="primary" disabled={busy}><Upload/>{busy?"Transfert…":"Importer"}</button>
 </form>{error&&<p role="alert">{error}</p>}
 </section>}
 <section className="panel"><h3>Documents privés</h3>
 {docs.isLoading&&<p>Chargement…</p>}{(docs.error||targets.error)&&<p role="alert">{message(docs.error||targets.error)}</p>}
 {!docs.data?.length&&docs.isSuccess&&<p>Aucune pièce enregistrée.</p>}
 {docs.data?.map(d=><div className="record" key={d.id}><div><b>{d.name}</b><small>{d.linked} · {date(d.created_at)}</small></div><div>{Math.ceil(Number(d.size_bytes)/1024)} Ko</div>
 <div className="tools"><a href={"/api/v1/documents/"+d.id} download><Download/>Télécharger</a></div></div>)}
 </section>
 </>
}
