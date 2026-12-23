import { Miniflare } from 'miniflare'
import { createHash } from 'node:crypto'
export const digest = token => createHash("sha256").update(token).digest("hex")
export async function start(port=0){
 const mf=new Miniflare({port,host:"127.0.0.1",name:"tether",modules:true,scriptPath:"dist/worker.js",
  compatibilityDate:"2025-12-01",bindings:{PC_HASH:digest("a".repeat(64))},
  durableObjects:{ LINK:{className:"Link",useSQLite:true} }})
 const url=await mf.ready
 return {mf,url:"ws://"+url.host}
}
if(process.argv[2]==="serve") console.log((await start(8787)).url)
