"use client"
import {FormEvent,useState,useEffect} from "react"
import {api,message,money,Row} from "../api"
import {ArrowRight,Check} from "lucide-react"
export function Preview(){
 const [tab,show]=useState("dashboard")
 return <div className="preview">
 <div className="switcher">{Object.entries({dashboard:"Vue d’ensemble",invoices:"Factures",clients:"Clients"}).map(([key,label])=><button aria-pressed={tab===key} key={key} onClick={()=>show(key)}>{label}</button>)}</div>
 <a href={"/"+tab+".png"} target="_blank" rel="noreferrer" title="Agrandir la capture"><img src={"/"+tab+".png"} width={1440} height={860} alt={"Capture de la démonstration ORQ Business · "+tab}/></a>
 </div>
}
export function Plans(){
 const [plans,set]=useState<Row[]>(),[error,fail]=useState("")
 useEffect(()=>{api<Row[]>("public/plans").then(set).catch(e=>fail(message(e)))},[])
 if(error)return <p role="alert">{error}</p>
 if(!plans)return <p>Chargement des offres…</p>
 if(!plans.length)return <a href="/contact">Contacter ORQ SOLUTIONS</a>
 return <div className="cards">{plans.map(p=><article key={p.code}><h3>{p.name}</h3>
 <h4>{p.price?money(p.price).replace("MAD",p.currency)+" / "+p.period:"Sur demande"}</h4>
 <p>{p.seats} utilisateurs maximum · {p.trial} jours d’essai</p>
 {String(p.features).split(",").map(x=><div key={x} className="included"><Check/>{({core:"Clients, devis et factures",operations:"Stocks, fournisseurs et achats",reports:"Rapports avancés",automation:"Automatisations",copilot:"ORQ Copilot"} as Row)[x]||x}</div>)}
 <a href={"/register?plan="+p.code} className="secondary">Choisir {p.name}<ArrowRight/></a></article>)}</div>
}
export function Contact({demo=false}:{demo?:boolean}){
 const [busy,wait]=useState(false),[error,fail]=useState(""),[done,finish]=useState(false)
 async function submit(e:FormEvent<HTMLFormElement>){
   e.preventDefault();fail("");wait(true)
   try{await api("public/"+(demo?"demo-requests":"contact"),Object.fromEntries(new FormData(e.currentTarget)));finish(true)}
   catch(e){fail(message(e))}finally{wait(false)}
 }
 return done?<p role="status">Votre demande est enregistrée. L’équipe ORQ SOLUTIONS pourra vous répondre à l’adresse indiquée.</p>:<form onSubmit={submit}>
 <label>Nom complet<input name="name" maxLength={120} required/></label><label>E-mail professionnel<input type="email" name="email" required maxLength={254}/></label>
 <label>Entreprise (facultatif)<input name="company" maxLength={120}/></label>
 <label>{demo?"Que souhaitez-vous voir ?":"Votre message"}<textarea name="message" rows={4} required minLength={5} maxLength={2000}/></label>
 <input hidden type="text" tabIndex={-1} name="website" autoComplete="off" aria-hidden="true" style={{display:"none"}}/>
 <small>Ces informations servent à traiter votre demande. <a href="/privacy">Confidentialité</a></small>
 {error&&<p role="alert">{error}</p>}<button className="primary" disabled={busy}>{demo?"Demander une présentation":"Envoyer ma demande"}<ArrowRight/></button>
 </form>
}
