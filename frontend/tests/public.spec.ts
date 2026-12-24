import {expect,test} from "@playwright/test"
test("Site, tarifs, demandes et séparation des accès",async({page,request})=>{
 await page.goto("/")
 await expect(page.getByRole("heading",{level:1})).toContainText("Toute votre entreprise.")
 for(const width of [375,390,768,1024,1440,1920]){
   await page.setViewportSize({width,height:900})
   expect(await page.evaluate(()=>document.documentElement.scrollWidth-innerWidth)).toBeLessThanOrEqual(1)
   await expect(page.getByRole("link",{name:"Connexion",exact:true})).toBeVisible()
   if(width>=1024)await expect(page.locator("header a.primary")).toHaveCSS("background-color","rgb(101, 88, 245)")
   if(width===375||width===1440)await page.screenshot({path:"test-results/site-"+width+".png"})
 }
 await page.getByRole("button",{name:"Clients",exact:true}).click()
 await expect(page.locator(".preview img")).toHaveAttribute("src","/clients.png")
 await expect.poll(()=>page.locator(".preview img").evaluate((el:HTMLImageElement)=>el.naturalWidth)).toBe(1440)
 for(const name of ["features","solutions","pricing","demo","about","contact","terms","privacy"]){
    const response=await page.goto("/"+name)
    expect(response?.status()).toBe(200)
    await expect(page.locator("link[rel=canonical]")).toHaveAttribute("href",new RegExp("/"+name+"$"))
    if(name==="pricing")await expect(page.getByRole("link",{name:"Choisir Starter"})).toBeVisible()
    if(name==="contact"||name==="demo"){
       await page.locator("input[name=name]").fill("Test local")
       await page.locator("input[name=email]").fill("commercial@example.test")
       await page.locator("textarea").fill("Demande de présentation fictive.")
       await page.locator("form button").click()
       await expect(page.getByRole("status")).toBeVisible()
    }
 }
 for(const name of ["robots.txt","sitemap.xml","api/v1/public/plans"])expect((await request.get("/"+name)).status()).toBe(200)
 await page.goto("/admin")
 await expect(page.getByRole("heading",{name:"Console plateforme"})).toBeVisible()
 expect((await request.get("/api/v1/admin/users")).status()).toBe(401)
 await page.goto("/app")
 await expect(page).toHaveURL(/\/login$/)
})
