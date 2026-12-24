import {Content} from "./Content"
import {metadataFor,base} from "../seo"
export const metadata=metadataFor("home")
export default function Home(){
 return <><script type="application/ld+json" dangerouslySetInnerHTML={{__html:JSON.stringify({"@context":"https://schema.org","@type":"SoftwareApplication",name:"ORQ Business",applicationCategory:"BusinessApplication",operatingSystem:"Web",url:base,author:{"@type":"Organization",name:"ORQ SOLUTIONS"}})}}/><Content page="home"/></>
}
