import {useState} from "react"
import {Plus,Trash2} from "lucide-react"
import {Row,day,money} from "./api"

export default function Editor({kind,edit,customers,products,bills}:{kind:string;edit:Row;customers:Row[];products:Row[];bills:Row[]}){
 const [lines,set]=useState([0])
 const [sale,select]=useState(edit.id||"")
 const bill=bills.find(r=>r.id===sale)
 const name=<label>Nom<input required name="name" maxLength={120} defaultValue={edit.name}/></label>
 const email=<label>Adresse e-mail<input type="email" name="email" required={kind==="invite"} defaultValue={edit.email}/></label>
 if(kind==="join")return <p>Rejoindre l’entreprise avec votre compte actuel ?</p>
 if(kind==="invite")return <>{email}<label>Rôle<select name="role"><option value="VIEWER">Lecture</option><option value="COMMERCIAL">Commercial</option><option value="ACCOUNTANT">Comptable</option><option value="INVENTORY">Gestion des stocks</option><option value="ADMIN">Administrateur</option></select></label></>
 if(kind==="customers")return <>{name}{email}<label>Téléphone<input name="phone" type="tel" defaultValue={edit.phone}/></label><label>ICE<input name="ice" inputMode="numeric" pattern="[0-9]{15}" placeholder="15 chiffres" defaultValue={edit.ice}/></label><label>Notes<textarea name="notes" maxLength={2000} defaultValue={edit.notes}/></label></>
 if(kind==="products")return <>{name}<label>Type<select name="kind" defaultValue={edit.kind}><option>Produit</option><option>Service</option></select></label><label>Référence SKU<input required name="sku" maxLength={40} defaultValue={edit.sku}/></label><label>Prix HT (MAD)<input required type="number" name="price" min="0" step=".01" defaultValue={edit.price}/></label><label>TVA (%)<input required type="number" name="tax" min="0" max="100" step=".01" defaultValue={edit.tax||20}/></label></>
 if(kind==="payments")return <><label>Facture<select required name="sale" value={sale} onChange={e=>select(e.target.value)}><option value="">Sélectionner</option>{bills.filter(r=>r.status!=="Payée").map(r=><option key={r.id} value={r.id}>FAC-{r.serial} · {r.customer_name} · {money(r.balance)}</option>)}</select></label>
 <label>Montant (MAD)<input key={sale} type="number" required name="amount" min=".01" max={bill?.balance} step=".01" defaultValue={bill?.balance}/></label>
 <label>Mode de paiement<select name="method"><option>Virement</option><option>Espèces</option><option>Carte</option><option>Chèque</option></select></label></>
 if(kind!=="quotes"&&kind!=="invoices")return name
 return <>
 <label>Client<select name="customer" required><option value="">{customers.length?"Sélectionner":"Ajoutez un client depuis Clients"}</option>{customers.map(r=><option key={r.id} value={r.id}>{r.name}</option>)}</select></label>
 <label>{kind==="quotes"?"Valable jusqu’au":"Échéance"}<input type="date" required name="due" defaultValue={day(30)} min={day()}/></label>
 {lines.map(n=><fieldset key={n}>
 <label>Article<select required name="product"><option value="">{products.length?"Sélectionner":"Ajoutez un article au catalogue"}</option>{products.map(r=><option key={r.id} value={r.id}>{r.name} · {money(r.price)} HT · TVA {r.tax}%</option>)}</select></label>
 <div className="tools"><label>Quantité<input required name="quantity" type="number" min=".001" step=".001" defaultValue="1"/></label><label>Remise (%)<input required name="discount" type="number" min="0" max="100" step=".01" defaultValue="0"/></label>{lines.length>1&&<button type="button" className="icon" aria-label="Retirer" onClick={()=>set(lines.filter(k=>k!==n))}><Trash2/></button>}</div>
 </fieldset>)}
 {lines.length<40&&<button type="button" className="link" onClick={()=>set([...lines,Math.max(...lines)+1])}><Plus/>Ajouter une ligne</button>}
 <label>Conditions<textarea name="terms" maxLength={500}/></label>
 </>
}
