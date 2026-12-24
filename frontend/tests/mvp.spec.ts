import {test,expect,Page} from "@playwright/test"
import {randomUUID} from "node:crypto"

const button=(p:Page,name:string)=>p.getByRole("button",{name,exact:true}).first()
async function noOverflow(page:Page){
 expect(await page.evaluate(()=>document.documentElement.scrollWidth-innerWidth)).toBeLessThanOrEqual(1)
}
test("Démo, affichage et navigation",async({page})=>{
 const errors:string[]=[]
 page.on("pageerror",e=>errors.push(e.message))
 await page.goto("/")
 const widths=[375,390,768,1024,1440,1920]
 for(const width of widths){
   await page.setViewportSize({width,height:900})
   await expect(button(page,"Explorer la démo")).toBeVisible()
   await noOverflow(page)
 }
 await page.screenshot({path:"test-results/login.png"})
 await button(page,"Explorer la démo").click()
 await expect(page.getByText("Chiffre d’affaires HT")).toBeVisible({timeout:15000})
 for(const width of widths){
   await page.setViewportSize({width,height:900})
   await noOverflow(page)
   await button(page,"Nouveau devis").click()
   await expect(page.getByRole("dialog")).toBeVisible()
   expect(await page.locator("dialog").evaluate(d=>d.scrollWidth-d.clientWidth)).toBeLessThanOrEqual(1)
   await button(page,"Fermer").click()
   if(width<901) await button(page,"Menu").click()
   await button(page,"Factures").click()
   await expect(page.getByText("FAC-6",{exact:false}).first()).toBeVisible()
   await noOverflow(page)
   if(width<901)await button(page,"Menu").click()
   await button(page,"Tableau de bord").click()
 }
 await page.setViewportSize({width:1440,height:930})
 await page.screenshot({path:"test-results/dashboard.png"})
 await page.getByLabel("Entreprise active").selectOption({label:"Riad Design"})
 await expect(page.getByLabel("Entreprise active").locator("option:checked")).toHaveText("Riad Design")
 await button(page,"Déconnexion").click()
 await expect(button(page,"Se connecter")).toBeVisible()
 expect(errors).toEqual([])
})

test("Inscription, vérification Mailpit et vente",async({page,request})=>{
 const email=randomUUID()+"@example.test",password=randomUUID()
 await page.goto("/")
 await button(page,"Créer un compte").click()
 const fill=(name:string,value:string)=>page.locator('[name="'+name+'"]').fill(value)
 const save=()=>button(page,"Enregistrer").click()
 await fill("name","QA Studio")
 await fill("email",email)
 await fill("password",password)
 await button(page,"Créer un compte").click()
 await expect(page.getByRole("status")).toBeVisible({timeout:15000})
 const mail=process.env.MAILPIT_URL||"http://127.0.0.1:8025"
 async function follow(purpose:string){
   const list=await (await request.get(mail+"/api/v1/search?query="+encodeURIComponent("to:"+email+" subject:"+purpose))).json()
   const detail=await (await request.get(mail+"/api/v1/message/"+list.messages[0].ID)).json()
   const code=detail.Text.split("#"+purpose+"=")[1].trim()
   await page.goto("/#"+purpose+"="+code)
   await page.reload()
 }
 await follow("verify")
 await button(page,"Vérifier mon adresse").click()
 await fill("email",email)
 await fill("password",password)
 await button(page,"Se connecter").click()
 await button(page,"Clients").click()
 await button(page,"Nouveau client").click()
 await fill("name","Client QA")
 await save()
 await expect(page.getByText("Client QA",{exact:true})).toBeVisible()
 await button(page,"Catalogue").click()
 await button(page,"Nouvel article").click()
 await fill("name","Article QA")
 await fill("sku","Q1")
 await fill("price","100")
 await save()
 await expect(page.getByText("Article QA",{exact:true})).toBeVisible()
 await button(page,"Devis").click()
 await button(page,"Nouveau devis").click()
 await page.locator('[name=customer]').selectOption({index:1})
 await page.locator('[name=product]').selectOption({index:1})
 await save()
 page.on("dialog",d=>d.accept())
 for(const action of ["Marquer envoyé","Accepter","Convertir en facture","Encaisser"])await button(page,action).click()
 await fill("amount","20")
 await save()
 await expect(page.getByText("Partielle",{exact:true})).toBeVisible()
 await button(page,"Encaisser").click()
 await save()
 await expect(page.getByText("Payée",{exact:true})).toBeVisible()
 await button(page,"Tableau de bord").click()
 await expect(page.getByText("120,00 MAD",{exact:true})).toBeVisible()
})

test("Réinitialisation, invitation et droits de lecture",async({browser,request})=>{
 const origin=process.env.APP_URL||"http://localhost"
 const headers={Origin:origin,"X-ORQ":"1"}
 const mail=process.env.MAILPIT_URL||"http://127.0.0.1:8025"
 async function token(email:string,purpose:string){
   const list=await (await request.get(mail+"/api/v1/search?query="+encodeURIComponent("to:"+email+" subject:"+purpose))).json()
   const detail=await (await request.get(mail+"/api/v1/message/"+list.messages[0].ID)).json()
   return detail.Text.split("#"+purpose+"=")[1].trim()
 }
 async function register(){
   const ctx=await browser.newContext({baseURL:origin})
   const post=(path:string,data:object)=>ctx.request.post("/api/v1/"+path,{data,headers})
   const email=randomUUID()+"@example.test",password=randomUUID()
   expect((await post("auth/register",{name:"Test",email,password})).status()).toBe(200)
   expect((await post("auth/verify",{code:await token(email,"verify")})).status()).toBe(200)
   expect((await post("auth/login",{email,password})).status()).toBe(200)
   return {ctx,post,email}
 }
 const owner=await register(),viewer=await register()
 const me=await (await owner.ctx.request.get("/api/v1/users/me")).json()
 expect((await owner.post("organizations/invite",{email:viewer.email,role:"VIEWER"})).status()).toBe(200)
 const code=await token(viewer.email,"invite")
 expect((await owner.post("organizations/join",{code})).status()).toBe(403)
 expect((await viewer.post("organizations/join",{code})).status()).toBe(200)
 expect((await viewer.post("organizations/"+me.actor.tenant+"/select",{})).status()).toBe(200)
 expect((await viewer.post("customers",{name:"Interdit"})).status()).toBe(403)
 expect((await viewer.post("auth/forgot",{email:viewer.email})).status()).toBe(200)
 const reset=await token(viewer.email,"reset"),password=randomUUID()
 expect((await viewer.post("auth/reset",{code:reset,password})).status()).toBe(200)
 expect((await viewer.ctx.request.get("/api/v1/users/me")).status()).toBe(401)
 expect((await viewer.post("auth/reset",{code:reset,password})).status()).toBe(400)
 expect((await viewer.post("auth/login",{email:viewer.email,password})).status()).toBe(200)
 await viewer.ctx.close()
 await owner.ctx.close()
})
