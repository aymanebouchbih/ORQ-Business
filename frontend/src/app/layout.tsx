import {GeistSans} from 'geist/font/sans';
import './style.css';

export const metadata = {title:'ORQ Business',description:'Gestion commerciale par ORQ SOLUTIONS'};
export default function Layout({children}:{children:React.ReactNode}) {
  return <html lang="fr"><body className={GeistSans.className}>{children}</body></html>
}
