"use client"
import {useEffect,useState,FormEvent} from "react"
import {ArrowRight,ArrowUpRight,Eye,EyeOff,LoaderCircle} from "lucide-react"
import {QueryClient,QueryClientProvider} from "@tanstack/react-query"
import {api,Me,message} from "./api"
import Workspace from "./Workspace"
import {Onboarding} from "./Team"

export function Brand(){
 return <div className="brand"><span className="mark"/>ORQ <span>Business</span></div>
}
const labels={login:"Connexion",register:"Créer un compte",forgot:"Mot de passe oublié",reset:"Nouveau mot de passe",resend:"Renvoyer le lien de vérification",verify:"Vérifier mon adresse"}
type Mode=keyof typeof labels
export default function App({demo,initial="login",workspace=false}:{demo:boolean;initial?:Mode;workspace?:boolean}){
 const [client]=useState(()=>new QueryClient({defaultOptions:{queries:{retry:false,staleTime:20000}}}))
 const [me,setMe]=useState<Me|null>()
 const [mode,setMode]=useState<Mode>(initial)
 const [show,setShow]=useState(false),[busy,setBusy]=useState(false)
 const [notice,say]=useState(""),[error,fail]=useState("")
 const [link,setLink]=useState({action:"",code:""})
 function clear(){client.clear();setMe(null);if(workspace)location.replace("/login"+(link.action==="invite"?"#invite="+link.code:""))}
 async function load(){
   const next=await api<Me>("users/me")
   client.clear()
   if(!workspace){
     location.replace("/app"+(location.hash.startsWith("#invite=")?location.hash:""))
     return
   }
   setMe(next)
 }
 useEffect(()=>{
   const [action,code]=location.hash.slice(1).split("=")
   if(code&&["reset","invite","verify"].includes(action)){
     setLink({action,code})
     if(action!=="invite"||workspace)history.replaceState(null,"",location.pathname)
     if(action!=="invite"){setMode(action as Mode);setMe(null);return}
     say("Connectez-vous avec l’adresse invitée.")
   }
   if(initial==="register"){
     const plan=new URLSearchParams(location.search).get("plan")
     if(plan)sessionStorage.setItem("orqPlan",plan)
   }
   if(demo&&location.search==="?demo=1"){void submit().catch(()=>setMe(null));setMe(null);return}
   if(!workspace&&location.hash.startsWith("#invite=")){
     api<Me>("users/me").then(()=>location.replace("/app"+location.hash)).catch(()=>setMe(null))
     return
   }
   window.addEventListener("expired",clear)
   load().catch(e=>{setMe(null);if(!message(e).startsWith("Identifiants"))fail(message(e))})
   return ()=>window.removeEventListener("expired",clear)
 },[])
 function switchMode(m:Mode){setMode(m);say("");fail("");setShow(false)
   const url={login:"/login",register:"/register",forgot:"/forgot-password",resend:"/verify-email",reset:"/reset-password",verify:"/verify-email"}[m]
   history.replaceState(null,"",url+(location.hash.startsWith("#invite=")?location.hash:""))
 }
 async function submit(e?:FormEvent<HTMLFormElement>){
   e?.preventDefault()
   setBusy(true);fail("");say("")
   const data=e?Object.fromEntries(new FormData(e.currentTarget)):{}
   try{
     await api("auth/"+(e?mode:"demo"),{...data,code:link.code})
     if(!e||mode==="login")await load()
     else{
       switchMode("login")
       say((mode==="register"||mode==="resend")?"Consultez vos e-mails pour activer votre compte.":mode==="forgot"?"Si ce compte existe, un lien vous a été envoyé.":mode==="verify"?"Adresse vérifiée. Vous pouvez vous connecter.":"Mot de passe modifié.")
     }
   }catch(err){fail(message(err))}finally{setBusy(false)}
 }
 if(me===undefined)return <div className="center"><LoaderCircle className="animate-spin"/> ORQ Business</div>
 if(me&&!me.actor.ready)return <Onboarding me={me} reload={async()=>{setLink({action:"",code:""});await load()}} logout={clear}/>
 if(me)return <QueryClientProvider client={client}><Workspace key={me.actor.tenant} me={me} reload={load} logout={clear} invite={link.action==="invite"?link.code:""} dismiss={()=>setLink({action:"",code:""})}/></QueryClientProvider>
 return <main className="auth">
   <section className="access">
    <a href="/" style={{alignSelf:"start"}}><Brand/></a>
    <form key={mode} onSubmit={submit}>
     <h1>{mode==="login"?"Bon retour !":labels[mode]}</h1>
     <p>{mode==="login"?"Connectez-vous à votre espace ORQ Business.":mode==="verify"?"Confirmez votre inscription pour accéder à votre espace.":"Renseignez les informations ci-dessous."}</p>

     {mode!=="reset"&&mode!=="verify"&&<label>Adresse e-mail<input required type="email" name="email" autoComplete="email" placeholder="vous@entreprise.ma"/></label>}
     {mode!=="forgot"&&mode!=="resend"&&mode!=="verify"&&<label>Mot de passe
       <div className="password"><input required type={show?"text":"password"} autoComplete={mode==="login"?"current-password":"new-password"} name="password" minLength={10} maxLength={72} placeholder={mode==="login"?"Votre mot de passe":"10 caractères minimum"}/><button className="icon" type="button" aria-label={show?"Masquer":"Afficher"} onClick={()=>setShow(!show)}>{show?<EyeOff/>:<Eye/>}</button></div>
     </label>}
     {mode==="login"&&<button className="link forgot" type="button" onClick={()=>switchMode("forgot")}>Mot de passe oublié ?</button>}
     {mode==="login"&&(error||notice)&&<button type="button" className="link" onClick={()=>switchMode("resend")}>Renvoyer le lien de vérification</button>}
     {notice&&<p role="status">{notice}</p>}{error&&<p role="alert">{error}</p>}
     <button className="primary" disabled={busy}>{busy?<LoaderCircle className="animate-spin"/>:mode==="login"?"Se connecter":mode==="forgot"?"Recevoir le lien":mode==="reset"?"Enregistrer":labels[mode]}<ArrowRight/></button>
     <div className="signup">{mode==="login"?"Pas encore de compte ? ":""}<button type="button" className="link" onClick={()=>switchMode(mode==="login"?"register":"login")}>{mode==="login"?"Créer un compte":"Revenir à la connexion"}</button></div>
     {demo&&mode==="login"&&<button type="button" disabled={busy} className="secondary" onClick={()=>submit()}>Explorer la démo <ArrowUpRight/></button>}
    </form>
    <small>© ORQ SOLUTIONS</small>
   </section>
   <section className="art" aria-label="ORQ Business">
     <div className="slogan">Toute votre activité.<br/><span>Un seul espace.</span></div>
     <svg viewBox="0 0 600 600" aria-hidden="true">
      <defs><linearGradient id="ribbon" x2="1" y2=".9"><stop stopColor="#fff"/><stop offset=".45" stopColor="#cfc7ff"/><stop offset="1" stopColor="#7965ff"/></linearGradient></defs>
      <g transform="translate(300 300) rotate(-36)" fill="none" stroke="url(#ribbon)">
       {Array.from({length:56},(_,i)=><ellipse key={i} rx={210-i*1.55} ry={201-i*1.35} cy={i*.95} transform={"rotate("+i*1.55+")"} strokeWidth="1.55"/>)}
       {Array.from({length:24},(_,i)=><path key={i} d={"M"+(12+i*3)+" 112 Q "+(15+i*3)+" 240 "+(85+i*3)+" 310"} strokeWidth="2"/>)}
      </g>
     </svg>
     <div className="artfoot">ORQ BUSINESS <span>01 / GESTION COMMERCIALE</span></div>
   </section>
 </main>
}
