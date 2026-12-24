import {defineConfig} from "@playwright/test"
export default defineConfig({
 testDir:"tests",workers:1,timeout:90000,
 use:{baseURL:process.env.APP_URL||"http://localhost",channel:process.env.CI?undefined:"chrome",locale:"fr-FR"}
})
