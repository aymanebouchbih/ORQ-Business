import {useEffect,useState,FormEvent,useRef} from "react"
import {useQuery,useQueryClient} from "@tanstack/react-query"
import {Plus,X} from "lucide-react"
import {api,Actor,Me,Row,date,message} from "./api"
import {Field,useList} from "./Operations"
import {Brand} from "./App"
import {Inbox,roleLabels} from "./Inbox"

const roles=roleLabels
const labels:Row={"customers.read":"Voir les clients","customers.create":"Créer des clients","customers.update":"Modifier les clients","customers.delete":"Archiver les clients","invoices.read":"Consulter les ventes","invoices.create":"Émettre des documents","invoices.update":"Modifier les statuts","payments.manage":"Encaisser","products.manage":"Gérer le catalogue","inventory.manage":"Gérer les stocks","expenses.manage":"Gérer les dépenses","reports.read":"Consulter les rapports","team.manage":"Gérer l’équipe","settings.manage":"Modifier l’entreprise"}
export function Onboarding({me,reload,logout}:{me:Me;reload:()=>Promise<void>;logout:()=>void}){
 const [messages,inbox]=useState<Row[]>([])
 async function loadInbox(){try{inbox(await api<Row[]>("users/inbox"))}catch(e){fail(message(e))}}
 const [org,set]=useState<Row>(),[plans,list]=useState<Row[]>([]),[error,fail]=useState(""),[busy,wait]=useState(false),[step,next]=useState(1)
 useEffect(()=>{void loadInbox();Promise.all([api<Row>("organizations/subscription"),api<Row[]>("public/plans")]).then(([r,p])=>{
   const requested=r.sector?r.plan:sessionStorage.getItem("orqPlan")
   set({...r,plan:p.find(x=>x.code===requested)?.code||p[0]?.code||""})
   list(p);if(r.sector)next(2)
 }).catch(e=>fail(message(e)))},[])
 async function submit(e:FormEvent<HTMLFormElement>){
   e.preventDefault();wait(true);fail("")
   const data={...org,...Object.fromEntries(new FormData(e.currentTarget))}
   try{
     if(step===1){
       await api("organizations/onboarding",{...data,finish:false});set(data as Row);next(2)
     }else{
       await api("organizations/onboarding",{...org,plan:data.plan,finish:true})
       sessionStorage.removeItem("orqPlan")
       if(data.email){
         try{await api("organizations/invite",{email:data.email,role:"VIEWER"})}
         catch(e){fail("Entreprise enregistrée. Invitation non envoyée. "+message(e));next(3);return}
       }
       await reload()
     }
   }catch(e){fail(message(e))}finally{wait(false)}
 }
 return <main className="setup"><Brand/><section className="panel">
 <small>{me.actor.email}</small>
 {messages.some(m=>m.status==="En attente")&&<div className="my-5"><Inbox items={messages} refresh={loadInbox} reload={reload}/></div>}
 <h1>{step===1?"Votre entreprise":step===2?"Votre offre et votre équipe":"Espace créé"}</h1>
 {org&&step!==3&&<form key={step} onSubmit={submit}>{step===1?<>
 <Field name="name" title="Nom de l’entreprise" initial={org.name==="Mon entreprise"?"":org.name}/>
 <label>Secteur<select name="sector" required defaultValue={org.sector||""}><option value="">Sélectionnez votre secteur</option>{["Commerce","Services","Distribution","PME","Agence","Artisanat","Entrepreneuriat","Autre"].map(x=><option key={x}>{x}</option>)}</select></label>
 <Field name="phone" title="Téléphone (facultatif)" optional initial={org.phone||""}/>
 <Field name="address" title="Adresse (facultatif)" optional initial={org.address||""}/>
 <label>ICE (facultatif)<input name="ice" pattern="[0-9]{15}" defaultValue={org.ice||""}/></label>
 <label>Devise préférée<select name="currency" defaultValue={org.currency}><option>MAD</option><option>EUR</option><option>USD</option></select></label>
 <label>Langue préférée<select name="language" defaultValue={org.language}><option value="fr">Français</option><option value="en">English</option><option value="ar">العربية</option></select></label>
 <small>Les préférences sont enregistrées. Cette version fonctionne en français et en MAD.</small></>:<>
 <label>Formule<select name="plan" required defaultValue={org.plan}>{plans.map(p=><option key={p.code} value={p.code}>{p.name} · {p.seats} places · {p.trial} jours d’essai</option>)}</select></label>
 <p>Abonnement manuel, sans paiement automatique.</p>
 <Field name="email" title="Inviter un lecteur (facultatif)" type="email" optional/>
 <button type="button" className="link" onClick={()=>next(1)}>Modifier les informations</button></>}
 <button className="primary" disabled={busy||!plans.length}>{step===1?"Enregistrer et continuer":"Ouvrir mon espace"}</button></form>}
 {error&&<p role="alert">{error}</p>}{step===3&&<button onClick={reload}>Continuer vers l’espace</button>}
 <button className="link mt-4" onClick={()=>api("auth/logout",{}).then(logout).catch(e=>fail(message(e)))}>Se déconnecter</button>
 </section></main>
}
export function Profile({actor}:{actor:Actor}){
 const profile=useQuery({queryKey:[actor.tenant,"profile"],queryFn:()=>api<Row>("organizations/subscription")})
 const [notice,say]=useState(""),[error,fail]=useState("")
 const p=profile.data
 async function update(e:FormEvent<HTMLFormElement>){
   e.preventDefault();fail("");say("")
   const f=new FormData(e.currentTarget)
   try{
     await api("users/profile",{firstName:f.get("firstName"),lastName:f.get("lastName")},"PUT")
     if((f.get("file") as File).size)await api("users/avatar",f)
     await profile.refetch();say("Profil enregistré.")
   }catch(err){fail(message(err))}
 }
 return <section className="panel"><h3>Mon profil</h3>{p&&<><p>{p.formula} · {p.mode} · {p.seats} places</p><form className="upload mt-4" onSubmit={update}>
 <Field name="firstName" title="Prénom" initial={p.first_name||""}/><Field name="lastName" title="Nom" initial={p.last_name||""}/>
 <label>Photo PNG · 512 Ko maximum<input type="file" name="file" accept="image/png"/></label><button className="primary">Enregistrer</button></form></>}
 {notice&&<p role="status">{notice}</p>}{(error||profile.error)&&<p role="alert">{error||message(profile.error)}</p>}</section>
}
type Member={id:string;email:string;first_name:string;last_name:string;role:string;active:boolean;permissions:string[];last_login:string;created_at:string;invited_at:string;photo:boolean}
export function Team({actor,logout}:{actor:Actor;logout:()=>void}){
 const cache=useQueryClient()
 const [selected,set]=useState<Member>(),[error,fail]=useState(""),[busy,wait]=useState(false),[role,choose]=useState("VIEWER"),[rights,grant]=useState<string[]>([])
 const dialog=useRef<HTMLDialogElement>(null)
 const members=useQuery({queryKey:[actor.tenant,"members"],queryFn:()=>api<Member[]>("organizations/members")})
 const presets=useQuery({queryKey:[actor.tenant,"roles"],queryFn:()=>api<Record<string,string[]>>("organizations/roles")})
 const invitations=useList(actor,"organizations/invitations")
 const history=useList(actor,"organizations/members/"+selected?.id+"/activity",!!selected)
 const owner=actor.role==="OWNER"
 const canEdit=selected&&selected.id!==actor.user&&selected.role!=="OWNER"&&(owner||(actor.role==="ADMIN"&&selected.role!=="ADMIN"))
 function show(m?:Member){set(m);choose(m?.role||"VIEWER");grant(m?.permissions||[]);fail("");dialog.current?.showModal()}
 async function run(path:string,data?:object,method="POST"){
   if(busy)return
   wait(true);fail("")
   try{
     await api("organizations/"+path,data,method)
     if(path.endsWith("/transfer")){logout();return}
     await cache.invalidateQueries();dialog.current?.close()
   }catch(e){fail(message(e))}finally{wait(false)}
 }
 function submit(e:FormEvent<HTMLFormElement>){
   e.preventDefault()
   const f=new FormData(e.currentTarget)
   if(selected)run("members/"+selected.id,{role,active:f.has("active"),permissions:rights},"PUT")
   else run("invitations",{email:f.get("email"),role})
 }
 const problem=error||[members,presets,invitations,history].filter(q=>q.error).map(q=>message(q.error))[0]
 return <>
 <section className="panel"><div className="heading"><h3>Collaborateurs</h3><button className="primary" onClick={()=>show()}><Plus/>Inviter</button></div>
 {members.data?.map(m=><div key={m.id} className="record">
 {m.photo&&<img width={40} height={40} className="rounded-full" alt="" src={"/api/v1/organizations/members/"+m.id+"/avatar"}/>}
 <div><b>{m.first_name} {m.last_name}</b><small>{m.email}</small></div><div>{roles[m.role]}<small>{m.last_login?"Connexion le "+date(m.last_login):"Aucune connexion"}</small></div><span className="pill">{m.active?"Actif":"Désactivé"}</span>
 <div className="tools"><button onClick={()=>show(m)}>Détails</button></div></div>)}</section>
 <section className="panel"><h3>Invitations</h3>{!invitations.data?.length&&<p>Aucune invitation.</p>}
 {invitations.data?.map(i=><div key={i.id} className="record"><div>{i.email}<small>{roles[i.role]} · {date(i.created_at)}</small></div><span className="pill">{i.expired?"Expirée":"En attente"}</span><div className="tools">
 <button disabled={busy} onClick={()=>run("invitations/"+i.id+"/resend",{})}>Renvoyer</button>
 <button disabled={busy} onClick={()=>confirm("Annuler cette invitation ?")&&run("invitations/"+i.id+"/cancel",{})}>Annuler</button></div></div>)}</section>
 {problem&&!dialog.current?.open&&<p role="alert">{problem}</p>}
 <dialog ref={dialog}><div className="heading"><h2>{selected?"Accès et activité":"Inviter un collaborateur"}</h2><button className="icon" aria-label="Fermer" onClick={()=>dialog.current?.close()}><X/></button></div>
 {selected&&<><p>{selected.email} · Inscription le {date(selected.created_at)}</p>{selected.invited_at&&<p>Invitation le {date(selected.invited_at)}</p>}</>}
 {(!selected||canEdit)&&<form onSubmit={submit}>
 {!selected&&<><p>Le destinataire recevra l’invitation par e-mail et dans sa boîte de réception ORQ Business.</p><Field name="email" type="email" title="Adresse e-mail"/></>}
 <label>Rôle<select value={role} onChange={e=>{choose(e.target.value);grant(presets.data?.[e.target.value]||[])}}>{Object.keys(roles).filter(k=>k!=="OWNER"&&(owner||k!=="ADMIN")).map(k=><option key={k} value={k}>{roles[k]}</option>)}</select></label>
 {selected&&<div className="matrix" key={selected.id}><label><input name="active" type="checkbox" defaultChecked={selected.active}/>Accès actif</label>
 {Object.entries(labels).map(([k,label])=><label key={k}><input type="checkbox" checked={rights.includes(k)} disabled={!owner&&["team.manage","settings.manage"].includes(k)} onChange={e=>grant(e.target.checked?[...rights,k]:rights.filter(x=>x!==k))}/>{label}</label>)}</div>}
 <button className="primary" disabled={busy}>{selected?"Enregistrer les accès":"Envoyer l’invitation"}</button>
 </form>}
 {selected&&canEdit&&<><button className="link mt-4" disabled={busy} onClick={()=>confirm("Retirer ce membre de cette entreprise uniquement ?")&&run("members/"+selected.id,undefined,"DELETE")}>Retirer de l’entreprise</button>
 {owner&&selected.active&&<details className="mt-4"><summary>Transférer la propriété</summary><form onSubmit={e=>{e.preventDefault();if(confirm("Transférer la propriété et fermer vos deux sessions ?"))run("members/"+selected.id+"/transfer",Object.fromEntries(new FormData(e.currentTarget)))}}><Field name="password" title="Votre mot de passe" type="password"/><button disabled={busy}>Confirmer le transfert</button></form></details>}</>}
 {selected&&<><h3 className="mt-5">Activité</h3>{history.data?.map(h=><small key={h.id}>{date(h.created_at)} · {h.action}</small>)}</>}
 {problem&&<p role="alert">{problem}</p>}</dialog>
 </>
}
