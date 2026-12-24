import App from "../../App"
export const dynamic="force-dynamic"
export default function Page(){return <App initial="register" demo={process.env.APP_ENV==="development"}/>}
