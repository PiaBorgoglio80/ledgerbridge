"use strict";
const $ = id => document.getElementById(id);
const buttons = [...document.querySelectorAll("[data-step]")];
let step=0,session=null,kyc=null,account=null,transferKey=null,locked=false,depositKey=null;
const money=cents=>new Intl.NumberFormat("en-US",{style:"currency",currency:"USD"}).format(cents/100);
const uid=()=>crypto.randomUUID();
function log(method,path,status,data){
  const item=document.createElement("article");item.className="request";
  const header=document.createElement("header"), action=document.createElement("span"), code=document.createElement("span");
  action.textContent=method+" "+path;code.textContent=String(status);header.append(action,code);
  const text=document.createElement("pre");text.textContent=JSON.stringify(data,null,2);
  item.append(header,text);$("activity").prepend(item);
}
async function request(method,path,role=null,body=null,key=null){
  const headers={Accept:"application/json"};
  if(role)headers.Authorization="Bearer "+session[role].token.accessToken;
  if(body!==null)headers["Content-Type"]="application/json";
  if(key)headers["Idempotency-Key"]=key;
  const response=await fetch(path,{method,headers,body:body===null?undefined:JSON.stringify(body),cache:"no-store"});
  const raw=await response.text();let data;
  try{data=raw?JSON.parse(raw):{};}catch{data={message:"Unexpected response"};}
  log(method,path,response.status,path==="/api/demo/sessions"&&response.ok?{workspaceId:data.workspaceId,expiresAt:data.expiresAt,roles:["CUSTOMER","REVIEWER","RECIPIENT"]}:data);
  if(!response.ok)throw new Error(data.message||data.code||"Request failed ("+response.status+")");
  return data;
}
function sync(){
  buttons.forEach((button,i)=>{button.disabled=locked||i!==step;button.closest("li").classList.toggle("done",i<step);});
  $("progress").textContent=step+" / 8";
  for(const id of ["reset","copycustomer","copyreviewer"])$(id).disabled=locked||!session;
}
async function balances(){
  const owner=await request("GET","/api/accounts","customer");
  const recipient=await request("GET","/api/accounts","recipient");
  $("customer-balance").textContent=owner.length?money(owner[0].balanceMinor):"—";
  $("customer-state").textContent=owner.length?"USD · simulated":"Not opened";
  $("recipient-balance").textContent=money(recipient[0].balanceMinor);
  $("recipient-state").textContent="USD · simulated";
}
async function run(i){
  if(locked||step!==i)return;
  locked=true;sync();$("message").textContent="Calling the live API…";
  try{
    switch(i){
      case 0:
        session=await request("POST","/api/demo/sessions");
        // Keep tokens in memory only; restarting or refreshing drops them.
        await balances();
        depositKey=uid();transferKey=uid();
        break;
      case 1: kyc=await request("POST","/api/kyc/submissions","customer",{reference:"DEMO-IDENTITY"});break;
      case 2: kyc=await request("POST","/api/kyc/reviews/"+kyc.id+"/decision","reviewer",{decision:"APPROVED",expectedVersion:kyc.version});break;
      case 3: account=await request("POST","/api/accounts","customer");$("customer-balance").textContent=money(account.balanceMinor);$("customer-state").textContent="USD · simulated";break;
      case 4: await request("POST","/api/accounts/"+account.id+"/deposits","customer",{amountMinor:25000},depositKey);await balances();break;
      case 5: await request("POST","/api/accounts/"+account.id+"/transfers","customer",{destinationAccountId:session.recipientAccountId,amountMinor:7500},transferKey);await balances();break;
      case 6: {
        const replay=await request("POST","/api/accounts/"+account.id+"/transfers","customer",{destinationAccountId:session.recipientAccountId,amountMinor:7500},transferKey);
        if(!replay.replayed)throw new Error("Replay was not recognized");
        await balances();break;
      }
      case 7: {
        const result=await request("GET","/api/reconciliation","reviewer");
        const trail=await request("GET","/api/audit","reviewer");
        $("reconcile-state").textContent=result.balanced?"Balanced":"Mismatch";
        $("reconcile-detail").textContent=result.postingCount+" postings · "+result.mismatchedAccounts+" mismatched accounts";
        $("audit").replaceChildren(...trail.map(row=>{const p=document.createElement("p");p.textContent=row.action+" · "+row.detail;return p;}));
        if(!result.balanced)throw new Error("Reconciliation mismatch");
        break;
      }
    }
    step++;$("message").textContent=step===8?"Walkthrough complete. The ledger is balanced.":"Step completed. Continue to the next operation.";
  }catch(error){$("message").textContent=error.message+" — retry the current step or restart.";}
  finally{locked=false;sync();}
}
buttons.forEach((button,i)=>button.addEventListener("click",()=>run(i)));
$("reset").addEventListener("click",()=>{session=null;kyc=null;account=null;step=0;depositKey=null;transferKey=null;$("activity").replaceChildren();$("audit").textContent="Run the final check to see the audit trail.";for(const id of ["customer-balance","recipient-balance","reconcile-state"])$(id).textContent="—";$("customer-state").textContent="Not opened";$("recipient-state").textContent="Waiting for workspace";$("reconcile-detail").textContent="Not checked";$("message").textContent="Start a new workspace. Old credentials are discarded.";sync();});
for(const [id,role] of [["copycustomer","customer"],["copyreviewer","reviewer"]])$(id).addEventListener("click",async()=>{try{await navigator.clipboard.writeText(session[role].token.accessToken);$("message").textContent="JWT copied. Paste it into Authorize in the Swagger explorer. It expires in 15 minutes.";}catch{$("message").textContent="Clipboard unavailable. Use the demo session API through Swagger to obtain credentials.";}});
sync();
