import {notFound} from "next/navigation"
import {Content,pages} from "../Content"
import {metadataFor} from "../../seo"
type Props={params:Promise<{section:string}>}
function lookup(name:string){
 if(!Object.hasOwn(pages,name)||name==="home")notFound()
 return name as keyof typeof pages
}
export async function generateMetadata({params}:Props){return metadataFor(lookup((await params).section))}
export default async function PublicPage({params}:Props){return <Content page={lookup((await params).section)}/>}
