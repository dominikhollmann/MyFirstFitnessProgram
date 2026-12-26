import {test} from "node:test"
import assert from "node:assert/strict"
import {DatabaseSync} from "node:sqlite"
import {Ledger,month,limit,cost} from "../ledger.mjs"
import {generate} from "../service.mjs"

function ledger() {
  const db=new DatabaseSync(":memory:")
  return new Ledger({sql:{exec:(sql,...values)=>db.prepare(sql).all(...values)},
    transactionSync:fn=>{db.exec("BEGIN");try {return fn()} finally {db.exec("COMMIT")}}})
}
const env={CHAT_MODEL:"gpt-5.4-mini",PLAN_MODEL:"gpt-5.4",OPENAI_API_KEY:"fake"}
const job={id:"test-job-1",kind:"chat",message:"Hilfe",context:{}}
const answer={message:"Wie viel Zeit hast du?",upsert:[],remove:[],goal:null}
function provider(calls) {
  return async (url,opt)=>{
    const body=JSON.parse(opt.body)
    calls.push(body)
    return {ok:true,json:async()=>url.endsWith("/input_tokens")?{input_tokens:8000}:{
      status:"completed",usage:{input_tokens:8100,output_tokens:2000},
      output:[{type:"message",content:[{type:"output_text",text:JSON.stringify(answer)}]}]}}
  }
}
test("Berlin month boundary, no reuse across months",()=>{
  assert.equal(month(new Date("2026-03-31T22:00Z")),"2026-04")
  assert.equal(month(new Date("2026-12-31T22:59Z")),"2026-12")
  const l=ledger()
  assert.equal(l.reserve("a",limit,"2026-01"),200)
  assert.equal(l.reserve("a",1,"2026-02"),409)
  assert.equal(l.status("2026-02").remaining,limit)
})
test("bill actual tokens, count once, enforce store false",async()=>{
  const l=ledger(), calls=[]
  const result=await generate(job,l,env,provider(calls))
  assert.deepEqual(result.data.answer,answer)
  assert.equal(result.data.budget.spent,15075000)
  assert.equal(calls[0].input,calls[1].input)
  assert.equal(calls[1].store,false)
  assert.equal(calls[1].text.format.strict,true)
  assert.equal((await generate(job,l,env,provider(calls))).status,409)
  assert.equal(calls.length,2)
})
test("two simultaneous requests cannot both use the same remaining budget",async()=>{
  const l=ledger(), calls=[]
  l.reserve("previous",limit-25_000_000)
  const results=await Promise.all([job,{...job,id:"test-job-2"}].map(j=>generate(j,l,env,provider(calls))))
  assert.deepEqual(results.map(r=>r.status).sort(),[200,402])
  assert.equal(calls.filter(c=>c.store===false).length,1)
  assert.ok(l.status().remaining>=0)
})
test("duplicate simultaneous job makes only one paid call",async()=>{
  const l=ledger(), calls=[]
  await Promise.all([job,job].map(j=>generate(j,l,env,provider(calls))))
  assert.equal(calls.filter(c=>c.store===false).length,1)
})
test("unknown usage stays held and prevents a second generation",async()=>{
  const l=ledger(),calls=[]
  const failed=await generate({...job,kind:"week"},l,env,async(url,o)=>{
    if(url.endsWith("/input_tokens")) return provider(calls)(url,o)
    throw Error()
  })
  assert.equal(failed.status,502)
  assert.ok(l.status().held>=cost(env.PLAN_MODEL,8000,6500))
  assert.equal((await generate(job,l,env,provider(calls))).status,409)
})
test("unpriced model and exhausted budget block outbound requests",async()=>{
  const l=ledger(),calls=[]
  assert.equal((await generate(job,l,{...env,CHAT_MODEL:"unknown"},provider(calls))).status,503)
  l.reserve("all",limit)
  assert.equal((await generate(job,l,env,provider(calls))).status,402)
  assert.equal(calls.length,0)
})

test("Cloudflare-compatible redirect handling and sanitized provider errors",async()=>{
  const l=ledger()
  let redirect
  const result=await generate(job,l,env,async(_url,options)=>{
    redirect=options.redirect
    return {ok:false,status:403,json:async()=>({error:{
      message:"Missing scopes: api.responses.write. Private details",code:"insufficient_permissions"
    }})}
  })
  assert.equal(redirect,"manual")
  assert.equal(result.status,502)
  assert.equal(result.data.stage,"count")
  assert.equal(result.data.failure.status,403)
  assert.equal(result.data.failure.missing,"api.responses.write")
  assert.ok(!JSON.stringify(result).includes("Private details"))
  assert.equal(l.status().remaining,limit)
})

test("offline swimming is only offered to compatible clients",async()=>{
  for (const enabled of [false,true]) {
    const calls=[]
    await generate({...job,context:enabled?{offlineSwim:true}:{}},ledger(),env,provider(calls))
    assert.equal(calls.length,2)
    for (const call of calls) assert.equal(call.instructions.includes("steps=[]"),enabled)
  }
})
