import {cost, rates} from "./ledger.mjs"
import {instructions,format,swimInstructions} from "./format.mjs"

export async function generate(body,ledger,env,request=(url,options)=>fetch(url,options)) {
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
  const input={model,instructions:context.offlineSwim===true ? instructions+swimInstructions : instructions,input:JSON.stringify({context,kind,message})}
  let stage="count"
  let failure
  async function post(path,payload) {
    const response=await request("https://api.openai.com/v1/responses"+path,{
      method:"POST",headers:{Authorization:"Bearer "+env.OPENAI_API_KEY,"Content-Type":"application/json"},
      redirect:"manual",body:JSON.stringify(payload),signal:AbortSignal.timeout(90000)
    })
    if (!response.ok) {
      // Never forward the provider's raw error. It may echo credentials or prompts.
      const error=(await response.json().catch(()=>null))?.error
      const known=["invalid_api_key","insufficient_quota","model_not_found","rate_limit_exceeded","unsupported_parameter","invalid_value","invalid_request_error","insufficient_permissions","invalid_json_schema"]
      const missing=String(error?.message??"").match(/Missing scopes?:\s*(api\.responses\.(?:read|write))\b/i)?.[1]
      failure={status:response.status,code:known.find(code=>code===error?.code),missing}
      throw new Error("OpenAI request failed")
    }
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
    stage="response"
    const reply=await post("",{...input,store:false,text:{format},service_tier:"default",
      reasoning:{effort:"none"},max_output_tokens:maxOutput})
    ledger.finish(id,cost(model,reply.usage.input_tokens,reply.usage.output_tokens))
    if (reply.status!=="completed") return result(502)
    const raw=reply.output.find(item=>item.type==="message").content.find(c=>c.type==="output_text").text
    const answer=JSON.parse(raw)
    if (!answer.message?.trim() || !Array.isArray(answer.upsert) || !Array.isArray(answer.remove)) return result(502)
    return result(200,{answer})
  } catch (e) {
    const category=["TypeError","SyntaxError","TimeoutError","ReferenceError","RangeError"].find(k=>e.name===k)
    const hint=["Illegal invocation","AbortSignal","redirect","network","fetch","JSON","header","not a function","not defined","timed out","internal error"].find(k=>String(e.message).includes(k))
    return result(502,{stage,failure,category,hint})
  }
}
