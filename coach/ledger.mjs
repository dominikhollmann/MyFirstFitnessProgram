// Integer nano-USD, standard text rates. No tools, priority or automatic model fallbacks.
export const rates = new Map([
  ["gpt-5.4-mini", [750, 4500]],
  ["gpt-5.4", [2500, 15000]]
])
export const limit = 3_000_000_000
export function month(now = new Date()) {
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone:"Europe/Berlin", year:"numeric", month:"2-digit"
  }).formatToParts(now)
  return parts.find(x=>x.type==="year").value+"-"+parts.find(x=>x.type==="month").value
}
export function cost(model,input,output) {
  const price = rates.get(model)
  if (!price || ![input,output].every(x=>Number.isSafeInteger(x) && x>=0 && x<=200000))
    throw new Error("Unpriced request")
  return price[0]*input + price[1]*output
}

export class Ledger {
  constructor(storage) {
    this.storage = storage
    this.sql = storage.sql
    this.sql.exec("CREATE TABLE IF NOT EXISTS calls (id TEXT PRIMARY KEY, period TEXT, amount INTEGER, pending INTEGER)")
    this.sql.exec("CREATE INDEX IF NOT EXISTS by_month ON calls(period)")
  }
  status(period=month()) {
    const [row]=this.sql.exec("SELECT COALESCE(SUM(amount),0) AS total, COALESCE(SUM(amount*pending),0) AS held FROM calls WHERE period=?",period)
    return {period,limit,spent:row.total-row.held,held:row.held,remaining:limit-row.total}
  }
  seen(id) {
    return [...this.sql.exec("SELECT 1 FROM calls WHERE id=?",id)].length>0
  }
  reserve(id, amount, period=month()) {
    return this.storage.transactionSync(()=>{
      if (this.seen(id)) return 409
      if (!Number.isSafeInteger(amount) || amount<=0 || this.status(period).remaining<amount) return 402
      this.sql.exec("INSERT INTO calls VALUES(?,?,?,1)",id,period,amount)
      return 200
    })
  }
  finish(id,actual) {
    // A missing usage report leaves the entire hold in place.
    if (!Number.isSafeInteger(actual) || actual<0) throw new Error("Invalid usage")
    this.sql.exec("UPDATE calls SET amount=?,pending=0 WHERE id=? AND pending=1",actual,id)
  }
}
