"use strict";
const $ = id => document.getElementById(id);
const buttons = [...document.querySelectorAll("[data-step]")];
const tabButtons = [...document.querySelectorAll("[data-tab]")];
let step=0,session=null,kyc=null,account=null,locked=false,depositKey=null,transferKey=null,lastCustom=null,requestCount=0,uncertainCustom=false;
const money=cents=>new Intl.NumberFormat("en-US",{style:"currency",currency:"USD"}).format(cents/100);
const uid=()=>crypto.randomUUID();
const short=id=>id?String(id).slice(0,8).toUpperCase():"—";
const human=action=>action.toLowerCase().replaceAll("_"," ").replace(/^./,c=>c.toUpperCase());
class ApiError extends Error{constructor(status,message,code){super(message);this.status=status;this.code=code;}}
function message(text,error=false){$("message").textContent=text;$("message").classList.toggle("error",error);}
function log(method,path,status,data,requestId){
  const item=document.createElement("details");item.className="request";
  const summary=document.createElement("summary"), action=document.createElement("span"), code=document.createElement("span");
  action.textContent=method+" "+path;code.textContent=String(status);code.className="http-code"+(status>=400?" error":"");summary.append(action,code);
  const text=document.createElement("pre");text.textContent=JSON.stringify(requestId?{requestId,response:data}:data,null,2);
  item.append(summary,text);$("activity").querySelector(".empty")?.remove();$("activity").prepend(item);
  while($("activity").children.length>50)$("activity").lastElementChild.remove();
  $("request-count").textContent=String(++requestCount);
}
async function request(method,path,role=null,body=null,key=null,allowRefresh=true){
  const headers={Accept:"application/json"};
  if(role)headers.Authorization="Bearer "+session[role].token.accessToken;
  if(body!==null)headers["Content-Type"]="application/json";
  if(key)headers["Idempotency-Key"]=key;
  let response;
  try{response=await fetch(path,{method,headers,body:body===null?undefined:JSON.stringify(body),cache:"no-store"});}
  catch{throw new ApiError(0,"Connection interrupted. Retry the same operation.","NETWORK");}
  const raw=await response.text();
  let data;
  try{data=raw?JSON.parse(raw):{};}catch{data={message:"Unexpected API response"};}
  const safeData=path==="/api/demo/sessions"&&response.ok?{workspaceId:data.workspaceId,expiresAt:data.expiresAt,roles:["CUSTOMER","REVIEWER","RECIPIENT"]}:
    path==="/api/auth/login"&&response.ok?{role:data.role,tokenType:data.tokenType,credentials:"redacted"}:data;
  log(method,path,response.status,safeData,response.headers.get("X-Request-Id"));
  if(response.status===401&&role&&allowRefresh&&Date.parse(session.expiresAt)>Date.now()){
    const actor=session[role];
    actor.token=await request("POST","/api/auth/login",null,{email:actor.email,password:actor.password},null,false);
    return request(method,path,role,body,key,false);
  }
  if(!response.ok)throw new ApiError(response.status,data.message||data.code||"Request failed ("+response.status+")",data.code);
  return data;
}
function sync(){
  buttons.forEach((button,i)=>{
    button.disabled=locked||i!==step;
    const li=button.closest("li");li.classList.toggle("done",i<step);li.classList.toggle("active",i===step);
    if(i===step)li.setAttribute("aria-current","step");else li.removeAttribute("aria-current");
  });
  $("progress").textContent=step+" / 8";$("progress-bar").value=step;
  for(const id of ["reset","copycustomer","copyreviewer"])$(id).disabled=locked||!session;
  $("sandbox").hidden=step!==8;
  $("submit-transaction").disabled=locked||step!==8||uncertainCustom;
  $("retry-transaction").disabled=locked||!lastCustom||step!==8;
  $("operation").disabled=locked;$("amount").disabled=locked;
  if(step===8)$("guide-caption").textContent="Walkthrough complete. Explore the transaction sandbox.";
}
function selectTab(name,focus=false){
  for(const button of tabButtons){
    const selected=button.dataset.tab===name;
    button.setAttribute("aria-selected",String(selected));button.tabIndex=selected?0:-1;
    $("pane-"+button.dataset.tab).hidden=!selected;
    if(selected&&focus)button.focus();
  }
}
tabButtons.forEach((button,i)=>{
  button.addEventListener("click",()=>selectTab(button.dataset.tab));
  button.addEventListener("keydown",event=>{
    let next;
    if(event.key==="ArrowRight")next=(i+1)%tabButtons.length;
    else if(event.key==="ArrowLeft")next=(i+tabButtons.length-1)%tabButtons.length;
    else if(event.key==="Home")next=0;else if(event.key==="End")next=tabButtons.length-1;else return;
    event.preventDefault();selectTab(tabButtons[next].dataset.tab,true);
  });
});
function expiry(){
  if(!session){$("session-expiry").textContent="No active workspace";return;}
  const remaining=Math.max(0,Math.ceil((Date.parse(session.expiresAt)-Date.now())/60000));
  $("session-expiry").textContent=remaining?remaining+" min remaining · "+short(session.workspaceId):"Session expired · restart";
}
setInterval(expiry,15000);
async function balances(){
  const [owner,recipient]=await Promise.all([request("GET","/api/accounts","customer"),request("GET","/api/accounts","recipient")]);
  if(owner.length)account=owner[0];
  $("customer-balance").textContent=owner.length?money(owner[0].balanceMinor):"—";
  $("customer-state").textContent=owner.length?"Simulated USD account":"Account not opened";
  $("account-ref").textContent=owner.length?short(owner[0].id):"••••";
  $("recipient-balance").textContent=recipient.length?money(recipient[0].balanceMinor):"—";
  $("recipient-state").textContent="Simulated USD account";
}
function accountName(id,posting,debit){
  if(account&&id===account.id)return "Customer";
  if(session&&id===session.recipientAccountId)return "Recipient";
  if(debit&&posting.kind==="DEPOSIT")return "Clearing account";
  return "Account";
}
function showPosting(posting,replayed=false){
  if(!posting)return;
  $("debit-name").textContent=accountName(posting.debitAccountId,posting,true);
  $("credit-name").textContent=accountName(posting.creditAccountId,posting,false);
  $("debit-value").textContent="−"+money(posting.amountMinor);
  $("credit-value").textContent="+"+money(posting.amountMinor);
  $("debit-ref").textContent=short(posting.debitAccountId);
  $("credit-ref").textContent=short(posting.creditAccountId);
  $("posting-label").textContent=human(posting.kind)+" · "+short(posting.id);
  $("idempotency-label").textContent=replayed?"Replayed · no additional entry":"Two balanced entries";
}
function renderPostings(postings){
  const container=$("postings");container.classList.toggle("empty",!postings.length);
  $("posting-count").textContent=postings.length;
  if(!postings.length){container.textContent="Postings appear here after a deposit or transfer.";return;}
  container.replaceChildren(...postings.map(posting=>{
    const row=document.createElement("div");row.className="posting-row";
    const label=document.createElement("div"),title=document.createElement("strong"),detail=document.createElement("small"),amount=document.createElement("span");
    title.textContent=human(posting.kind)+" · "+short(posting.id);
    detail.textContent=accountName(posting.debitAccountId,posting,true)+" → "+accountName(posting.creditAccountId,posting,false);
    amount.className="posted-amount";amount.textContent=money(posting.amountMinor);
    label.append(title,detail);row.append(label,amount);return row;
  }));
}
function renderAudit(trail){
  const container=$("audit");container.classList.toggle("empty",!trail.length);
  if(!trail.length){container.textContent="No audit entries.";return;}
  container.replaceChildren(...trail.map(entry=>{
    const row=document.createElement("div");row.className="audit-row";const label=document.createElement("div"),title=document.createElement("strong"),detail=document.createElement("small"),time=document.createElement("small");
    title.textContent=entry.action;detail.textContent=entry.detail+" · actor "+short(entry.actorId);
    time.textContent=new Date(entry.createdAt).toLocaleTimeString("en-US",{hour:"2-digit",minute:"2-digit"});
    label.append(title,detail);row.append(label,time);return row;
  }));
}
async function insights(check=false){
  const tasks=[request("GET","/api/ledger/postings","reviewer"),request("GET","/api/audit","reviewer")];
  if(check)tasks.push(request("GET","/api/reconciliation","reviewer"));
  const [postings,trail,result]=await Promise.all(tasks);
  renderPostings(postings);renderAudit(trail);
  if(result){
    $("reconcile-state").textContent=result.balanced?"Balanced":"Mismatch";
    $("reconcile-detail").textContent=result.postingCount+" postings · "+result.mismatchedAccounts+" mismatched accounts";
    const card=$("reconcile-state").closest(".balance");
    card.classList.toggle("verified",result.balanced);card.classList.toggle("mismatch",!result.balanced);
    if(!result.balanced)throw new Error("Ledger reconciliation mismatch");
  }
}
async function submitKyc(){
  try{return await request("POST","/api/kyc/submissions","customer",{reference:"DEMO-IDENTITY"});}
  catch(error){
    if(error.code!=="KYC_STATE")throw error;
    const current=await request("GET","/api/kyc/me","customer");
    if(current.reference==="DEMO-IDENTITY"&&["PENDING","APPROVED"].includes(current.status))return current;
    throw error;
  }
}
async function approveKyc(){
  if(kyc.status==="APPROVED")return kyc;
  try{return await request("POST","/api/kyc/reviews/"+kyc.id+"/decision","reviewer",{decision:"APPROVED",expectedVersion:kyc.version});}
  catch(error){
    if(error.code!=="KYC_STATE")throw error;
    const current=await request("GET","/api/kyc/me","customer");
    if(current.status==="APPROVED")return current;throw error;
  }
}
async function movement(operation,amount,key){
  const base="/api/accounts/"+account.id;
  const result=await request("POST",base+(operation==="deposit"?"/deposits":"/transfers"),"customer",
    operation==="deposit"?{amountMinor:amount}:{destinationAccountId:session.recipientAccountId,amountMinor:amount},key);
  showPosting(result.posting,result.replayed);selectTab("ledger");
  await balances();await insights(true);
  return result;
}
async function run(i){
  if(locked||step!==i)return;
  locked=true;sync();message("Calling the live API…");
  try{
    switch(i){
      case 0:
        if(!session)session=await request("POST","/api/demo/sessions");
        // Workspace credentials stay in memory and are never added to the log.
        depositKey=uid();transferKey=uid();expiry();
        await balances();await insights();break;
      case 1: kyc=await submitKyc();await insights();break;
      case 2: kyc=await approveKyc();await insights();break;
      case 3: account=await request("POST","/api/accounts","customer");await balances();await insights();break;
      case 4: await movement("deposit",25000,depositKey);break;
      case 5: await movement("transfer",7500,transferKey);break;
      case 6:{
        const result=await movement("transfer",7500,transferKey);
        if(!result.replayed)throw new Error("Replay was not recognized");break;
      }
      case 7: await insights(true);selectTab("audit");break;
    }
    step++;
    message(step===8?"Walkthrough complete. Your ledger is balanced.":step===7?"Replay confirmed: no additional debit.":"Step completed. Continue to the next operation.");
  }catch(error){message(error.message+" — retry the current step or restart.",true);}
  finally{locked=false;sync();}
}
buttons.forEach(button=>button.addEventListener("click",()=>run(Number(button.dataset.step))));
function clearLocal(){
  session=null;kyc=null;account=null;step=0;depositKey=null;transferKey=null;lastCustom=null;requestCount=0;uncertainCustom=false;
  for(const id of ["customer-balance","recipient-balance","reconcile-state","debit-value","credit-value","account-ref"])$(id).textContent="—";
  $("customer-state").textContent="Account not opened";$("recipient-state").textContent="Waiting for workspace";
  $("reconcile-detail").textContent="Not checked";$("reconcile-state").closest(".balance").classList.remove("verified","mismatch");
  $("debit-name").textContent="Debit account";$("credit-name").textContent="Credit account";
  $("debit-ref").textContent="Awaiting posting";$("credit-ref").textContent="Awaiting posting";
  $("posting-label").textContent="No postings yet";$("idempotency-label").textContent="";
  $("guide-caption").textContent="Eight operations. One real ledger.";$("activity").replaceChildren();$("request-count").textContent="0";
  const p=document.createElement("p");p.className="empty";p.textContent="API calls will appear here. Credentials are never included.";$("activity").append(p);
  renderPostings([]);renderAudit([]);$("sandbox-result").textContent="Complete a movement to see its outcome.";expiry();selectTab("ledger");
}
$("reset").addEventListener("click",async()=>{
  if(locked||!session)return;locked=true;sync();
  let closed=false;
  try{await request("DELETE","/api/demo/sessions/current","customer");closed=true;}catch{}
  clearLocal();locked=false;sync();
  message(closed?"Workspace closed and credentials revoked. Start a new demo.":"Credentials discarded locally. The old workspace will expire automatically.");
});
function parseAmount(value){
  if(!/^\d{1,5}(\.\d{1,2})?$/.test(value.trim()))return null;
  const [whole,part=""]=value.trim().split(".");const cents=Number(whole)*100+Number(part.padEnd(2,"0"));
  return cents>=1&&cents<=1000000?cents:null;
}
async function custom(replay){
  if(locked||step!==8)return;
  if(!replay){
    const cents=parseAmount($("amount").value);
    if(cents===null){$("sandbox-result").textContent="Enter an amount from $0.01 to $10,000.00 with at most two decimal places.";return;}
    if(uncertainCustom)return;
    lastCustom={operation:$("operation").value,amount:cents,key:uid()};
  }
  if(!lastCustom)return;
  locked=true;sync();
  const {operation,amount,key}=lastCustom;
  try{
    const result=await movement(operation,amount,key);
    uncertainCustom=false;
    $("sandbox-result").textContent=(result.replayed?"Replay confirmed — no second posting.":"Transaction posted.")+" "+money(amount)+" · "+short(result.posting.id);
    message(result.replayed?"Identical request accepted without a second ledger entry.":"Movement posted and reconciled.");
  }catch(error){
    uncertainCustom=error.status===0||error.status>=500||!error.status;
    $("sandbox-result").textContent=uncertainCustom?"Outcome unknown: replay the last request using its original key.":error.message;
    message(error.message,true);
  }finally{locked=false;sync();}
}
$("transaction-form").addEventListener("submit",event=>{event.preventDefault();custom(false);});
$("retry-transaction").addEventListener("click",()=>custom(true));
for(const [id,role] of [["copycustomer","customer"],["copyreviewer","reviewer"]]){
  $(id).addEventListener("click",async()=>{
    try{await navigator.clipboard.writeText(session[role].token.accessToken);message("Temporary JWT copied. Paste it into Swagger's Authorize dialog.");}
    catch{message("Clipboard unavailable. Obtain a temporary token through the demo API.",true);}
  });
}
sync();expiry();
