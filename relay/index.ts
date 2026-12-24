interface Env { LINK: DurableObjectNamespace; PC_HASH:string }
const deny = (status=403) => new Response(null,{status})
const encoder = new TextEncoder()
async function hash(value:string) {
  const bytes = new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(value)))
  return Array.from(bytes,b=>b.toString(16).padStart(2,"0")).join("")
}
export default {
  fetch(req: Request, env:Env) {
    const path = new URL(req.url).pathname
    if(path==="/health") return new Response("Tether/1")
    if(req.headers.get("Upgrade")?.toLowerCase()!=="websocket" ||
       !["/pc","/phone"].includes(path) || req.headers.has("Origin")) return deny(400)
    return env.LINK.get(env.LINK.idFromName("owner")).fetch(req)
  }
}
type State = {role:string, phone:string, start:number,count:number,fast:boolean,total:number}
export class Link {
  constructor(private ctx:DurableObjectState,private env:Env){}
  socket(role:string) {
    return this.ctx.getWebSockets(role).find(s=>s.readyState===1)
  }
  async fetch(req:Request) {
    const role = new URL(req.url).pathname.slice(1)
    const token = req.headers.get("Authorization") || ""
    if(!/^Bearer [a-f0-9]{64}$/.test(token))return deny()
    const digest=await hash(token.slice(7))
    const pc=this.socket("pc")
    const phone=req.headers.get("X-Phone") || ""
    if(role==="pc"){
      if(digest!==this.env.PC_HASH || !/^[a-f0-9]{64}$/.test(phone))return deny()
      this.socket("phone")?.close(4001,"PC changed")
      pc?.close(4002)
    }else{
      if(!pc)return deny(503)
      if(digest!==pc.deserializeAttachment().phone)return deny()
      if(this.socket("phone"))return deny(409)
    }
    const [client, server] = Object.values(new WebSocketPair())
    this.ctx.acceptWebSocket(server,[role])
    server.serializeAttachment({role,phone,start:Date.now(),count:0,fast:role==="pc"?req.headers.get("X-Tether")==="4":pc!.deserializeAttachment().fast===true,total:0})
    if(role==="phone")pc!.send(new Uint8Array([1]))
    return new Response(null,{status:101,webSocket:client})
  }
  webSocketMessage(ws: WebSocket, data:ArrayBuffer|string){
    const state:State=ws.deserializeAttachment()
    const pc=state.role==="pc"
    if(this.socket(state.role)!==ws)return
    if(Date.now()-state.start>=10000){state.count=0;state.total=0;state.start=Date.now()}
    if(typeof data==="string" || !data.byteLength || data.byteLength>(pc||state.fast?65535:2048) ||
        ++state.count>(state.fast?1400:pc?120:24) || (state.total=(state.total||0)+data.byteLength)>64*1024*1024){ws.close(4003);return}
    ws.serializeAttachment(state)
    if(pc && data.byteLength===1){
      if(new Uint8Array(data)[0]===2)this.socket("phone")?.close(4004)
      return
    }
    if(data.byteLength<16){ws.close(4003);return}
    this.socket(pc?"phone":"pc")?.send(data)
  }
  webSocketClose(ws:WebSocket){
    const role=ws.deserializeAttachment().role
    if(this.socket(role) && this.socket(role)!==ws)return
    if(role==="pc")this.socket("phone")?.close(4001,"PC offline")
    else this.socket("pc")?.send(new Uint8Array([2]))
  }
  webSocketError(ws:WebSocket){ this.webSocketClose(ws) }
}
