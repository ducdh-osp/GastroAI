const fs=require('node:fs');const path=require('node:path');const assert=require('node:assert/strict');
const {chromium}=require(process.env.QA_PLAYWRIGHT||'C:/Users/ACER/AppData/Local/npm-cache/_npx/e41f203b7505f1fb/node_modules/playwright');
const output=path.resolve('be/target/patient-qa');const {a}=JSON.parse(fs.readFileSync(path.join(output,'accounts.json')));const results=[];const base='http://localhost:5181';
const routes=['/','/medical-profile','/food-diary','/food-diary-history','/food-sensitivity','/bristol','/bristol-history','/medications','/notifications','/chat','/symptom-assessment','/articles','/faq','/change-password','/adherence','/chat-history'];
const delay=ms=>new Promise(r=>setTimeout(r,ms));
(async()=>{const browser=await chromium.launch({headless:true,executablePath:'C:/Program Files/Google/Chrome/Application/chrome.exe'});
try{
 for(const mode of ['desktop','mobile']){
  const context=await browser.newContext({viewport:mode==='desktop'?{width:1440,height:1000}:{width:390,height:844},isMobile:mode==='mobile',hasTouch:mode==='mobile'});
  await context.addInitScript(account=>localStorage.setItem('gastroai.auth',JSON.stringify(account)),{token:a.token,email:a.email,fullName:'QA Patient'});
  const page=await context.newPage();let errors=[],responses=[],dialogs=[];
  page.on('pageerror',error=>errors.push(error.message));page.on('dialog',async d=>{dialogs.push(d.message());await d.dismiss()});
  page.on('response',r=>{if(r.url().includes(':8091/')&&r.status()>=400)responses.push({url:r.url().replace(/token=[^&]+/,'token=REDACTED'),status:r.status()})});
  for(const route of routes){errors=[];responses=[];dialogs=[];let record={id:`${mode} ${route}`,route,mode};try{
    await page.goto(base+route);await page.waitForLoadState('networkidle',{timeout:5000}).catch(()=>{});await delay(250);
    const state=await page.evaluate(()=>({title:document.title,text:document.body.innerText.slice(0,6000),width:innerWidth,scrollWidth:document.documentElement.scrollWidth,headings:[...document.querySelectorAll('h1,h2,h3')].map(x=>x.textContent)}));
    assert.ok(state.text.length>100,'empty screen');assert.equal(errors.length,0,'uncaught browser error');assert.equal(dialogs.length,0,'script alert/XSS');assert.equal(responses.filter(r=>r.status>=500).length,0,'server error on route');assert.ok(state.scrollWidth<=state.width+1,'horizontal overflow');
    record={...record,result:'PASS',headings:state.headings,url:page.url(),responses};
    if(mode==='mobile'||route==='/chat')await page.screenshot({path:path.join(output,`ui-${mode}-${route.replaceAll('/','_')||'home'}.png`),fullPage:true});
  }catch(error){record={...record,result:'FAIL',error:error.message,errors,responses,dialogs,url:page.url()};await page.screenshot({path:path.join(output,`failure-${mode}-${route.replaceAll('/','_')||'home'}.png`),fullPage:true});}results.push(record);}
  await context.close();
 }
 const context=await browser.newContext();const page=await context.newPage();
 await page.goto(base+'/medical-profile');await page.waitForURL('**/login');results.push({id:'AUTH protected UI without login',result:page.url().endsWith('/login')?'PASS':'FAIL',actual:page.url()});
 for(const route of ['/login','/register','/forgot-password','/reset-password','/verify-email']){await page.goto(base+route);results.push({id:'AUTH public page '+route,result:(await page.locator('body').innerText()).length>50?'PASS':'FAIL'});}
 await context.close();
}finally{await browser.close();fs.writeFileSync('docs/qa/patient-2026-12-16/ui-results.json',JSON.stringify({date:new Date().toISOString(),results},null,2));console.log(JSON.stringify(results.reduce((o,r)=>(o[r.result]=(o[r.result]||0)+1,o),{})));results.filter(r=>r.result!=='PASS').forEach(r=>console.log(JSON.stringify(r)));}
})().catch(error=>{console.error(error);process.exitCode=1});
