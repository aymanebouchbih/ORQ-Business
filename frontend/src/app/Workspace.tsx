import {useEffect,useState,FormEvent,useRef} from "react"
import {useQuery,useQueryClient} from "@tanstack/react-query"
import {LayoutDashboard,Users,Package,FileText,ReceiptText,Wallet,Settings,Search,Plus,X,LogOut,PanelLeft,Moon,Sun,ArrowUpRight,Clock3,ChevronRight,Download,Building2,Menu,ChartNoAxesCombined,Banknote,CalendarDays} from "lucide-react"
import {api,date,day,Me,message,money,Row,Report} from "./api"
import Documents from "./Documents"
import {FolderClosed} from "lucide-react"
import Finance from "./Finance"
import {Landmark,ChartColumn} from "lucide-react"
import Operations from "./Operations"
import {Boxes,Truck,Store,ContactRound} from "lucide-react"
import {Brand} from "./App"
import Editor from "./Editor"

const nav=[
 ["home","Tableau de bord",LayoutDashboard],["activity","Activités",Clock3],["customers","Clients",Users],["products","Catalogue",Package],["quotes","Devis",FileText],["invoices","Factures",ReceiptText],["payments","Paiements",Wallet],["leads","Prospects",ContactRound],["inventory","Stocks",Boxes],["suppliers","Fournisseurs",Store],["purchases","Achats",Truck],["treasury","Trésorerie",Landmark],["reports","Rapports",ChartColumn],["documents","Documents",FolderClosed],["settings","Paramètres",Settings]
] as const
const add:Record<string,string>={customers:"Nouveau client",products:"Nouvel article",quotes:"Nouveau devis",invoices:"Nouvelle facture",payments:"Encaisser",home:"Nouveau devis"}
const empty:Row[]=[]
type Props={me:Me;reload:()=>Promise<void>;logout:()=>void;invite:string;dismiss:()=>void}
export default function Workspace({me,reload,logout,invite,dismiss}:Props){
 const [page,go]=useState("home"),[modal,open]=useState(invite?"join":""),[edit,setEdit]=useState<Row>({})
 const [mini,collapse]=useState(false),[mobile,menu]=useState(false),[dark,theme]=useState(false)
 const [start,from]=useState(day(-29)),[end,to]=useState(day()),[search,find]=useState("")
 const [fail,error]=useState(""),[busy,wait]=useState(false),[archived,archive]=useState(false)
 const [offset,step]=useState(0)
 const dialog=useRef<HTMLDialogElement>(null)
 const client=useQueryClient()
 const {actor,organizations}=me
 const admin=["OWNER","ADMIN"].includes(actor.role)
 const commercial=admin||actor.role==="COMMERCIAL"
 const sell=commercial||actor.role==="ACCOUNTANT"
 const write=page==="customers"?commercial:page==="products"?commercial||actor.role==="INVENTORY":sell
 const org=organizations.find(o=>o.id===actor.tenant)!
 const reports=useQuery({queryKey:[actor.tenant,start,end],queryFn:()=>api<Report>("reports?start="+start+"&end="+end),enabled:!!start&&!!end&&start<=end})
 function useRows(path:string,enabled=true){
   return useQuery({queryKey:[actor.tenant,path],queryFn:()=>api<Row[]>(path),enabled})
 }
 const directory=page==="customers"||page==="products"
 const path=directory?page+"?q="+encodeURIComponent(search)+"&page="+offset+"&archived="+archived:page
 const rows=useRows(path,!!add[page]&&page!=="home")
 const customers=useRows("customers",["quotes","invoices","search"].includes(modal))
 const products=useRows("products",["quotes","invoices","search"].includes(modal))
 const invoices=useRows("invoices",page==="home"||modal==="payments"||modal==="search")
 const team=useRows("organizations/team",admin&&page==="settings")
 const sessions=useRows("users/sessions",page==="settings")
 const report=reports.data
 const data=rows.data||empty
 function close(){open("");error("");setEdit({});if(invite)dismiss()}
 function show(kind:string,row:Row={}){setEdit(row);error("");open(kind);menu(false)}
 function visit(next:string){go(next);menu(false);close();find("");step(0);archive(false)}
 useEffect(()=>{
  const key=(e:KeyboardEvent)=>{if((e.ctrlKey||e.metaKey)&&e.key.toLowerCase()==="k"){e.preventDefault();show("search")}}
  window.addEventListener("keydown",key)
  return ()=>window.removeEventListener("keydown",key)
 },[])
 useEffect(()=>{if(modal)dialog.current?.showModal();else dialog.current?.close()},[modal])
 async function run(action:()=>Promise<unknown>,next?:string){
  if(busy)return
  error("");wait(true)
  try{await action();await client.invalidateQueries();if(next)visit(next);else close()}
  catch(e){error(message(e))}finally{wait(false)}
 }
 function submit(e:FormEvent<HTMLFormElement>){
   e.preventDefault()
   const form=new FormData(e.currentTarget),body=Object.fromEntries(form)
   run(async()=>{
     if(modal==="join"){await api("organizations/join",{code:invite});dismiss();await reload()}
     else if(modal==="organization"||modal==="rename"){
       await api("organizations"+(modal==="rename"?"/current":""),body,modal==="rename"?"PUT":"POST");await reload()
     }else if(modal==="invite")await api("organizations/invite",body)
     else if(modal==="payments")await api("payments",{...body,id:edit.key})
     else if(modal==="quotes"||modal==="invoices"){
       await api(modal,{customer:body.customer,due:body.due,terms:body.terms,items:form.getAll("product").map((product,i)=>({product,quantity:form.getAll("quantity")[i],discount:form.getAll("discount")[i]}))})
     }else await api(modal+(edit.id?"/"+edit.id:""),body,edit.id?"PUT":"POST")
   },modal==="payments"&&page==="invoices"?"invoices":add[modal]?modal:undefined)
 }
 function transition(r:Row,action:string){
   if(confirm("Confirmer le changement de statut du devis DEV-"+r.serial+" ?"))
    run(()=>api("quotes/"+r.id+"/"+action,{}),action==="convert"?"invoices":undefined)
 }
 function actions(r:Row){
   if(directory)return write?<><button onClick={()=>show(page,r)}>Modifier</button>
    <button onClick={()=>confirm(archived?"Restaurer cet élément ?":"Archiver cet élément ?")&&run(()=>api(page+"/"+r.id+"/archive?value="+!archived,{}))}>{archived?"Restaurer":"Archiver"}</button></>:null
   if(page==="payments")return null
   return <><a href={"/api/v1/"+page+"/"+r.id+"/pdf"} target="_blank" rel="noreferrer"><Download/> PDF</a>
   {sell&&page==="invoices"&&r.status!=="Payée"&&<button onClick={()=>show("payments",{...r,key:crypto.randomUUID()})}>Encaisser</button>}
   {sell&&r.status==="Brouillon"&&<button onClick={()=>transition(r,"send")}>Marquer envoyé</button>}
   {sell&&r.status==="Envoyé"&&<><button onClick={()=>transition(r,"accept")}>Accepter</button><button onClick={()=>transition(r,"reject")}>Refuser</button></>}
   {sell&&r.status==="Accepté"&&<button onClick={()=>transition(r,"convert")}>Convertir en facture</button>}</>
 }
 const pending=page==="home"||page==="activity"?reports:page==="settings"?sessions:rows
 const problem=fail||[pending,team,customers,products,invoices].filter(q=>q.isError&&q.fetchStatus==="idle").map(q=>message(q.error))[0]
 const title=nav.find(n=>n[0]===page)?.[1]
 const bills=invoices.data||empty
 const activity=<section className="panel"><h3>Activités récentes</h3>{!report?.activities.length&&<p>Aucune activité.</p>}{report?.activities.slice(0,page==="home"?5:20).map((r,i)=><div key={i} className="line"><Clock3/><span>{r.action}</span><small>{date(r.created_at)}</small></div>)}</section>
 return <div data-tenant={actor.tenant} className={"shell "+(mini?"mini ":"")+(dark?"dark ":"")+(mobile?"opened":"")}>
 {mobile&&<button aria-label="Fermer le menu" className="shade" onClick={()=>menu(false)}/>}
 <aside>
  <Brand/>
  <label className="org"><Building2/><select aria-label="Entreprise active" value={org.id} onChange={e=>run(async()=>{await api("organizations/"+e.target.value+"/select",{});await reload()})}>{organizations.map(o=><option key={o.id} value={o.id}>{o.name}</option>)}</select></label>
  <nav>{nav.map(([key,label,Icon],i)=><div key={key}>{[0,2,8,11,14].includes(i)&&<small>{i===0?"Général":i===2?"Commercial":i===8?"Opérations":i===11?"Finance":"Administration"}</small>}<button title={label} className={page===key?"active":""} onClick={()=>visit(key)}><Icon/><span>{label}</span></button></div>)}</nav>
  <button className="profile" title="Mon compte" onClick={()=>visit("settings")}><b>{actor.email[0].toUpperCase()}</b><span>{actor.email}<small>{actor.role}</small></span></button>
 </aside>
 <div className="content">
 <header>
 <button className="icon desktop" aria-label="Réduire le menu" onClick={()=>collapse(!mini)}><PanelLeft/></button>
 <button className="icon mobile" aria-label="Menu" onClick={()=>menu(true)}><Menu/></button>
 <button className="finder" aria-label="Rechercher" onClick={()=>show("search")}><Search/><span>Rechercher…</span><kbd>Ctrl K</kbd></button>
 <button className="icon" aria-label="Changer de thème" onClick={()=>theme(!dark)}>{dark?<Sun/>:<Moon/>}</button>
 <button className="icon" aria-label="Déconnexion" onClick={()=>run(async()=>{await api("auth/logout",{});logout()})}><LogOut/></button>
 </header>
 <main className="desk">
 <div className="heading"><h1>{title}</h1>{add[page]&&write&&<button className="primary" onClick={()=>show(page==="home"?"quotes":page,{key:crypto.randomUUID()})}><Plus/>{add[page]}</button>}</div>
 {problem&&!modal&&<p role="alert">{problem}</p>}
 {pending.isLoading&&<p>Chargement…</p>}
 {page==="home"&&<>
 <div className="filters"><CalendarDays/><input aria-label="Début" type="date" value={start} onChange={e=>from(e.target.value)}/> au <input aria-label="Fin" type="date" value={end} onChange={e=>to(e.target.value)}/>
 <button onClick={()=>{from(day(-29));to(day())}}>30 jours</button></div>
 {(!start||!end||start>end)&&<p role="alert">Sélectionnez une période valide.</p>}
 {report&&<>
 <div className="metrics">{([["Chiffre d’affaires HT","revenue",ChartNoAxesCombined],["Encaissements","received",Banknote],["Reste à encaisser","balance",ReceiptText]] as const).map(([label,key,Icon])=><section className="panel" key={key}><div><Icon/>{label}</div><strong>{money(report.totals[key])}</strong><small>{key==="revenue"?"Période précédente · "+money(report.totals.previous):key==="received"?"Paiements sur la période":report.totals.invoices+" facture"+(String(report.totals.invoices)==="1"?"":"s")+" sur la période"}</small></section>)}</div>
 <div className="grid2"><section className="panel"><h3>Ventes HT <small>Jours facturés</small></h3>
 {report.series.length?<div className="bars">{report.series.map(r=><div key={r.label} title={date(r.label)+" · "+money(r.amount)}><i style={{height:r.height+"%"}}/><small>{date(r.label).slice(0,5)}</small></div>)}</div>:<p>Aucune facture sur cette période.</p>}</section>
 <section className="panel"><h3>Factures à suivre <button className="icon" aria-label="Toutes les factures" onClick={()=>visit("invoices")}><ArrowUpRight/></button></h3>
 {!bills.some(r=>r.status!=="Payée")&&<p>Aucune facture en attente.</p>}
 {bills.filter(r=>r.status!=="Payée").slice(0,4).map(r=><button className="line" key={r.id} onClick={()=>visit("invoices")}><span>{r.customer_name}<small>FAC-{r.serial}</small></span><b>{money(r.balance)}</b><ChevronRight/></button>)}</section></div>
 {activity}</>}
 </>}
 {page==="activity"&&activity}
 {page==="documents"&&<Documents actor={actor}/>}
 {["treasury","reports"].includes(page)&&<Finance key={page} page={page} actor={actor}/>}
 {["leads","inventory","suppliers","purchases"].includes(page)&&<Operations key={page} page={page} actor={actor}/>}
 {page==="settings"&&<>
 <section className="panel"><h3>{org.name}</h3><p>{actor.email} · {actor.role}</p><div className="tools"><button onClick={()=>show("organization")}>Créer une entreprise</button>{admin&&<><button onClick={()=>show("rename",org)}>Renommer</button><button onClick={()=>show("invite")}>Inviter</button></>}</div>
 {team.data?.map(r=><div className="line" key={r.email}><span>{r.email}</span>{r.role}</div>)}</section>
 <section className="panel"><h3>Sessions actives</h3>{sessions.data?.map(r=><div key={r.id} className="line"><span>Ouverte le {date(r.created_at)}</span>{r.id===actor.session?"Cette session":<button onClick={()=>confirm("Révoquer cette session ?")&&run(()=>api("users/sessions/"+r.id,undefined,"DELETE"))}>Révoquer</button>}</div>)}</section></>}
 {page!=="home"&&add[page]&&<section className="panel">
 {directory&&<div className="tools"><input placeholder="Rechercher par nom" value={search} onChange={e=>{find(e.target.value);step(0)}}/><button onClick={()=>{archive(!archived);step(0)}}>{archived?"Voir les actifs":"Voir les archives"}</button></div>}
 {rows.isSuccess&&!data.length&&<p>Aucun résultat.</p>}
 {data.map(r=><div className="record" key={r.id}><div><b>{r.name||r.customer_name}</b><small>{page==="customers"?r.email:page==="products"?r.kind+" · "+r.sku:(r.kind||"FAC")+"-"+r.serial+" · "+date(r.created_at)}</small></div>
 <div>{page==="customers"?r.phone:money(r.price||r.amount||r.total)}<small>{r.tax?"TVA "+r.tax+" %":r.method||(page==="invoices"?"Solde "+money(r.balance):r.due?"Échéance "+date(r.due):"")}</small></div>
 {r.status&&<span className="pill">{r.status}</span>}<div className="tools">{actions(r)}</div></div>)}
 {directory&&<div className="tools">{offset>0&&<button onClick={()=>step(offset-1)}>Précédent</button>}{data.length===50&&<button onClick={()=>step(offset+1)}>Suivant</button>}</div>}
 </section>}
 </main></div>
 <dialog ref={dialog} onCancel={close}>
 <div className="heading"><h2>{modal==="search"?"Recherche":edit.id&&directory&&modal===page?"Modifier":add[modal]||({rename:"Renommer",organization:"Créer une entreprise",invite:"Inviter un collaborateur",join:"Accepter l’invitation"} as Record<string,string>)[modal]}</h2><button className="icon" aria-label="Fermer" onClick={close}><X/></button></div>
 {modal==="search"?<SearchBox lists={[customers.data||empty,products.data||empty,bills]} visit={visit}/>:modal&&<form onSubmit={submit}>
 <Editor kind={modal} edit={edit} customers={customers.data||empty} products={products.data||empty} bills={bills}/>
 <button disabled={busy} className="primary">{busy?"En cours…":modal==="invite"?"Envoyer l’invitation":modal==="join"?"Accepter":modal==="invoices"?"Émettre la facture":"Enregistrer"}</button></form>}
 {problem&&<p role="alert">{problem}</p>}
 </dialog>
 </div>
}

function SearchBox({lists,visit}:{lists:Row[][];visit:(s:string)=>void}){
 const [q,set]=useState("")
 return <><input autoFocus placeholder="Client, article, facture ou rubrique" value={q} onChange={e=>set(e.target.value)}/>
 {nav.filter(([,label])=>label.toLowerCase().includes(q.toLowerCase())).map(([key,label,Icon])=><button className="line" key={key} onClick={()=>visit(key)}><Icon/>{label}</button>)}
 {q&&lists.map((list,i)=>list.filter(r=>Object.values(r).join(" ").toLowerCase().includes(q.toLowerCase())).slice(0,5).map(r=><button className="line" key={r.id} onClick={()=>visit(["customers","products","invoices"][i])}>{r.name||r.customer_name} · {r.sku||r.email||"FAC-"+r.serial}</button>))}
 </>
}
