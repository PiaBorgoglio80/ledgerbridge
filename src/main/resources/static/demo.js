"use strict";
const $ = id => document.getElementById(id);
const buttons = [...document.querySelectorAll("[data-step]")];
const tabButtons = [...document.querySelectorAll("[data-tab]")];
let step=0,session=null,kyc=null,account=null,locked=false,depositKey=null,transferKey=null,lastCustom=null,requestCount=0,errorCount=0,uncertainCustom=false;
let autoRunning=false,autoLoopActive=false,reportBusy=false,reportLoaded=false,activeFilters={kind:"ALL",query:""};
const money=cents=>new Intl.NumberFormat("en-US",{style:"currency",currency:"USD"}).format(cents/100);
const uid=()=>crypto.randomUUID();
const short=id=>id?String(id).slice(0,8).toUpperCase():"—";
const human=action=>action.toLowerCase().replaceAll("_"," ").replace(/^./,c=>c.toUpperCase());
class ApiError extends Error{constructor(status,message,code){super(message);this.status=status;this.code=code;}}
function message(text,error=false){$("message").textContent=text;$("message").classList.toggle("error",error);}
function log(method,path,status,data,requestId,elapsed){
  const item=document.createElement("details");item.className="request";
  const summary=document.createElement("summary"), action=document.createElement("span"), code=document.createElement("span");
  action.textContent=method+" "+path;code.textContent=status===0?"Network":String(status);code.className="http-code"+(status===0||status>=400?" error":"");summary.append(action,code);
  const text=document.createElement("pre");text.textContent=JSON.stringify(requestId?{requestId,response:data}:data,null,2);
  item.append(summary,text);$("activity").querySelector(".empty")?.remove();$("activity").prepend(item);
  while($("activity").children.length>50)$("activity").lastElementChild.remove();
  $("request-count").textContent=String(++requestCount);
  if(status===0||status>=400)errorCount++;
  $("session-requests").textContent=String(requestCount);
  $("session-errors").textContent=errorCount+" unsuccessful response"+(errorCount===1?"":"s");
  $("last-latency").textContent=Math.round(elapsed)+" ms";
  $("last-http").textContent=(status===0?"Connection failed":"HTTP "+status)+" · "+method;

}
async function request(method,path,role=null,body=null,key=null,allowRefresh=true,format="json"){
  const headers={Accept:format==="csv"?"text/csv":"application/json"};
  if(role)headers.Authorization="Bearer "+session[role].token.accessToken;
  if(body!==null)headers["Content-Type"]="application/json";
  if(key)headers["Idempotency-Key"]=key;
  let response,raw;
  const started=performance.now();
  try{
    response=await fetch(path,{method,headers,body:body===null?undefined:JSON.stringify(body),cache:"no-store",signal:AbortSignal.timeout(15000)});
    raw=await response.text();
  }catch{
    log(method,path,0,{message:"Connection interrupted"},null,performance.now()-started);
    throw new ApiError(0,"Connection interrupted. Retry the same operation.","NETWORK");
  }
  let data;
  if(format==="csv"&&response.ok){
    if(!response.headers.get("Content-Type")?.includes("text/csv"))throw new ApiError(0,"Unexpected export response.","RESPONSE");
    data=raw;
  }else{
    try{data=raw?JSON.parse(raw):{};}
    catch{
      if(response.ok){log(method,path,0,{message:"Unexpected API response"},response.headers.get("X-Request-Id"),performance.now()-started);throw new ApiError(0,"Unexpected API response. Retry the same operation.","RESPONSE");}
      data={message:"Unexpected API response"};
    }
  }
  const safeData=format==="csv"&&response.ok?{export:"CSV",characters:raw.length}:
    path==="/api/demo/sessions"&&response.ok?{workspaceId:data.workspaceId,expiresAt:data.expiresAt,roles:["CUSTOMER","REVIEWER","RECIPIENT"]}:
    path==="/api/auth/login"&&response.ok?{role:data.role,tokenType:data.tokenType,credentials:"redacted"}:data;
  log(method,path,response.status,safeData,response.headers.get("X-Request-Id"),performance.now()-started);
  if(response.status===401&&role&&allowRefresh&&Date.parse(session.expiresAt)>Date.now()){
    const actor=session[role];
    actor.token=await request("POST","/api/auth/login",null,{email:actor.email,password:actor.password},null,false);
    return request(method,path,role,body,key,false,format);
  }
  if(!response.ok)throw new ApiError(response.status,data.message||data.code||"Request failed ("+response.status+")",data.code);
  return data;
}
function expired(){return session&&Date.parse(session.expiresAt)<=Date.now();}
function sync(){
  const unavailable=locked||autoLoopActive||reportBusy;
  buttons.forEach((button,i)=>{
    button.disabled=unavailable||i!==step||Boolean(expired());
    const li=button.closest("li");li.classList.toggle("done",i<step);li.classList.toggle("active",i===step);
    if(i===step)li.setAttribute("aria-current","step");else li.removeAttribute("aria-current");
  });
  $("progress").textContent=step+" / 8";$("progress-bar").value=step;
  $("auto-demo").disabled=step===8||Boolean(expired())||(!autoLoopActive&&(locked||reportBusy))||(autoLoopActive&&!autoRunning);
  $("auto-demo").textContent=autoLoopActive?(autoRunning?"Pause guided demo":"Pausing…"):(step===8?"Walkthrough complete":step===0?"Run guided demo":"Continue guided demo");
  $("auto-hint").textContent=autoLoopActive?"Running real API operations.":step===8?"Explore the sandbox or transaction report.":"Or complete each step manually.";
  $("reset").disabled=unavailable||!session;
  for(const id of ["copycustomer","copyreviewer"])$(id).disabled=unavailable||!session||Boolean(expired());
  $("sandbox").hidden=step!==8;
  $("report-panel").hidden=step!==8;
  $("section-links").hidden=step!==8;
  $("submit-transaction").disabled=Boolean(unavailable||step!==8||uncertainCustom||expired());
  $("retry-transaction").disabled=Boolean(unavailable||!lastCustom||step!==8||expired());
  $("operation").disabled=Boolean(unavailable||uncertainCustom||expired());
  $("amount").disabled=Boolean(unavailable||uncertainCustom||expired());
  $("refresh-balances").disabled=Boolean(unavailable||expired()||step!==8);
  renderLastOperation();
  for(const id of ["report-kind","report-query","apply-report","refresh-report"])$(id).disabled=Boolean(unavailable||expired()||step!==8);
  $("export-report").disabled=Boolean(unavailable||expired()||!reportLoaded||step!==8||!filtersMatch());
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
setInterval(()=>{expiry();sync();},15000);
async function balances(){
  const [owner,recipient]=await Promise.all([request("GET","/api/accounts","customer"),request("GET","/api/accounts","recipient")]);
  if(owner.length)account=owner[0];
  $("customer-balance").textContent=owner.length?money(owner[0].balanceMinor):"—";
  $("customer-state").textContent=owner.length?"Simulated USD account":"Account not opened";
  $("account-ref").textContent=owner.length?short(owner[0].id):"••••";
  $("recipient-balance").textContent=recipient.length?money(recipient[0].balanceMinor):"—";
  $("recipient-state").textContent="Simulated USD account";
  $("balance-freshness").textContent="Balances read "+new Date().toISOString().slice(11,19)+" UTC";
  $("balance-freshness").classList.remove("stale");
}
function staleBalances(){
  $("balance-freshness").textContent="Balances may be stale — refresh";
  $("balance-freshness").classList.add("stale");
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
  // Mutation success is separate from a failing refresh. The original key is never lost.
  showPosting(result.posting,result.replayed);selectTab("ledger");
  try{await balances();await insights(true);return {...result,refreshed:true};}
  catch(error){staleBalances();return {...result,refreshed:false,refreshError:error.message};}
}
async function run(i,automatic=false){
  if(locked||reportBusy||step!==i||expired()||(autoLoopActive&&!automatic))return false;
  const restoreFocus=!automatic&&document.activeElement===buttons[i];
  locked=true;sync();message("Calling the live API…");
  let success=false;
  try{
    switch(i){
      case 0:
        if(!session)session=await request("POST","/api/demo/sessions");
        depositKey=uid();transferKey=uid();expiry();
        await balances();await insights();break;
      case 1: kyc=await submitKyc();await insights();break;
      case 2: kyc=await approveKyc();await insights();break;
      case 3: account=await request("POST","/api/accounts","customer");await balances();await insights();break;
      case 4: case 5: case 6:{
        const result=await movement(i===4?"deposit":"transfer",i===4?25000:7500,i===4?depositKey:transferKey);
        if(!result.refreshed)throw new Error("Movement confirmed; balance refresh failed. Retry this step with the same key");
        if(i===6&&!result.replayed)throw new Error("Replay was not recognized");break;
      }
      case 7: await insights(true);selectTab("audit");break;
    }
    step++;success=true;
    if(step===8)await loadReport(activeFilters);
    message(step===8?"Walkthrough complete. Your ledger is balanced.":step===7?"Replay confirmed: no additional debit.":"Step completed. Continue to the next operation.");
  }catch(error){message(error.message+" — retry the current step or restart.",true);}
  finally{
    locked=false;sync();
    if(restoreFocus){if(step<8&&!buttons[step].disabled)buttons[step].focus();else if(step===8)$("amount").focus();}
  }
  return success;
}
buttons.forEach(button=>button.addEventListener("click",()=>run(Number(button.dataset.step))));
$("auto-demo").addEventListener("click",async()=>{
  if(autoLoopActive){autoRunning=false;sync();return;}
  if(locked||step===8||reportBusy||expired())return;
  autoLoopActive=true;autoRunning=true;sync();
  try{
    while(autoRunning&&step<8){
      if(!await run(step,true))break;
      if(autoRunning&&step<8)await new Promise(resolve=>setTimeout(resolve,400));
    }
  }finally{
    autoRunning=false;autoLoopActive=false;sync();
    if(step===8)$("amount").focus({preventScroll:true});
  }
});
function clearLocal(){
  session=null;kyc=null;account=null;step=0;depositKey=null;transferKey=null;lastCustom=null;requestCount=0;errorCount=0;uncertainCustom=false;reportLoaded=false;activeFilters={kind:"ALL",query:""};
  for(const id of ["customer-balance","recipient-balance","reconcile-state","debit-value","credit-value","account-ref"])$(id).textContent="—";
  $("customer-state").textContent="Account not opened";$("recipient-state").textContent="Waiting for workspace";
  $("reconcile-detail").textContent="Not checked";$("reconcile-state").closest(".balance").classList.remove("verified","mismatch");
  $("debit-name").textContent="Debit account";$("credit-name").textContent="Credit account";
  $("debit-ref").textContent="Awaiting posting";$("credit-ref").textContent="Awaiting posting";
  $("posting-label").textContent="No postings yet";$("idempotency-label").textContent="";
  $("guide-caption").textContent="Eight operations. One real ledger.";$("activity").replaceChildren();$("request-count").textContent="0";
  const p=document.createElement("p");p.className="empty";p.textContent="API calls will appear here. Credentials are never included.";$("activity").append(p);
  renderPostings([]);renderAudit([]);$("sandbox-result").textContent="Complete a movement to see its outcome.";
  $("amount").value="25.00";$("amount").removeAttribute("aria-invalid");$("operation").value="transfer";
  $("balance-freshness").textContent="No balance refresh yet";$("balance-freshness").classList.remove("stale");
  $("report-kind").value="ALL";$("report-query").value="";clearReport();
  $("session-requests").textContent="0";$("session-errors").textContent="0 unsuccessful responses";$("last-latency").textContent="—";$("last-http").textContent="No banking request yet.";
  expiry();selectTab("ledger");
}
$("reset").addEventListener("click",async()=>{
  if(locked||autoLoopActive||reportBusy||!session)return;locked=true;sync();
  let closed=false;
  try{await request("DELETE","/api/demo/sessions/current","customer");closed=true;}catch{}
  clearLocal();locked=false;sync();
  message(closed?"Workspace closed and credentials revoked. Start a new demo.":"Credentials discarded locally. The old workspace will expire automatically.");$("auto-demo").focus();
});
function parseAmount(value){
  if(!/^\d{1,5}(\.\d{1,2})?$/.test(value.trim()))return null;
  const [whole,part=""]=value.trim().split(".");const cents=Number(whole)*100+Number(part.padEnd(2,"0"));
  return cents>=1&&cents<=1000000?cents:null;
}
function renderLastOperation(){
  const panel=$("last-operation");panel.hidden=!lastCustom;
  if(!lastCustom)return;
  panel.dataset.state=lastCustom.state;
  $("operation-title").textContent=human(lastCustom.operation)+" · "+money(lastCustom.amount);
  $("operation-key").textContent="Idempotency key: "+lastCustom.key;
  $("operation-state").textContent=({pending:"Pending",confirmed:"Confirmed",unknown:"Outcome unknown",rejected:"Rejected"})[lastCustom.state];
  $("operation-help").textContent=({
    pending:"Awaiting the API response.",
    confirmed:"Replay uses this exact key and cannot create another posting.",
    unknown:"Do not start another movement. Replay this exact request to resolve its outcome.",
    rejected:"No new posting was created. You can enter a different amount or replay."
  })[lastCustom.state];
}
async function custom(replay){
  if(locked||autoLoopActive||reportBusy||step!==8||expired())return;
  if(!replay){
    const cents=parseAmount($("amount").value);
    if(cents===null){$("amount").setAttribute("aria-invalid","true");$("sandbox-result").textContent="Enter an amount from $0.01 to $10,000.00 with at most two decimal places.";$("amount").focus();return;}
    $("amount").removeAttribute("aria-invalid");
    if(uncertainCustom)return;
    lastCustom={operation:$("operation").value,amount:cents,key:uid(),confirmed:false,state:"pending"};
  }
  if(!lastCustom)return;
  locked=true;sync();
  const {operation,amount,key}=lastCustom;
  try{
    const result=await movement(operation,amount,key);
    lastCustom.confirmed=true;lastCustom.state="confirmed";uncertainCustom=false;
    $("sandbox-result").textContent=(result.replayed?"Replay confirmed — no second posting.":"Transaction posted.")+" "+money(amount)+" · "+short(result.posting.id)
      +(result.refreshed?"":" · Balance refresh failed; refresh the data or replay safely.");
    message(result.refreshed?(result.replayed?"Identical request accepted without a second ledger entry.":"Movement posted and reconciled."):"Movement confirmed. Displayed balances may be stale; replay safely or refresh the report.",!result.refreshed);
    await loadReport(activeFilters);
  }catch(error){
    // These domain outcomes are evaluated AFTER the idempotency lookup.
    // A same-key retry rejected for insufficient funds or quota proves no
    // matching posting committed; allow a new operation rather than deadlock.
    const definitiveRejection=["INSUFFICIENT_FUNDS","WORKSPACE_LIMIT"].includes(error.code);
    uncertainCustom=!lastCustom.confirmed&&!definitiveRejection&&(uncertainCustom||error.status===0||error.status>=500||!error.status);
    lastCustom.state=lastCustom.confirmed?"confirmed":uncertainCustom?"unknown":"rejected";
    if(uncertainCustom)staleBalances();
    $("sandbox-result").textContent=lastCustom.confirmed?"The original movement is confirmed. Replay failed; no new key was sent.":uncertainCustom?"Outcome unknown: replay the last request using its original key.":error.message;
    message(error.message,true);
  }finally{locked=false;sync();}
}
$("transaction-form").addEventListener("submit",event=>{event.preventDefault();custom(false);});
$("retry-transaction").addEventListener("click",()=>custom(true));
$("amount").addEventListener("input",()=>$("amount").removeAttribute("aria-invalid"));
$("refresh-balances").addEventListener("click",async()=>{
  if(locked||autoLoopActive||reportBusy||expired()||step!==8)return;
  locked=true;sync();
  try{
    await balances();await insights(true);
    message(uncertainCustom?"Balances refreshed. Replay the original request to confirm its outcome.":"Balances and ledger refreshed.");
  }catch(error){staleBalances();message("Refresh incomplete: "+error.message,true);}
  finally{locked=false;sync();}
});
for(const [id,role] of [["copycustomer","customer"],["copyreviewer","reviewer"]]){
  $(id).addEventListener("click",async()=>{
    try{await navigator.clipboard.writeText(session[role].token.accessToken);message("Temporary JWT copied. Paste it into Swagger's Authorize dialog.");}
    catch{message("Clipboard unavailable. Obtain a temporary token through the demo API.",true);}
  });
}
function filtersFromControls(){return {kind:$("report-kind").value,query:$("report-query").value.trim().toLowerCase()};}
function filtersMatch(){const current=filtersFromControls();return current.kind===activeFilters.kind&&current.query===activeFilters.query;}
function reportPath(filters,csv=false){return "/api/reports/transactions"+(csv?".csv":"")+"?"+new URLSearchParams(filters);}
function reportMessage(text,error=false){$("report-status").textContent=text;$("report-status").classList.toggle("error",error);}
function clearReport(){
  for(const id of ["report-deposits","report-transfers","report-integrity"])$(id).textContent="—";
  $("report-deposit-count").textContent="0 deposits";$("report-transfer-count").textContent="0 transfers";$("report-integrity-detail").textContent="Awaiting snapshot";
  $("report-integrity").closest(".report-stat").removeAttribute("data-balanced");
  $("deposit-bar").style.width="0%";$("transfer-bar").style.width="0%";
  $("report-matches").textContent="0 matching postings";$("report-time").textContent="Snapshot not loaded";
  const row=document.createElement("tr"),cell=document.createElement("td");cell.colSpan=5;cell.textContent="No report loaded.";row.append(cell);$("report-rows").replaceChildren(row);
  reportMessage("Complete the walkthrough to load the report.");
}
function showReport(report){
  const t=report.totals,r=report.reconciliation;
  $("report-deposits").textContent=money(t.depositedMinor);$("report-transfers").textContent=money(t.transferredMinor);
  $("report-deposit-count").textContent=t.deposits+" deposit"+(t.deposits===1?"":"s");$("report-transfer-count").textContent=t.transfers+" transfer"+(t.transfers===1?"":"s");
  const max=Math.max(t.depositedMinor,t.transferredMinor,1);
  $("deposit-bar").style.width=(t.depositedMinor/max*100)+"%";$("transfer-bar").style.width=(t.transferredMinor/max*100)+"%";
  $("report-integrity").textContent=r.balanced?"Balanced":"Mismatch";
  $("report-integrity-detail").textContent=r.postingCount+" postings · "+r.mismatchedAccounts+" mismatched accounts";
  $("report-integrity").closest(".report-stat").dataset.balanced=String(r.balanced);
  $("report-matches").textContent=report.matchedCount+" of "+r.postingCount+" postings";
  $("report-time").textContent="Snapshot "+new Date(report.generatedAt).toISOString().replace("T"," ").slice(0,19)+" UTC";
  const rows=report.postings.map(posting=>{
    const row=document.createElement("tr");
    const td=(value,className="")=>{const cell=document.createElement("td");cell.textContent=value;if(className)cell.className=className;return cell;};
    const ref=td(short(posting.id),"mono");ref.title=posting.id;
    const kind=td(""),chip=document.createElement("span");chip.className="kind-label"+(posting.kind==="TRANSFER"?" transfer":"");chip.textContent=human(posting.kind);kind.append(chip);
    row.append(ref,kind,td(accountName(posting.debitAccountId,posting,true)+" → "+accountName(posting.creditAccountId,posting,false)),
      td(new Date(posting.createdAt).toISOString().slice(11,19)),td(money(posting.amountMinor),"numeric"));
    return row;
  });
  if(!rows.length){const row=document.createElement("tr"),cell=document.createElement("td");cell.colSpan=5;cell.textContent="No postings match the selected filters.";row.append(cell);rows.push(row);}
  $("report-rows").replaceChildren(...rows);
}
async function loadReport(filters){
  if(reportBusy||!session||expired())return false;
  reportBusy=true;sync();reportMessage("Reading a consistent ledger snapshot…");
  try{
    const report=await request("GET",reportPath(filters),"reviewer");
    activeFilters={...filters};reportLoaded=true;showReport(report);
    reportMessage("Totals cover the entire workspace. CSV reads a fresh snapshot using the applied filters.");
    return true;
  }catch(error){reportLoaded=false;reportMessage("Report unavailable. "+error.message+" — refresh to retry.",true);return false;}
  finally{reportBusy=false;sync();}
}
$("report-form").addEventListener("submit",event=>{event.preventDefault();if(!locked&&!autoLoopActive)loadReport(filtersFromControls());});
$("refresh-report").addEventListener("click",async()=>{
  if(locked||autoLoopActive||reportBusy||expired())return;
  locked=true;sync();
  try{await balances();await insights(true);message("Balances and ledger refreshed.");}
  catch(error){staleBalances();message("Refresh incomplete: "+error.message,true);}
  finally{locked=false;sync();}
  $("report-kind").value=activeFilters.kind;$("report-query").value=activeFilters.query;
  await loadReport(activeFilters);
});
for(const id of ["report-kind","report-query"])$(id).addEventListener("input",()=>{
  if(reportLoaded&&!filtersMatch())reportMessage("Apply the filters to update the table and CSV.");
  sync();
});
$("export-report").addEventListener("click",async()=>{
  if(locked||reportBusy||!reportLoaded||!filtersMatch()||expired())return;
  reportBusy=true;sync();
  try{
    const csv=await request("GET",reportPath(activeFilters,true),"reviewer",null,null,true,"csv");
    const url=URL.createObjectURL(new Blob([csv],{type:"text/csv;charset=utf-8"}));
    const link=document.createElement("a");link.href=url;link.download="ledgerbridge-transactions.csv";document.body.append(link);link.click();link.remove();
    setTimeout(()=>URL.revokeObjectURL(url),1000);
    reportMessage("CSV downloaded using the applied filters. Amounts are integer USD cents.");
  }catch(error){reportMessage("Export failed. "+error.message,true);}
  finally{reportBusy=false;sync();}
});
async function probeHealth(){
  $("refresh-health").disabled=true;$("health-state").textContent="Checking…";$("health-state").dataset.health="";
  try{
    const response=await fetch("/actuator/health",{cache:"no-store",signal:AbortSignal.timeout(8000)});
    const data=await response.json();
    const up=response.ok&&data.status==="UP";
    $("health-state").textContent=up?"Operational":"Unavailable";$("health-state").dataset.health=up?"UP":"DOWN";
    $("health-detail").textContent="HTTP "+response.status+" · checked "+new Date().toISOString().slice(11,19)+" UTC";
  }catch{$("health-state").textContent="Unavailable";$("health-state").dataset.health="DOWN";$("health-detail").textContent="Health endpoint could not be reached.";}
  finally{$("refresh-health").disabled=false;}
}
$("refresh-health").addEventListener("click",probeHealth);
sync();expiry();probeHealth();
