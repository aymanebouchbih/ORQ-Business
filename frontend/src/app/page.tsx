export const dynamic = "force-dynamic";
export default async function Home() {
  const health = await fetch("http://backend:8080/api/v1/health",{cache:"no-store"}).then(r=>r.ok).catch(()=>false);
  return <main className="grid min-h-screen place-content-center text-center gap-3">
    <h1 className="text-4xl font-bold">ORQ Business</h1>
    <p>{health?"Service disponible":"Service indisponible"}</p>
  </main>
}
