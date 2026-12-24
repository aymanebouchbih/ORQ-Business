import {pages} from "./(marketing)/Content"
export const base=process.env.APP_URL||"http://localhost"
export function metadataFor(page:keyof typeof pages){
 const [titleLead,accent,description]=pages[page]
 const title=titleLead+" "+accent+" | ORQ Business"
 const url=base+(page==="home"?"/":"/"+page)
 return {title,description,alternates:{canonical:url},openGraph:{title,description,url,siteName:"ORQ Business",images:[base+"/dashboard.png"]}}
}
