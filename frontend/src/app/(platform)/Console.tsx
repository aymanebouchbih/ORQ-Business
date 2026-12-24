"use client"
import {FormEvent,useState,useEffect,useRef} from "react"
import {QueryClient,QueryClientProvider,useQuery} from "@tanstack/react-query"
import {Building2,Users,Layers,Activity,Sliders,Shield,Headphones,Settings,Mail,LogOut,X} from "lucide-react"
import {api,Row,date,message} from "../api"
import Support from "../Support"
import {Field} from "../Operations"
import "./console.css"

const nav=[["dashboard","Vue générale",Activity],["organizations","Entreprises",Building2],["users","Utilisateurs",Users],["invitations","Invitations",Mail],["subscriptions","Abonnements",Layers],["plans","Offres",Sliders],["security","Sécurité",Shield],["support","Support",Headphones],["requests","Demandes",Mail],["settings","Paramètres",Settings]] as const
const labels:Row={organizations:"Entreprises",active:"Actives",suspended:"Suspendues",users:"Utilisateurs",invitations:"Invitations en attente",recent:"Inscrits sur 30 jours",tickets:"Tickets ouverts",sessions:"Sessions console",subscriptions:"Abonnements en cours"}
async function admin<T=unknown>(path:string,data?:unknown,method?:string):Promise<T>{
 const res=await fetch("/api/v1/admin/"+path,{cache:"no-store",method:method||(data?"POST":"GET"),headers:{"X-ORQ":"1","Content-Type":"application/json"},body:JSON.stringify(data)})
 if(res.status===401){if(!["login","verify","me"].includes(path))location.replace("/admin");throw new Error("Accès non autorisé ou code expiré.")}
 if(!res.ok)throw new Error(res.status===403?"Accès refusé. Vérifiez votre autorisation et votre mot de passe.":res.status===409?"Conflit avec les limites ou les propriétaires actifs.":res.status===429?"Trop de tentatives. Patientez une minute.":"Demande refusée. Vérifiez les informations saisies et le service de messagerie.")
 const body=await res.text()
 return (body?JSON.parse(body):undefined) as T
}
export default function Console(){
 const [client]=useState(()=>new QueryClient({defaultOptions:{queries:{retry:false}}}))
 const [staff,set]=useState<Row|null>(),[email,keep]=useState(""),[error,fail]=useState(""),[busy,wait]=useState(false)
 useEffect(()=>{admin<Row>("me").then(set).catch(()=>set(null))},[])
 async function login(e:FormEvent<HTMLFormElement>){
  e.preventDefault();fail("");wait(true)
  const body=Object.fromEntries(new FormData(e.currentTarget))
  try{
   if(!email){await admin("login",body);keep(String(body.email))}
   else {await admin("verify",{email,code:body.code});set(await admin<Row>("me"))}
  }catch(e){fail(message(e))}finally{wait(false)}
 }
 if(staff===undefined)return <div className="center">ORQ SOLUTIONS</div>
 if(!staff)return <main className="controlLogin"><form className="panel" onSubmit={login} key={email}>
 <a href="/" className="brand"><span className="mark"/>ORQ SOLUTIONS</a><h1>Console plateforme</h1>
 <p>{email?"Saisissez le code à huit chiffres envoyé à "+email+".":"Accès réservé aux administrateurs et agents autorisés."}</p>
 {email?<Field name="code" title="Code de vérification"/>:<><Field name="email" title="Adresse e-mail" type="email"/><Field name="password" title="Mot de passe" type="password"/></>}
 {error&&<p role="alert">{error}</p>}
 <button className="primary" disabled={busy}>{email?"Vérifier le code":"Recevoir mon code"}</button>
 {email&&<button type="button" onClick={()=>keep("")}>Recommencer</button>}</form></main>
 return <QueryClientProvider client={client}><Board staff={staff}/></QueryClientProvider>
}
function Board({staff}:{staff:Row}){
 const full=staff.authority==="SUPER"
 const items=nav.filter(([k])=>full||["support","requests","settings"].includes(k))
 const route=location.pathname.split("/")[2]
 const [page,go]=useState<string>(items.find(([k])=>k===route)?.[0]||items[0][0])
 const [q,search]=useState(""),[filter,choose]=useState(""),[error,fail]=useState(""),[busy,wait]=useState(false)
 const [selected,pick]=useState<Row>({}),[action,set]=useState("")
 const dialog=useRef<HTMLDialogElement>(null)
 const dashboard=page==="dashboard",org=page==="organizations"||page==="subscriptions"
 const plans=useQuery({queryKey:["plans"],queryFn:()=>admin<Row[]>("plans"),enabled:full})
 const stats=useQuery({queryKey:["stats"],queryFn:()=>admin<Row>("statistics"),enabled:dashboard})
 const health=useQuery({queryKey:["health"],queryFn:()=>api<Row>("health"),enabled:dashboard||page==="settings"})
 const rows=useQuery({queryKey:[page],queryFn:()=>admin<Row[]>(page==="security"||dashboard?"audit":page),enabled:!["plans","support","settings"].includes(page)})
 const data=(page==="plans"?plans.data:rows.data)||[]
 const list=data.filter(r=>Object.values(r).join(" ").toLowerCase().includes(q.toLowerCase())&&(!filter||Boolean(org?r.suspended:r.disabled)===(filter==="off")))
 const issue=[plans,stats,rows,health].find(x=>x.isError)
 function show(r:Row,a:string){pick(r);set(a);fail("");dialog.current?.showModal()}
 async function submit(e:FormEvent<HTMLFormElement>){
  e.preventDefault()
  const f=new FormData(e.currentTarget)
  const payload=Object.fromEntries(f)
  wait(true);fail("")
  try{
   if(page==="plans")await admin("plans/"+selected.code,{...payload,price:payload.price||null,features:["core",...f.getAll("feature")],active:f.has("active")},"PUT")
   else if(org)await admin("organizations/"+selected.id,{...payload,action,seats:payload.seats||null})
   else await admin("users/"+selected.id+"/"+action,payload)
   await Promise.all([page!=="plans"&&rows.refetch(),plans.refetch()])
   dialog.current?.close()
  }catch(e){fail(message(e))}finally{wait(false)}
 }
 const caption:Row={plan:"Modifier la formule",suspend:"Suspendre",activate:"Réactiver",revoke:"Révoquer les sessions",disable:"Désactiver",enable:"Réactiver",reset:"Envoyer un lien de réinitialisation",edit:"Configurer l’offre"}
 return <main className="console">
 <div className="rail"><div className="brand"><span className="mark"/>ORQ SOLUTIONS</div>
 <small>{full?"Administration plateforme":"Assistance"}</small>
 <nav>{items.map(([k,label,Icon])=><button key={k} className={page===k?"active":""} onClick={()=>{history.replaceState(null,"","/admin/"+k);go(k);search("");choose("");fail("")}}><Icon/>{label}</button>)}</nav>
 <button onClick={()=>admin("logout",{}).then(()=>location.replace("/admin")).catch(e=>fail(message(e)))}><LogOut/>Déconnexion</button></div>
 <div className="desk"><div className="heading"><h1>{items.find(([k])=>k===page)?.[1]}</h1><small>{staff.email}</small></div>
 {issue&&<p role="alert">{message(issue.error)}</p>}{error&&!dialog.current?.open&&<p role="alert">{error}</p>}
 {dashboard&&stats.data&&<><div className="metrics">{Object.entries(stats.data).map(([k,v])=><section className="panel" key={k}>{labels[k]}<strong>{v}</strong></section>)}</div>
 <section className="panel"><h3>Entreprises par formule</h3>{plans.data?.map(p=><div key={p.code} className="line"><span>{p.name}</span>{p.organizations}</div>)}</section></>}
 {(dashboard||page==="settings")&&<section className="panel"><h3>État de l’API et de la base</h3><p>{health.data?.status||"Vérification…"} · Session administrative limitée à 20 minutes · Double vérification par e-mail</p></section>}
 {page==="support"?<Support staff/>:page!=="settings"&&<section className="panel">
 {dashboard&&<h3>Événements administratifs</h3>}
 {!dashboard&&<div className="tools"><input placeholder="Rechercher par nom, e-mail, entreprise…" aria-label="Rechercher" value={q} onChange={e=>search(e.target.value)}/>
 {(org||page==="users")&&<select style={{width:"auto"}} value={filter} onChange={e=>choose(e.target.value)} aria-label="Statut"><option value="">Tous les statuts</option><option value="on">Actifs</option><option value="off">Suspendus ou désactivés</option></select>}</div>}
 {rows.isLoading||plans.isLoading?<p>Chargement…</p>:!list.length&&<p>Aucun résultat.</p>}
 {list.slice(0,dashboard?8:undefined).map(r=><div className="record" key={r.id||r.code}>
 {org?<><div><b>{r.name}</b><small>{r.owner} · {r.sector||"Secteur non renseigné"}</small><small>{r.currency} · {r.language} · {r.mode}</small></div>
 <div>{r.formula} · {r.members}/{r.seats}<small>{r.suspended?"Suspendue":"Active"}</small></div><div className="tools">
 <button onClick={()=>show(r,"plan")}>Modifier la formule</button><button onClick={()=>show(r,r.suspended?"activate":"suspend")}>{r.suspended?"Réactiver":"Suspendre"}</button><button onClick={()=>{history.replaceState(null,"","/admin/security");go("security");search(r.id);choose("")}}>Journal</button></div></>:
 page==="users"?<><div><b>{r.first_name} {r.last_name} · {r.email}</b><small>{r.memberships}</small><small>{r.disabled?"Désactivé":r.verified?"Vérifié":"Non vérifié"} · {r.invitations} invitation(s)</small></div>
 {!r.protected_user&&<div className="tools">{[r.disabled?"enable":"disable","revoke","reset"].map(a=><button key={a} onClick={()=>show(r,a)}>{caption[a]}</button>)}</div>}</>:
 page==="plans"?<><div><b>{r.name}</b><small>{r.seats} places · {r.trial} jours · {r.active?"Commercialisée":"Masquée"}</small></div><div>{r.price?r.price+" "+r.currency+" / "+r.period:"Sur demande"}</div><div className="tools"><button onClick={()=>show(r,"edit")}>Configurer</button></div></>:
 page==="invitations"?<div><b>{r.email} · {r.name}</b><small>{r.role} · {r.expired?"Expirée":"En attente"} · {date(r.created_at)}</small></div>:
 page==="requests"?<div><b>{r.kind==="contact"?"Contact":"Présentation"} · {r.name} · {r.company}</b><small>{r.email} · {date(r.created_at)}</small><p>{r.message}</p></div>:
 <div><b>{r.action}</b><small>{r.email} · {r.target} · {date(r.created_at)}</small></div>}
 </div>)}</section>}
 <dialog ref={dialog}><div className="heading"><h2>{caption[action]}</h2><button className="icon" aria-label="Fermer" onClick={()=>dialog.current?.close()}><X/></button></div>
 <form key={action+selected.id+selected.code} onSubmit={submit} autoComplete="off">
 <p>{selected.name||selected.email}</p>
 {action==="plan"&&<><label>Formule<select name="plan" defaultValue={selected.code}>{plans.data?.map(p=><option key={p.code} value={p.code}>{p.name}</option>)}</select></label><Field name="seats" title="Limite personnalisée (facultative)" optional type="number" min="1" step="1"/></>}
 {action==="edit"&&<><Field name="name" title="Nom" initial={selected.name}/><Field name="price" title="Prix (vide pour devis)" initial={selected.price||""} type="number" optional/>
 <label>Devise<select name="currency" defaultValue={selected.currency}><option>MAD</option><option>EUR</option><option>USD</option></select></label>
 <label>Périodicité<select name="period" defaultValue={selected.period}><option>mois</option><option>an</option></select></label>
 <Field name="seats" title="Nombre maximal d’utilisateurs" type="number" initial={selected.seats} min="1" step="1"/><Field name="trial" title="Jours d’essai" type="number" initial={selected.trial} step="1" max="365"/>
 <div className="matrix">{Object.entries({operations:"Stocks et achats",reports:"Rapports",automation:"Automatisations",copilot:"Copilot"}).map(([k,v])=><label key={k}><input name="feature" type="checkbox" value={k} defaultChecked={selected.features?.split(",").includes(k)}/>{v}</label>)}<label><input type="checkbox" name="active" defaultChecked={!!selected.active}/>Commercialisée</label></div></>}
 <Field name="password" title="Confirmez votre mot de passe administrateur" type="password"/>
 {error&&<p role="alert">{error}</p>}<button className="primary" disabled={busy}>Confirmer</button>
 </form></dialog>
 </div></main>
}
