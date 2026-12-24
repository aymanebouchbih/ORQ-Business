import {FormEvent,useState,useRef} from "react"
import {useQuery,useQueryClient} from "@tanstack/react-query"
import {Plus,X,TriangleAlert,ArrowRightLeft,Warehouse} from "lucide-react"
import {Actor,api,date,day,message,money,Row} from "./api"

const titles:Record<string,string>={leads:"Nouveau prospect",history:"Suivi du prospect",suppliers:"Nouveau fournisseur",edit:"Modifier le fournisseur",warehouses:"Nouveau dépôt",move:"Mouvement de stock",purchases:"Nouvelle commande",receive:"Réception"}
const stages=["Nouveau","Qualifié","Proposition","Converti","Perdu"]
const qty=(n:string)=>n.replace(/\.?0{1,3}$/,"").replace(".",",")||"0"
export function useList(actor:Actor,path:string,enabled=true){
 return useQuery({queryKey:[actor.tenant,path],queryFn:()=>api<Row[]>(path),enabled})
}
export function Field({name,title,initial="",type="text",optional=false,max,min,step}:{name:string;title:string;initial?:string;type?:string;optional?:boolean;max?:string;min?:string;step?:string}){
 return <label>{title}<input required={!optional} type={type} name={name} defaultValue={initial} maxLength={type==="text"?120:undefined} min={min??(type==="number"?"0":undefined)} max={max} step={step??(type==="number"?".01":undefined)}/></label>
}
export function Choice({name,title,items,initial,empty="Sélectionner"}:{name:string;title:string;items?:Row[];initial?:string;empty?:string}){
 return <label>{title}<select required name={name} defaultValue={initial||""}><option value="">{items?.length?"Sélectionner":empty}</option>{items?.map(r=><option key={r.id} value={r.id}>{r.name}{r.sku?" · "+r.sku:""}</option>)}</select></label>
}
export default function Operations({actor,page}:{actor:Actor;page:string}){
 const [modal,set]=useState(""),[row,select]=useState<Row>({}),[kind,change]=useState("Entrée")
 const [key,identify]=useState(""),[error,fail]=useState(""),[busy,wait]=useState(false)
 const [offset,step]=useState(0),[lines,line]=useState([0]),[filter,search]=useState("")
 const dialog=useRef<HTMLDialogElement>(null)

 const can=page==="leads"?actor.permissions.includes(modal==="history"?"customers.update":"customers.create"):actor.permissions.includes("inventory.manage")
 const stock=page==="inventory",purchase=page==="purchases"
 const cache=useQueryClient()
 const main=useList(actor,page)
 const depots=useList(actor,"warehouses",stock||purchase)
 const products=useList(actor,"inventory/products",stock||purchase)
 const suppliers=useList(actor,"suppliers",purchase)
 const moves=useList(actor,"inventory/movements?page="+offset,stock)
 const events=useList(actor,"leads/"+row.id,modal==="history")
 const issue=[main,depots,products,suppliers,moves,events].find(q=>q.isError)
 const data=(main.data||[]).filter(r=>[r.name,r.sku,r.warehouse,r.supplier,r.email,r.serial].join(" ").toLowerCase().includes(filter.toLowerCase()))
 function show(m:string,r:Row={}){
   fail("");select(r);set(m);identify(crypto.randomUUID());change("Entrée");line([0]);dialog.current?.showModal()
 }
 function close(){set("");dialog.current?.close()}
 async function submit(e:FormEvent<HTMLFormElement>){
   e.preventDefault()
   if(busy)return
   const form=new FormData(e.currentTarget)
   const body:Record<string,unknown>=Object.fromEntries(form)
   let path=modal
   if(modal==="history"){
     path="leads/"+row.id
     if(body.stage==="Converti"&&!confirm("Créer le client et clôturer ce prospect ?"))return
   }
   if(modal==="edit")path="suppliers/"+row.id
   if(modal==="move"){path="inventory/movements";body.id=key}
   if(modal==="receive"){path="purchases/items/"+row.item+"/receive";body.id=key}
   if(modal==="purchases"){
     body.id=key
     body.items=form.getAll("product").map((product,i)=>({product,quantity:form.getAll("quantity")[i],cost:form.getAll("cost")[i]}))
   }
   if(body.followUp==="")body.followUp=null
   if(["receive","move","purchases"].includes(modal)&&!confirm("Confirmer cette opération ?"))return
   fail("");wait(true)
   try{
     await api(path,body,modal==="edit"?"PUT":"POST")
     await cache.invalidateQueries()
     search("");step(0);close()
   }catch(err){fail(message(err))}finally{wait(false)}
 }
 const product=<Choice name="product" title="Produit" items={products.data} empty="Ajoutez un produit au catalogue" initial={row.product_id}/>
 const warehouse=<Choice name="warehouse" title="Dépôt" items={depots.data} initial={row.warehouse_id} empty="Créez un dépôt dans Stocks"/>
 const follow=<><Field name="nextAction" title="Prochaine action" optional initial={row.next_action||""}/><Field name="followUp" title="Date de suivi" optional type="date" initial={row.follow_up||""}/></>
 return <>
 <div className="tools ops"><input aria-label="Filtrer" placeholder="Filtrer la liste…" value={filter} onChange={e=>search(e.target.value)}/>
 {can&&stock&&<button onClick={()=>show("warehouses")}><Warehouse/>Nouveau dépôt</button>}
 {can&&<button className="primary" onClick={()=>show(stock?"move":page)}><Plus/>{titles[stock?"move":page]}</button>}</div>
 {issue&&<p role="alert">{message(issue.error)}</p>}
 {main.isLoading&&<p>Chargement…</p>}
 {page==="leads"?<div className="kanban">{stages.map(stage=><section key={stage}><h3>{stage}<small>{data.filter(r=>r.stage===stage).length}</small></h3>
 {data.filter(r=>r.stage===stage).map(r=><button className="panel" key={r.id} onClick={()=>show("history",r)}><b>{r.name}</b><span>{money(r.estimate)}</span><small>{r.next_action} {r.follow_up&&date(r.follow_up)}</small><small>{r.manager}</small></button>)}</section>)}</div>:
 <section className="panel">
 {stock&&<><h3>Disponibilités <small>{depots.data?.length||0} dépôt(s)</small></h3><p>{depots.data?.map(w=>w.name).join(" · ")||"Créez un dépôt puis enregistrez une entrée ou une réception."}</p></>}
 {main.isSuccess&&!data.length&&<p>Aucun résultat.</p>}
 {data.map(r=><div className="record" key={r.item||r.id||r.product_id+r.warehouse_id}>
 <div><b>{r.name}</b><small>{stock?r.sku+" · "+r.warehouse:purchase?"BC-"+r.serial+" · "+r.supplier:r.email}</small></div>
 {stock?<><div><b>{qty(r.quantity)} unité(s)</b><small>Seuil · {qty(r.threshold)}</small></div>
 {r.low&&<span className="pill"><TriangleAlert className="inline"/> Stock bas</span>}
 <div>{r.valuation?money(r.valuation):"—"}<small>Dernier coût reçu</small></div>
 {can&&<div className="tools"><button onClick={()=>show("move",r)}><ArrowRightLeft/>Mouvement</button></div>}</>:
 purchase?<><div>{qty(r.received)} / {qty(r.quantity)} · {r.warehouse}<small>Prévu le {date(r.expected)}</small></div>
 <div>{money(r.total)}<small>Total HT commandé</small></div><span className="pill">{r.status}</span>
 {can&&r.status!=="Reçue"&&<div className="tools"><button onClick={()=>show("receive",r)}>Réceptionner</button></div>}</>:
 <><div>{r.phone}<small>{r.address}</small></div>{can&&<div className="tools"><button onClick={()=>show("edit",r)}>Modifier</button></div>}</>}
 </div>)}
 </section>}
 {stock&&<section className="panel"><h3>Journal des mouvements</h3>{!moves.data?.length&&<p>Aucun mouvement.</p>}
 {moves.data?.map(m=><div className="record" key={m.id}><div><b>{m.name} · {m.kind}</b><small>{m.warehouse}{m.destination?" → "+m.destination:""} · {m.reason}</small></div><div>{qty(m.delta)}<small>{date(m.created_at)} · {m.email}</small></div></div>)}
 <div className="tools">{offset>0&&<button onClick={()=>step(offset-1)}>Précédent</button>}{moves.data?.length===50&&<button onClick={()=>step(offset+1)}>Suivant</button>}</div></section>}
 <dialog ref={dialog} onCancel={close}>
 <div className="heading"><h2>{titles[modal]}</h2><button className="icon" onClick={close} aria-label="Fermer"><X/></button></div>
 {modal&&<form key={key} onSubmit={submit}>
 {["warehouses","leads","suppliers","edit"].includes(modal)&&<Field name="name" title="Nom" initial={row.name}/>}
 {["leads","suppliers","edit"].includes(modal)&&<Field name="email" title="Adresse e-mail" type="email" optional initial={row.email||""}/>}
 {["suppliers","edit"].includes(modal)&&<><Field name="phone" title="Téléphone" optional initial={row.phone||""}/><Field name="address" title="Adresse" optional initial={row.address||""}/></>}
 {modal==="leads"&&<><Field name="estimate" title="Montant estimé (MAD)" type="number"/>{follow}</>}
 {modal==="history"&&<><b>{row.name} · {money(row.estimate)}</b><p>{row.email}</p>
 {events.data?.map(r=><div key={r.id}>{r.note}<small>{date(r.created_at)} · {r.email}</small></div>)}
 {can&&row.stage!=="Converti"&&<><label>Étape<select name="stage" defaultValue={row.stage}>{stages.filter(s=>s!=="Converti"||actor.permissions.includes("customers.create")).map(s=><option key={s}>{s}</option>)}</select></label>
 <Field name="note" title="Interaction"/>{follow}</>}</>}
 {modal==="move"&&<><label>Opération<select name="kind" value={kind} onChange={e=>change(e.target.value)}>{["Entrée","Sortie","Transfert","Inventaire","Seuil"].map(s=><option key={s}>{s}</option>)}</select></label>
 {product}{warehouse}{kind==="Transfert"&&<Choice name="destination" title="Destination" items={depots.data}/>}
 <Field name="quantity" type="number" title={kind==="Inventaire"?"Quantité comptée":kind==="Seuil"?"Seuil d’alerte":"Quantité"} min={["Inventaire","Seuil"].includes(kind)?"0":".001"} step=".001"/>
 <Field name="reason" title="Motif"/></>}
 {modal==="purchases"&&<><Choice name="supplier" title="Fournisseur" items={suppliers.data} empty="Ajoutez un fournisseur"/>{warehouse}
 <Field name="expected" title="Livraison prévue" type="date" initial={day(7)}/>
 {lines.map(n=><fieldset key={n}>{product}<div className="tools"><Field name="quantity" title="Quantité" type="number" min=".001" step=".001"/><Field name="cost" title="Coût unitaire HT" type="number"/></div>
 {n!==0&&<button className="link" type="button" onClick={()=>line(lines.filter(x=>x!==n))}>Retirer</button>}</fieldset>)}
 {lines.length<50&&<button className="link" type="button" onClick={()=>line([...lines,Math.max(...lines)+1])}>Ajouter un produit</button>}</>}
 {modal==="receive"&&<><p>BC-{row.serial} · {row.name} → {row.warehouse}</p>
 <Field name="quantity" title="Quantité reçue" type="number" min=".001" step=".001" max={row.remaining} initial={row.remaining}/></>}
 {can&&row.stage!=="Converti"&&<button className="primary" disabled={busy}>{busy?"En cours…":"Enregistrer"}</button>}
 {error&&<p role="alert">{error}</p>}
 </form>}</dialog>
 </>
}
