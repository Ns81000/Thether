import test from 'node:test'
import assert from 'node:assert/strict'
import { once } from 'node:events'
import WebSocket from 'ws'
import { start,digest } from './local.mjs'
test("only an authenticated pair can exchange bounded binary messages",async t=>{
 const {mf,url}=await start()
 t.after(()=>mf.dispose())
 async function connect(role,key){
  const ws=new WebSocket(url+'/'+role,{headers:{Authorization:'Bearer '+key.repeat(64),'X-Phone':digest('b'.repeat(64))}})
  await once(ws,'open')
  return ws
 }
 await assert.rejects(connect("phone","b"),/503/)
 await assert.rejects(connect("pc","b"),/403/)
 const pc=await connect("pc","a")
 await assert.rejects(connect("phone","a"),/403/)
 const ready=once(pc,"message")
 const phone=await connect("phone","b")
 assert.equal((await ready)[0][0],1)
 await assert.rejects(connect("phone","b"),/409/)
 for(const [a,b] of [[pc,phone],[phone,pc]]){
  const received=once(b,'message')
  a.send(Buffer.alloc(24,7))
  assert.deepEqual((await received)[0],Buffer.alloc(24,7))
 }
 phone.send(Buffer.alloc(2049))
 assert.equal((await once(phone,"close"))[0],4003)
 pc.close()
})

test("PC replacement revokes the old route, disconnects the phone and drops offline traffic",async t=>{
 const {mf,url}=await start()
 t.after(()=>mf.dispose())
 async function join(role,secret,phone='b'){
   const ws=new WebSocket(url+'/'+role,{headers:{Authorization:'Bearer '+secret.repeat(64),'X-Phone':digest(phone.repeat(64))}})
   await once(ws,'open')
   return ws
 }
 const pc=await join('pc','a')
 pc.send(Buffer.alloc(20))
 const phone=await join('phone','b')
 const closed=once(phone,'close')
 const next=await join('pc','a','c')
 assert.equal((await closed)[0],4001)
 await assert.rejects(join('phone','b'),/403/)
 const fresh=await join('phone','c')
 const blocked=once(fresh,'close')
 for(let i=0;i<25;i++)fresh.send(Buffer.alloc(40))
 assert.equal((await blocked)[0],4003)
 next.close()
})

test("upgraded pair supports bounded file and status bursts",async t=>{
 const {mf,url}=await start()
 t.after(()=>mf.dispose())
 const pc=new WebSocket(url+'/pc',{headers:{Authorization:'Bearer '+'a'.repeat(64),'X-Phone':digest('b'.repeat(64)),'X-Tether':'4'}})
 await once(pc,'open')
 const phone=new WebSocket(url+'/phone',{headers:{Authorization:'Bearer '+'b'.repeat(64)}})
 await once(phone,'open')
 const done=new Promise(resolve=>pc.on('message',b=>{if(b.length===64000)resolve()}))
 for(let i=0;i<50;i++)phone.send(Buffer.alloc(45))
 phone.send(Buffer.alloc(64000))
 await done
 const closed=once(phone,'close')
 phone.send(Buffer.alloc(65536))
 assert.equal((await closed)[0],4003)
 pc.close()
})
