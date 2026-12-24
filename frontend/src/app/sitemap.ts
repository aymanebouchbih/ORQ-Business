import {base} from "./seo"
import {pages} from "./(marketing)/Content"
export const dynamic="force-dynamic"
export default function sitemap(){return Object.keys(pages).map(p=>({url:base+(p==="home"?"/":"/"+p)}))}
