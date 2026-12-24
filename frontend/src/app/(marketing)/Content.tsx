import {ArrowRight,Users,Boxes,ReceiptText,Wallet,ChartColumn,Workflow} from "lucide-react"
import {Contact,Plans,Preview} from "./Interactive"
export const pages={
 home:["Toute votre entreprise.","Une seule plateforme.","Centralisez vos clients, factures, stocks et opérations avec ORQ Business."],
 features:["Du premier contact","au dernier règlement.","Gardez une trace du travail réalisé et de ce qu’il reste à faire."],
 solutions:["Chaque métier","a ses priorités.","Découvrez comment organiser votre journée avec ORQ Business."],
 pricing:["Une offre adaptée","à votre équipe.","Comparez les modules et les capacités. Aucun prélèvement automatique."],
 demo:["Découvrez ORQ Business","en situation.","Explorez les écrans ou demandez une présentation centrée sur votre activité."],
 about:["ORQ SOLUTIONS","au service des PME.","Nous développons ORQ Business pour les entrepreneurs et les équipes qui veulent gérer leur activité au même endroit."],
 contact:["Parlons de","votre entreprise.","Une question sur les offres ou la gestion de votre activité ? Écrivez à ORQ SOLUTIONS."],
 privacy:["Confidentialité","","Comment ORQ Business utilise les informations que vous confiez à la plateforme."],
 terms:["Conditions d’utilisation","","Principes d’utilisation de la version de démonstration ORQ Business."]
} as const
const modules=[
 [Users,"Relation client","Suivez les prochains appels et convertissez un prospect sans ressaisir sa fiche."],
 [ReceiptText,"Devis et factures","Passez du devis accepté à la facture et retrouvez le PDF à chaque étape."],
 [Wallet,"Encaissements","Enregistrez les règlements partiels et repérez les factures à relancer."],
 [Boxes,"Achats et stocks","Contrôlez les quantités livrées et transférez vos produits entre dépôts."],
 [ChartColumn,"Trésorerie","Suivez les entrées, les dépenses et les dettes fournisseurs par période."],
 [Workflow,"Alertes","Recevez dans votre espace les échéances et les produits au seuil d’alerte."]
] as const
const sectors=[
 ["Commerces","Repérez les références à réapprovisionner avant la rupture."],
 ["Sociétés de services","Facturez les prestations du catalogue et suivez les règlements."],
 ["Distributeurs","Rapprochez chaque livraison des quantités commandées, même en plusieurs fois."],
 ["PME","Partagez le travail entre commerce, gestion des stocks et finance."],
 ["Agences","Gardez les prochaines actions et les budgets estimés dans le pipeline."],
 ["Artisans","Préparez un devis qui regroupe vos produits et votre main-d’œuvre."],
 ["Entrepreneurs","Repérez rapidement les clients qui doivent encore vous régler."]
]
const faq=[
 ["Puis-je explorer le logiciel avant de créer un compte ?","Oui. La page Démonstration présente des écrans réels et permet de demander une visite guidée."],
 ["Comment suivre une facture réglée en plusieurs fois ?","Enregistrez chaque paiement depuis la facture. Son solde et votre tableau de bord sont mis à jour."],
 ["Puis-je gérer plusieurs entreprises ?","Oui. Un même compte peut appartenir à plusieurs espaces. Choisissez l’entreprise active dans le menu."],
 ["Est-ce une comptabilité certifiée ?","Les rapports servent au pilotage interne. Faites valider les obligations comptables et fiscales par votre conseil."]
]
function Actions(){return <div className="actions"><a href="/register" className="primary">Créer un compte <ArrowRight/></a><a href="/demo" className="secondary">Explorer la démonstration</a></div>}
export function Content({page}:{page:keyof typeof pages}){
 const [title,accent,description]=pages[page]
 const home=page==="home"
 return <main>
 <section className={"hero "+(home?"heroHome":"")}><h1>{title}{accent&&<><br/><em>{accent}</em></>}</h1><p>{description}</p>
 {home&&<Actions/>}
 {page==="demo"&&process.env.APP_ENV==="development"&&<a href="/login?demo=1" className="primary">Ouvrir la démo locale <ArrowRight/></a>}
 </section>
 {(home||page==="demo"||page==="features")&&<Preview/>}
 {(home||page==="features")&&<section><small>FONCTIONNALITÉS</small><h2>Où en sont vos ventes ?<br/>Et vos encaissements ?</h2>
 <div className="cards">{modules.map(([Icon,t,d])=><article key={t}><Icon/><h3>{t}</h3><p>{d}</p></article>)}</div>
 <div className="steps"><h2>Du devis au paiement</h2>{["Choisissez le client et les articles du devis.","Convertissez le devis accepté en facture.","Enregistrez les paiements et vérifiez le solde."].map((s,i)=><div key={i}><b>0{i+1}</b>{s}</div>)}</div></section>}
 {(home||page==="solutions")&&<section><small>SOLUTIONS</small><h2>Dans votre métier</h2>{sectors.map(([s,d])=><div className="sector" key={s}><h3>{s}</h3><p>{d}</p></div>)}</section>}
 {(home||page==="pricing")&&<section><small>OFFRES</small><h2>Choisissez votre formule</h2><Plans/></section>}
 {home&&<section><h2>Questions fréquentes</h2>{faq.map(([q,r])=><details key={q}><summary>{q}</summary><p>{r}</p></details>)}</section>}
 {page==="about"&&<section className="textpage"><h2>Notre point de départ</h2><p>Une vente peut commencer dans un carnet, se poursuivre dans un tableur et finir sur un relevé bancaire. ORQ Business relie ces étapes pour les petites et moyennes entreprises, avec une première version en français et en dirhams marocains.</p></section>}
 {(page==="contact"||page==="demo")&&<section id="presentation" className="textpage"><h2>{page==="demo"?"Demander une présentation":"Contacter notre équipe"}</h2><Contact demo={page==="demo"}/></section>}
 {page==="privacy"&&<section className="textpage"><h3>Informations traitées</h3><p>ORQ SOLUTIONS utilise les coordonnées des formulaires pour répondre aux demandes. Le service conserve les informations de compte, les données métier saisies et un journal des opérations sensibles. Les cookies de session servent à vous authentifier.</p><h3>Accès aux données</h3><p>Les accès dépendent de vos appartenances et autorisations. La démo locale est partagée. Utilisez uniquement des données fictives. Pour toute question, correction ou demande de suppression, <a href="/contact">contactez notre équipe</a>.</p></section>}
 {page==="terms"&&<section className="textpage"><h3>Accès et responsabilité</h3><p>Réservez votre compte à votre propre usage. N’importez que les informations que vous êtes autorisé à traiter. L’entreprise gère les habilitations de ses collaborateurs.</p><h3>Version de démonstration</h3><p>Les offres sont gérées manuellement, sans facturation automatique. Les indicateurs de pilotage et documents commerciaux doivent être vérifiés avant usage professionnel. La version de démonstration ne garantit pas la conservation des données.</p></section>}
 {!["privacy","terms","contact","demo"].includes(page)&&<section className="cta"><h2>Voyons votre activité ensemble.</h2><a href="/demo#presentation" className="primary">Demander une présentation<ArrowRight/></a></section>}
 </main>
}
