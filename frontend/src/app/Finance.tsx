import {FormEvent,useRef,useState} from "react"
import {useQuery,useQueryClient} from "@tanstack/react-query"
import {Plus,Download,X} from "lucide-react"
import {api,Actor,Row,message,date,day,money} from "./api"
import {useList,Field,Choice} from "./Operations"

const labels:Record<string,string>={account:"Nouveau compte",entry:"Nouvelle opération",bill:"Facture fournisseur",pay:"Régler la facture"}
type Summary={totals:Row;customers:Row[];categories:Row[];rows:Row[]}
export default function Finance({actor,page}:{actor:Actor;page:string}){
 const [modal,set]=useState(""),[busy,wait]=useState(false),[error,fail]=useState("")
 const [row,select]=useState<Row>({}),[key,identify]=useState("")
 const [start,from]=useState(day(-29)),[end,to]=useState(day()),[offset,step]=useState(0)
 const cache=useQueryClient(),dialog=useRef<HTMLDialogElement>(null)
 const can=actor.permissions.includes("expenses.manage")
 const accounts=useList(actor,"treasury/accounts")
 const bills=useList(actor,"purchases/bills",actor.features.includes("operations"))
 const orders=useList(actor,"purchases",modal==="bill"&&actor.features.includes("operations"))
 const query="?start="+start+"&end="+end
 const valid=start&&end&&start<=end
 const report=useQuery({queryKey:[actor.tenant,"cash",page,start,end,offset],queryFn:()=>api<Summary>((page==="treasury"?"treasury/flows":"reports/cash")+query+"&page="+offset),enabled:!!valid})
 const data=report.data
 const issue=[accounts,bills,orders,report].find(q=>q.isError)
 function close(){set("");dialog.current?.close()}
 function show(m:string,r:Row={}){
   select(r);set(m);identify(crypto.randomUUID());fail("");dialog.current?.showModal()
 }
 async function submit(e:FormEvent<HTMLFormElement>){
   e.preventDefault()
   if(busy||!confirm("Confirmer cet enregistrement financier ?"))return
   const body=Object.fromEntries(new FormData(e.currentTarget))
   const path={entry:"expenses",account:"treasury/accounts",bill:"purchases/bills",pay:"purchases/bills/"+row.id+"/payments"}[modal]!
   wait(true);fail("")
   try{await api(path,{...body,id:key});await cache.invalidateQueries();step(0);close()}
   catch(e){fail(message(e))}finally{wait(false)}
 }
 const purchaseChoices=Array.from(new Map(orders.data?.map(o=>[o.id,{id:o.id,name:"BC-"+o.serial+" · "+o.supplier}])).values())
 return <>
 <p>Suivi interne en MAD · Les montants de trésorerie reflètent les règlements enregistrés.</p>
 {issue&&<p role="alert">{message(issue.error)}</p>}
 {page==="treasury"&&<>
 <div className="grid2">
 <section className="panel"><h3>Soldes actuels</h3>
 {accounts.data?.map(a=><div className="line" key={a.id}><span>{a.name}</span><b>{money(a.balance)}</b></div>)}
 {can&&<div className="tools"><button onClick={()=>show("account")}>Nouveau compte</button><button className="primary" onClick={()=>show("entry")}><Plus/>Nouvelle opération</button></div>}
 </section>
 <section className="panel"><h3>Échéances en cours</h3>
 {data&&<><div className="line"><span>Créances clients</span><b>{money(data.totals.owed)}</b></div><div className="line"><span>Dettes fournisseurs</span><b>{money(data.totals.debt)}</b></div></>}
 </section></div>
 {actor.features.includes("operations")&&<section className="panel"><div className="heading"><h3>Factures fournisseurs</h3>{can&&<button className="secondary" onClick={()=>show("bill")}><Plus/>Facture fournisseur</button>}</div>
 {bills.data?.length===0&&<p>Aucune facture enregistrée.</p>}
 {bills.data?.map(r=><div className="record" key={r.id}><div><b>{r.name} · {r.reference}</b><small>BC-{r.serial} · Échéance {date(r.due)}</small></div>
 <div>{money(r.amount)}<small>Reste {money(r.remaining)}</small></div>
 {r.remaining==="0.00"?<span className="pill">Payée</span>:can&&<div className="tools"><button onClick={()=>show("pay",r)}>Régler</button></div>}</div>)}
 </section>}</>}
 <div className="filters"><input aria-label="Début" type="date" value={start} onChange={e=>{from(e.target.value);step(0)}}/>au<input aria-label="Fin" type="date" value={end} onChange={e=>{to(e.target.value);step(0)}}/>
 {data&&actor.features.includes("reports")&&["csv","pdf"].map(ext=><a className="secondary" key={ext} href={"/api/v1/reports/cash/"+ext+query} download><Download/>{ext.toUpperCase()}</a>)}</div>
 {!valid&&<p role="alert">Période invalide.</p>}
 {report.isLoading&&<p>Chargement…</p>}
 {data&&<>
 <div className="metrics">{[["Flux net","net"],["Entrées","incoming"],["Sorties","outgoing"]].map(([label,k])=><section className="panel" key={k}>{label}<strong>{money(data.totals[k])}</strong><small>Sur la période</small></section>)}</div>
 {page==="reports"&&<div className="grid2"><section className="panel"><h3>Sorties par catégorie</h3>
 {!data.categories.length&&<p>Aucune sortie.</p>}{data.categories.map(r=><div key={r.category}><div className="line"><span>{r.category}</span>{money(r.amount)}</div><progress className="w-full accent-[#6558f5]" max={100} value={r.share} aria-label={r.category}/></div>)}</section>
 <section className="panel"><h3>Meilleurs clients · CA HT</h3>{!data.customers.length&&<p>Aucune vente.</p>}{data.customers.map((r,i)=><div className="line" key={i}><span>{r.name}</span>{money(r.amount)}</div>)}</section></div>}
 <section className="panel"><h3>Journal de trésorerie</h3>{!data.rows.length&&<p>Aucun flux enregistré.</p>}
 {data.rows.map(r=><div className="record" key={r.id}><div><b>{r.label}</b><small>{date(r.booked)} · {r.category}</small></div><div>{money(r.amount)}<small>{r.name} · {r.method}</small></div></div>)}
 <div className="tools">{offset>0&&<button onClick={()=>step(offset-1)}>Précédent</button>}{data.rows.length===50&&<button onClick={()=>step(offset+1)}>Suivant</button>}</div></section></>}
 <dialog ref={dialog} onCancel={close}>
 <div className="heading"><h2>{labels[modal]}</h2><button className="icon" aria-label="Fermer" onClick={close}><X/></button></div>
 {modal&&<form key={key} onSubmit={submit}>
 {modal==="account"&&<><Field name="name" title="Nom"/><Field type="number" name="opening" title="Solde initial" min="-99999999999999.99" initial="0"/></>}
 {modal==="entry"&&<><label>Nature<select name="kind"><option>Dépense</option><option>Revenu</option></select></label>
 <Field name="label" title="Libellé"/><Field name="category" title="Catégorie"/><Field name="booked" title="Date" type="date" initial={day()} max={day()}/></>}
 {modal==="bill"&&<><Choice name="orderId" title="Commande" items={purchaseChoices} empty="Créez une commande dans Achats"/>
 <Field name="reference" title="Référence de facture"/><Field name="due" title="Échéance" type="date" initial={day(30)}/></>}
 {modal==="pay"&&<p>{row.name} · {row.reference} · {money(row.remaining)}</p>}
 {["entry","pay"].includes(modal)&&<><Choice name="account" title="Compte" items={accounts.data} initial={accounts.data?.[0]?.id}/><label>Mode<select name="method"><option>Virement</option><option>Carte</option><option>Espèces</option><option>Chèque</option></select></label></>}
 {modal!=="account"&&<Field name="amount" title="Montant TTC (MAD)" type="number" min=".01" initial={row.remaining} max={row.remaining}/>}
 {error&&<p role="alert">{error}</p>}
 <button className="primary" disabled={busy}>Enregistrer</button>
 </form>}</dialog>
 </>
}
