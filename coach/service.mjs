import {cost, rates} from "./ledger.mjs"
import {instructions,format} from "./format.mjs"

export async function generate(body,ledger,env,request=fetch) {
  const {id,kind,context,message}=body
  const result=(status,extra={})=>({status,data:{...extra,budget:ledger.status()}})
  if (!/^[a-zA-Z0-9_-]{8,80}$/.test(id) || typeof id!=="string" ||
      !["chat","plan","week"].includes(kind) || typeof message!=="string" ||
      !message.trim() || message.length>4000 || !context || typeof context!=="object") return result(400)
  if (ledger.seen(id)) return result(409)
  const model=kind==="chat" ? env.CHAT_MODEL : env.PLAN_MODEL
  if (!rates.has(model) || !env.OPENAI_API_KEY) return result(503)
  const maxOutput=kind==="chat" ? 2800 : 6500
  if (ledger.status().remaining<cost(model,0,maxOutput)) return result(402)
  const input={model,instructions,input:JSON.stringify({context,kind,message})}
  async function post(path,payload) {
    const response=await request("https://api.openai.com/v1/responses"+path,{
      method:"POST",headers:{Authorization:"Bearer "+env.OPENAI_API_KEY,"Content-Type":"application/json"},
      redirect:"error",body:JSON.stringify(payload),signal:AbortSignal.timeout(90000)
    })
    if (!response.ok) throw new Error("OpenAI request failed")
    return response.json()
  }
  try {
    const count=await post("/input_tokens",input)
    if (!Number.isSafeInteger(count.input_tokens) || count.input_tokens<=0) return result(502)
    // Counting omits text.format. Reserve one token per schema byte plus framing margin.
    const maxInput=count.input_tokens+new TextEncoder().encode(JSON.stringify(format)).length+1024
    if (maxInput>64000) return result(413)
    const reservation=ledger.reserve(id,cost(model,maxInput,maxOutput))
    if (reservation!==200) return result(reservation)
    const reply=await post("",{...input,store:false,text:{format},service_tier:"default",
      reasoning:{effort:"none"},max_output_tokens:maxOutput})
    ledger.finish(id,cost(model,reply.usage.input_tokens,reply.usage.output_tokens))
    if (reply.status!=="completed") return result(502)
    const raw=reply.output.find(item=>item.type==="message").content.find(c=>c.type==="output_text").text
    const answer=JSON.parse(raw)
    if (!answer.message?.trim() || !Array.isArray(answer.upsert) || !Array.isArray(answer.remove)) return result(502)
    return result(200,{answer})
  } catch {
    return result(502)
  }
}
