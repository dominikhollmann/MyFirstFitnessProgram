import {DurableObject} from "cloudflare:workers"
import {Ledger} from "./ledger.mjs"
import {generate} from "./service.mjs"

const json=(data,status=200)=>Response.json(data,{status,headers:{"Cache-Control":"no-store"}})
const digest=async value=>Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",
  new TextEncoder().encode(value))),b=>b.toString(16).padStart(2,"0")).join("")

export default {
  async fetch(req,env) {
    const path=new URL(req.url).pathname
    if (req.method!=="POST" || !["/pair","/coach","/budget"].includes(path)) return json({},404)
    if (!/^Bearer [A-Za-z0-9_-]{32,128}$/.test(req.headers.get("authorization")||"")) return json({},401)
    const length=Number(req.headers.get("content-length"))
    if (!length || length>196608) return json({},413)
    return env.OWNER.get(env.OWNER.idFromName("personal")).fetch(req)
  }
}

export class CoachOwner extends DurableObject {
  constructor(ctx,env) {
    super(ctx,env)
    this.ledger=new Ledger(ctx.storage)
  }
  async fetch(req) {
    const path=new URL(req.url).pathname
    const secret=req.headers.get("authorization").slice(7)
    const hash=await digest(secret)
    const kv=this.ctx.storage.kv
    if (path==="/pair") {
      if (!this.env.PAIR_CODE || hash!==await digest(this.env.PAIR_CODE)) return json({},401)
      const token=crypto.randomUUID().replaceAll("-","")+crypto.randomUUID().replaceAll("-","")
      const key=await digest(token)
      // No await between checking the one-time code and replacing the paired device.
      if (kv.get("used:"+hash)) return json({},409)
      this.ctx.storage.transactionSync(()=>{
        kv.put("used:"+hash,true)
        kv.put("device",key)
      })
      return json({token,budget:this.ledger.status()})
    }
    if (hash!==kv.get("device")) return json({},401)
    if (path==="/budget") return json({budget:this.ledger.status()})
    const data=await req.json().catch(()=>null)
    if (!data) return json({},400)
    const result=await generate(data,this.ledger,this.env)
    return json(result.data,result.status)
  }
}
