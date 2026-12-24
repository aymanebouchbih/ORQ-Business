import Link from "next/link"
import {Menu} from "lucide-react"
import "./marketing.css"
function Logo(){return <Link href="/" className="brand"><span className="mark"/>ORQ <span>Business</span></Link>}
function Links(){return <><Link href="/features">Fonctionnalités</Link><Link href="/solutions">Solutions</Link><Link href="/pricing">Tarifs</Link><Link href="/about">À propos</Link><Link href="/contact">Contact</Link></>}
export const dynamic="force-dynamic"
export default function Marketing({children}:{children:React.ReactNode}){
 return <div className="site">
 <header><Logo/><div className="wide"><Links/></div><div className="tools"><Link href="/login">Connexion</Link><Link href="/register" className="primary">Créer un compte</Link></div>
 <details><summary aria-label="Menu"><Menu/></summary><div><Links/><Link href="/register">Créer un compte</Link></div></details></header>
 {children}
 <footer><Logo/><div><Links/></div><div><Link href="/privacy">Confidentialité</Link><Link href="/terms">Conditions</Link><small>© ORQ SOLUTIONS</small></div></footer>
 </div>
}
