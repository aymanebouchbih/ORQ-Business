import {chromium} from "@playwright/test"
import {mkdir} from "node:fs/promises"
const browser=await chromium.launch({channel:"chrome"})
try {
 const page=await browser.newPage({viewport:{width:1440,height:860}})
 await page.goto("http://localhost/login")

 await page.getByText("Explorer la démo",{exact:true}).first().click()
 await page.getByText("Chiffre d’affaires HT").waitFor()
 await page.locator(".bars i").first().waitFor()
 await mkdir("public",{recursive:true})
 for(const [name,label] of [["dashboard","Tableau de bord"],["invoices","Factures"],["clients","Clients"]]){
   await page.getByRole("button",{name:label,exact:true}).first().click()
   if(name!=="dashboard")await page.locator(".record").first().waitFor()
   await page.mouse.move(0,0)
   await page.screenshot({path:"public/"+name+".png"})
 }
}finally{await browser.close()}
