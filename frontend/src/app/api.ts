export type Actor={user:string;tenant:string;session:string;role:string;email:string;ready:boolean;permissions:string[];features:string[]}
export type Me={actor:Actor;organizations:{id:string;name:string;role:string}[]}
export type Row=Record<string,string>
export type Report={totals:Row;series:Row[];activities:Row[]}
export const money=(s:string)=>s.split(".")[0].replace(/\B(?=(\d{3})+(?!\d))/g," ")+","+(s.split(".")[1]||"00")+" MAD"
export const date=(s:string)=>new Date(s).toLocaleDateString("fr-FR",{timeZone:"Africa/Casablanca"})
export const day=(offset=0)=>new Date(Date.now()+offset*86400000).toLocaleDateString("sv-SE",{timeZone:"Africa/Casablanca"})
let rotating:Promise<Response>|undefined
export async function api<T=unknown>(path:string,data?:unknown,method=data===undefined?"GET":"POST",retry=true):Promise<T>{
  const tenant=document.querySelector<HTMLElement>("[data-tenant]")?.dataset.tenant
  const headers:Record<string,string>={"X-ORQ":"1","Content-Type":"application/json"}
  if(tenant&&path!=="users/me"&&!path.startsWith("auth/"))headers["X-ORQ-Tenant"]=tenant
  if(data instanceof FormData)delete headers["Content-Type"]
  const response=await fetch("/api/v1/"+path,{headers,method,body:data instanceof FormData?data:JSON.stringify(data),cache:"no-store"})
  if(response.status===413)throw new Error("Fichier ou export trop volumineux.")
  if(response.status===415)throw new Error("Le format du document ne correspond pas à son contenu.")
  if(response.status===503&&path.startsWith("documents"))throw new Error("Stockage indisponible. Vérifiez le profil documents et le service MinIO.")
  if(response.status===401&&!path.startsWith("auth/")&&retry){
    rotating??=fetch("/api/v1/auth/refresh",{method:"POST",headers}).finally(()=>{rotating=undefined})
    if((await rotating).ok)return api<T>(path,data,method,false)
  }
  if(response.status===409&&path.startsWith("organizations"))throw new Error("Opération impossible. Vérifiez le nombre de places, les invitations et les accès existants.")
  if(response.status===412)throw new Error("Entreprise modifiée dans un autre onglet. Actualisez cette page.")
  if(!response.ok){
    if(response.status===401&&!path.startsWith("auth/"))window.dispatchEvent(new Event("expired"))
    throw new Error(({400:"Vérifiez les champs et la validité du lien.",401:"Identifiants incorrects ou adresse non vérifiée.",403:"Accès refusé.",404:"Élément introuvable.",409:"Conflit de données. Vérifiez le montant, le statut ou les doublons.",429:"Trop de tentatives. Réessayez dans une minute.",503:"E-mail indisponible. Vérifiez le service SMTP."} as Record<number,string>)[response.status]||"Le service est indisponible.")
  }
  const body=await response.text()
  return (body?JSON.parse(body):undefined) as T
}
export function message(e:unknown){return e instanceof TypeError?"Connexion interrompue. Réessayez.":e instanceof Error?e.message:"Une erreur est survenue."}
