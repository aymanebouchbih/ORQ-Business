import {base} from "./seo"
export const dynamic="force-dynamic"
export default function robots(){return {rules:{userAgent:"*",allow:"/",disallow:["/admin","/app","/api/","/verify-email","/reset-password"]},sitemap:base+"/sitemap.xml"}}
