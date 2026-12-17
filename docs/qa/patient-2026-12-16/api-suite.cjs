const fs=require('node:fs');const path=require('node:path');const assert=require('node:assert/strict');const crypto=require('node:crypto');
const base=process.env.QA_API||'http://localhost:8091/api/v1';
const out=path.resolve('be/target/patient-qa');const evidence=path.resolve('docs/qa/patient-2026-12-16');
const results=[];const run=Date.now().toString(36);const password='QaPatient!2026';
const wait=ms=>new Promise(r=>setTimeout(r,ms));
function sanitize(value){if(Array.isArray(value))return value.map(sanitize);if(value&&typeof value==='object')return Object.fromEntries(Object.entries(value).map(([k,v])=>[k,/password|token/i.test(k)?'[REDACTED]':sanitize(v)]));return value;}
async function request(method,url,body,token){const start=Date.now();const res=await fetch(base+url,{method,headers:{...(body!==undefined?{'Content-Type':'application/json'}:{}),...(token?{Authorization:'Bearer '+token}:{})},body:body===undefined?undefined:JSON.stringify(body),signal:AbortSignal.timeout(20000)});const type=res.headers.get('content-type')||'';const raw=type.includes('pdf')?Buffer.from(await res.arrayBuffer()):await res.text();let data;try{data=JSON.parse(raw)}catch{data=raw}return {status:res.status,data,ms:Date.now()-start,headers:Object.fromEntries(res.headers)};}
async function test(id,method,url,body,expected,token,verify){let r;try{r=await request(method,url,body,token);assert.ok([expected].flat().includes(r.status),`expected ${expected}; got ${r.status}`);if(verify)await verify(r.data,r);results.push({id,result:'PASS',method,url,status:r.status,ms:r.ms});}catch(error){results.push({id,result:'FAIL',method,url,expected,status:r?.status,request:sanitize(body),actual:Buffer.isBuffer(r?.data)?'[binary]':sanitize(r?.data),error:error.message});}return r;}
function check(id,fn){try{fn();results.push({id,result:'PASS'})}catch(error){results.push({id,result:'FAIL',error:error.message})}}
async function mailToken(email,kind){for(let i=0;i<30;i++){const mails=await(await fetch('http://127.0.0.1:8092/__mails')).json();const m=mails.filter(x=>x.to.includes(email)).reverse().find(x=>x.raw.includes(kind));if(m){const decoded=m.raw.replace(/=\r?\n/g,'').replace(/=([0-9a-f]{2})/ig,(_,hex)=>String.fromCharCode(parseInt(hex,16)));const token=decoded.match(/[?&]token=([^"\s<>]+)/)?.[1];if(token)return decodeURIComponent(token.replace(/&amp;.*/,''));}await wait(500);}throw Error('No captured '+kind+' email for QA account');}
async function account(label){const email=`qa.${run}.${label}@example.test`;await test('AUTH register '+label,'POST','/auth/register',{email,password,fullName:'QA Patient '+label},201);await test('AUTH unverified login '+label,'POST','/auth/login',{email,password},409);const token=await mailToken(email,'verify-email');await test('AUTH verify '+label,'POST','/auth/verify-email',{token},200);await test('AUTH token single use '+label,'POST','/auth/verify-email',{token},400);const login=await test('AUTH login '+label,'POST','/auth/login',{email,password},200);assert.ok(login.data.token,'account login blocked');return {email,password,...login.data};}
async function main(){
for(const p of ['/patient/medical-profile','/patient/food-diary','/patient/bristol-logs','/patient/medications','/patient/notifications','/chat/sessions'])await test('AUTH unauth '+p,'GET',p,undefined,401);
for(const [label,b] of [['empty',{}],['bad email',{email:'no-email',password,fullName:'QA'}],['weak password',{email:`weak.${run}@example.test`,password:'abcdefgh',fullName:'QA'}],['blank name',{email:`blank.${run}@example.test`,password,fullName:'  '}],['UTF8 password',{email:`utf.${run}@example.test`,password:'A1!'+ 'ấ'.repeat(30),fullName:'QA'}]])await test('AUTH validation '+label,'POST','/auth/register',b,400);
const a=await account('a'),b=await account('b');fs.writeFileSync(path.join(out,'accounts.json'),JSON.stringify({a,b},null,2));
await test('AUTH duplicate email','POST','/auth/register',{email:a.email.toUpperCase(),password,fullName:'Duplicate'},409);
await test('AUTH wrong password','POST','/auth/login',{email:a.email,password:'Wrong!123'},401);
await test('AUTH tampered JWT','GET','/patient/medical-profile',undefined,401,a.token.slice(0,-6)+'abcdef');
for(const p of ['/cms/users','/cms/dashboard/summary','/documents'])await test('AUTH Patient cannot access '+p,'GET',p,undefined,403,a.token);
const profile={dateOfBirth:'1990-01-01',gender:'OTHER',heightCm:170,weightKg:65,medicalHistory:'QA only',allergies:['QA allergy'],chronicConditions:[],pastSurgeries:[],currentMedications:[],dietaryRestrictions:[],emergencyContactName:'QA Contact',emergencyContactPhone:'0900000000',emergencyContactRelationship:'Family'};
await test('PROFILE empty','GET','/patient/medical-profile',undefined,200,a.token);
const created=await test('PROFILE save','PUT','/patient/medical-profile',profile,200,a.token);
await test('PROFILE isolated B','GET','/patient/medical-profile',undefined,200,b.token,d=>assert.notEqual(d.medicalHistory,'QA only'));
for(const [field,value] of [['heightCm',29],['heightCm',301],['weightKg',0],['weightKg',501],['dateOfBirth','2099-01-01'],['gender','INVALID'],['emergencyContactPhone','abc'],['medicalHistory','a'.repeat(5001)]])await test('PROFILE boundary '+field+' '+String(value).slice(0,12),'PUT','/patient/medical-profile',{...profile,version:created.data.version,[field]:value},400,a.token);
await test('PROFILE incomplete emergency contact','PUT','/patient/medical-profile',{...profile,version:created.data.version,emergencyContactPhone:null},400,a.token);
const updated=await test('PROFILE update version','PUT','/patient/medical-profile',{...profile,version:created.data.version,weightKg:66},200,a.token);
await test('PROFILE stale version','PUT','/patient/medical-profile',{...profile,version:created.data.version},409,a.token);
const now=new Date(),vnToday=new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Ho_Chi_Minh',year:'numeric',month:'2-digit',day:'2-digit'}).format(now);const timestamp=new Date(now-60000).toISOString();
const food={eatenAt:timestamp,description:'QA phở gà <img src=x onerror=alert(1)>',mealType:'BREAKFAST',symptomsAfterMeal:'đầy bụng',symptomOnsetMinutes:30,notes:'QA note'};
const bristol={loggedAt:timestamp,bristolType:4,notes:'QA Bristol'};
for(const [kind,payload] of [['food-diary',food],['bristol-logs',bristol]]){
const root='/patient/'+kind;
const row=await test(kind+' create','POST',root,payload,200,a.token);const id=row.data.id;
await test(kind+' read own','GET',root,undefined,200,a.token,d=>assert.ok(d.items.some(x=>x.id===id)));
await test(kind+' isolated list','GET',root,undefined,200,b.token,d=>assert.ok(!d.items.some(x=>x.id===id)));
await test(kind+' foreign update','PUT',root+'/'+id,payload,404,b.token);
await test(kind+' foreign delete','DELETE',root+'/'+id,undefined,404,b.token);
await test(kind+' update','PUT',root+'/'+id,{...payload,notes:'updated QA'},200,a.token);
for(const suffix of ['?page=-1','?size=0','?size=101','/trend?days=0','/trend?days=366','?date=bad'])await test(kind+' pagination '+suffix,'GET',root+suffix,undefined,400,a.token);
await test(kind+' VN date','GET',root+'?date='+vnToday,undefined,200,a.token,d=>assert.ok(d.items.some(x=>x.id===id)));
await test(kind+' delete','DELETE',root+'/'+id,undefined,204,a.token);
await test(kind+' deleted hidden','GET',root,undefined,200,a.token,d=>assert.ok(!d.items.some(x=>x.id===id)));
await test(kind+' trash visible','GET',root+'/trash',undefined,200,a.token,d=>assert.ok(d.items.some(x=>x.entry.id===id)));
await test(kind+' foreign restore','POST',root+'/'+id+'/restore',undefined,404,b.token);
await test(kind+' restore','POST',root+'/'+id+'/restore',undefined,200,a.token);
await test(kind+' restored visible','GET',root,undefined,200,a.token,d=>assert.ok(d.items.some(x=>x.id===id)));
await test(kind+' reject future','POST',root,{...payload,[kind==='food-diary'?'eatenAt':'loggedAt']:'2099-01-01T00:00:00Z'},400,a.token);
await test(kind+' oversize notes','POST',root,{...payload,notes:'x'.repeat(5001)},400,a.token);
}
for(const [k,v] of [['description',' '],['description','x'.repeat(501)],['mealType','INVALID'],['symptomOnsetMinutes',-1]])await test('FOOD validate '+k,'POST','/patient/food-diary',{...food,[k]:v},400,a.token);
for(const t of [0,8,null])await test('BRISTOL boundary '+t,'POST','/patient/bristol-logs',{...bristol,bristolType:t},400,a.token);
for(const t of [1,7])await test('BRISTOL valid edge '+t,'POST','/patient/bristol-logs',{...bristol,bristolType:t},200,a.token);
await test('FOOD SQL LIKE literal','GET','/patient/food-diary?keyword=%25%27%20OR%201%3D1--',undefined,200,a.token,d=>assert.equal(d.totalElements,0));
for(const p of ['/patient/adherence','/patient/food-diary/trend?days=30','/patient/bristol-logs/trend?days=30','/patient/food-diary/sensitivity-profile?days=90'])await test('ANALYTICS '+p,'GET',p,undefined,200,a.token);
const med={medicineName:'QA test medicine',dosage:'theo đơn',timesOfDay:['00:01','23:59'],startDate:vnToday,endDate:vnToday,instructions:'QA only',active:true};
const m=await test('MED create','POST','/patient/medications',med,200,a.token);const mid=m.data.id;
await test('MED foreign update','PUT','/patient/medications/'+mid,{...med,version:m.data.version},404,b.token);
await test('MED foreign confirm','POST','/patient/medications/'+mid+'/confirmations',{scheduledTime:'00:01'},404,b.token);
for(const [label,body] of [['empty times',{...med,timesOfDay:[]}],['duplicate times',{...med,timesOfDay:['08:00','08:00']}],['end before start',{...med,endDate:'2000-01-01'}],['blank medicine',{...med,medicineName:' '}],['invalid time',{...med,timesOfDay:['25:00']}],['too many times',{...med,timesOfDay:Array.from({length:9},(_,i)=>'0'+i+':00')}]])await test('MED '+label,'POST','/patient/medications',body,400,a.token);
await test('MED due notification','POST','/patient/medications/check-due',undefined,200,a.token);
await test('MED confirm','POST','/patient/medications/'+mid+'/confirmations',{scheduledTime:'00:01'},200,a.token);
await test('MED duplicate confirm','POST','/patient/medications/'+mid+'/confirmations',{scheduledTime:'00:01'},409,a.token);
await test('MED wrong scheduled time','POST','/patient/medications/'+mid+'/confirmations',{scheduledTime:'12:34'},400,a.token);
const mu=await test('MED update','PUT','/patient/medications/'+mid,{...med,version:m.data.version,instructions:'updated'},200,a.token);
await test('MED stale update','PUT','/patient/medications/'+mid,{...med,version:m.data.version},409,a.token);
await test('MED stale delete','DELETE','/patient/medications/'+mid+'?version='+m.data.version,undefined,409,a.token);
await test('MED confirmations list','GET','/patient/medications/confirmations',undefined,200,a.token);
const settings={medicationReminderEnabled:false,journalReminderEnabled:false,systemBroadcastEnabled:false,securityAlertEnabled:false};
await test('NOTIFICATION read settings','GET','/patient/notifications/settings',undefined,200,a.token);
await test('NOTIFICATION update settings','PUT','/patient/notifications/settings',settings,200,a.token);
await test('NOTIFICATION invalid settings','PUT','/patient/notifications/settings',{},400,a.token);
const notifications=await test('NOTIFICATION list','GET','/patient/notifications',undefined,200,a.token);
const nid=(notifications.data.items||notifications.data.notifications||[])[0]?.id;
if(nid){await test('NOTIFICATION foreign read','POST','/patient/notifications/'+nid+'/read',undefined,401,b.token);await test('NOTIFICATION read','POST','/patient/notifications/'+nid+'/read',undefined,204,a.token);await test('NOTIFICATION unread','POST','/patient/notifications/'+nid+'/unread',undefined,204,a.token);}
await test('NOTIFICATION read all','POST','/patient/notifications/read-all',undefined,204,a.token);
await test('NOTIFICATION unread count','GET','/patient/notifications/unread-count',undefined,200,a.token,d=>assert.equal(d.unreadCount,0));
const assessment={primarySymptom:'BLOATING',duration:'LESS_THAN_24_HOURS',reportedSeverity:'MILD',activityImpact:'NONE',progression:'STABLE',patientGroup:'ADULT',warningSigns:[]};
await test('TRIAGE mild','POST','/patient/triage/assessments',assessment,200,a.token,d=>assert.equal(d.emergency,false));
await test('TRIAGE warning','POST','/patient/triage/assessments',{...assessment,warningSigns:['BLOOD_IN_VOMIT']},200,a.token,d=>assert.equal(d.emergency,true));
await test('TRIAGE invalid enum','POST','/patient/triage/assessments',{...assessment,primarySymptom:'INVALID'},400,a.token);
await test('TRIAGE missing fields','POST','/patient/triage/assessments',{},400,a.token);
await test('TRIAGE history','GET','/patient/triage/assessments',undefined,200,a.token);
for(const p of ['/faqs','/faqs/categories','/articles','/articles/categories','/catalogs/SYMPTOM'])await test('KNOWLEDGE '+p,'GET',p,undefined,200,a.token);
await test('KNOWLEDGE missing article','GET','/articles/qa-nonexistent-slug',undefined,404,a.token);
await test('KNOWLEDGE bad page','GET','/articles?page=-1',undefined,400,a.token);
await test('KNOWLEDGE oversized search','GET','/articles?q='+ 'a'.repeat(101),undefined,400,a.token);
await test('PDF valid','GET',`/patient/health-report/pdf?from=${vnToday}&to=${vnToday}`,undefined,200,a.token,(d,r)=>{assert.ok(d.subarray(0,4).equals(Buffer.from('%PDF')));assert.ok(r.headers['cache-control'].includes('no-store'));fs.writeFileSync(path.join(out,'health-report.pdf'),d);});
await test('PDF inverted range','GET','/patient/health-report/pdf?from=2026-12-17&to=2026-12-01',undefined,400,a.token);
const cid=crypto.randomUUID();const session=await test('CHAT create session','POST','/chat/sessions',{clientConversationId:cid,content:'QA session'},200,a.token);const sid=session.data.sessionId;
await test('CHAT bootstrap idempotent','POST','/chat/sessions',{clientConversationId:cid,content:'QA session'},200,a.token,d=>assert.equal(d.sessionId,sid));
await test('CHAT foreign session history','GET','/chat/sessions/'+sid,undefined,404,b.token);
await test('CHAT foreign delete','DELETE','/chat/sessions/'+sid,undefined,404,b.token);
await test('CHAT foreign stream','POST','/chat/messages/stream',{content:'QA',sessionId:sid},404,b.token);
await test('CHAT blank','POST','/chat/messages/stream',{content:' ',sessionId:sid},400,a.token);
await test('CHAT oversize','POST','/chat/messages/stream',{content:'a'.repeat(1001),sessionId:sid},400,a.token);
const reqId=crypto.randomUUID();await test('CHAT stream complete','POST','/chat/messages/stream',{content:'QA normal',sessionId:sid,clientRequestId:reqId,clientConversationId:cid,sequence:1},200,a.token,d=>{assert.ok(d.includes('event:accepted'));assert.ok(d.includes('event:done'));assert.ok(d.includes('QA normal'));});
const history=await test('CHAT history persisted','GET','/chat/sessions/'+sid,undefined,200,a.token,d=>assert.equal(d.length,2));const assistant=history.data.find(x=>x.sender==='assistant');
await test('CHAT replay same request','POST','/chat/messages/stream',{content:'QA normal',sessionId:sid,clientRequestId:reqId,clientConversationId:cid,sequence:1},200,a.token,d=>assert.ok(d.includes('event:done')));
await test('CHAT no duplicates after replay','GET','/chat/sessions/'+sid,undefined,200,a.token,d=>assert.equal(d.length,2));
await test('CHAT foreign rating','POST',`/chat/messages/${assistant.id}/rating`,{rating:'HELPFUL'},404,b.token);
await test('CHAT rating','POST',`/chat/messages/${assistant.id}/rating`,{rating:'HELPFUL'},200,a.token);
await test('CHAT PDF','GET','/chat/sessions/'+sid+'/pdf',undefined,200,a.token,d=>{assert.ok(d.subarray(0,4).equals(Buffer.from('%PDF')));fs.writeFileSync(path.join(out,'chat-report.pdf'),d);});
const oldId=crypto.randomUUID();const controller=new AbortController();const oldFetch=await fetch(base+'/chat/messages/stream',{method:'POST',headers:{'Content-Type':'application/json',Authorization:'Bearer '+a.token},body:JSON.stringify({content:'QA_SLOW old',sessionId:sid,clientRequestId:oldId,clientConversationId:cid,sequence:2}),signal:controller.signal});const reader=oldFetch.body.getReader();await reader.read();await wait(850);
await test('CHAT cancel old','POST','/chat/messages/cancel',{clientRequestId:oldId},200,a.token);controller.abort();
await test('CHAT next question','POST','/chat/messages/stream',{content:'QA new',sessionId:sid,clientRequestId:crypto.randomUUID(),clientConversationId:cid,sequence:3,supersedesRequestId:oldId},200,a.token,d=>assert.ok(d.includes('QA new')));
await test('CHAT cancelled saved','GET','/chat/sessions/'+sid,undefined,200,a.token,d=>assert.ok(d.some(x=>x.sender==='assistant'&&x.status==='stopped')));
await test('CHAT AI failure SSE','POST','/chat/messages/stream',{content:'QA_ERROR controlled',sessionId:sid,clientRequestId:crypto.randomUUID()},200,a.token,d=>assert.ok(d.includes('event:error')));
await test('AUTH logout','POST','/auth/logout',undefined,204,b.token);await test('AUTH revoked token','GET','/patient/medical-profile',undefined,401,b.token);
const changed='QaChanged!2026';await test('AUTH change password','POST','/auth/change-password',{currentPassword:password,newPassword:changed},204,a.token);await test('AUTH old JWT after password change','GET','/patient/medical-profile',undefined,401,a.token);
a.token=(await test('AUTH login new password','POST','/auth/login',{email:a.email,password:changed},200)).data.token;a.password=changed;
await test('AUTH password history','POST','/auth/change-password',{currentPassword:changed,newPassword:password},400,a.token);
await test('AUTH forgot existing','POST','/auth/forgot-password',{email:b.email},200);
await test('AUTH forgot nonexistent','POST','/auth/forgot-password',{email:`nobody.${run}@example.test`},200);
const reset=await mailToken(b.email,'reset-password');await test('AUTH reset','POST','/auth/reset-password',{token:reset,newPassword:changed},204);await test('AUTH reset single use','POST','/auth/reset-password',{token:reset,newPassword:'QaThird!2026'},400);
b.token=(await test('AUTH login reset password','POST','/auth/login',{email:b.email,password:changed},200)).data.token;b.password=changed;
fs.writeFileSync(path.join(out,'accounts.json'),JSON.stringify({a,b,sid,mid,vnToday},null,2));
}
main().catch(error=>{results.push({id:'SUITE infrastructure/dependency',result:'BLOCKED',error:error.message});console.error(error.message)}).finally(()=>{fs.writeFileSync(path.join(evidence,'api-results.json'),JSON.stringify({run,base,date:new Date().toISOString(),results},null,2));const summary=results.reduce((o,r)=>(o[r.result]=(o[r.result]||0)+1,o),{});console.log(JSON.stringify(summary));for(const r of results.filter(x=>x.result!=='PASS'))console.log(JSON.stringify(r));});
