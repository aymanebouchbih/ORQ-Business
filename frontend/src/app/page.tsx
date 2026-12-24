import App from "./App";
export const dynamic = "force-dynamic";
export default function Home(){
  return <App demo={process.env.APP_ENV==="development"}/>;
}
