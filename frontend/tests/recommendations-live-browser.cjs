// Live backend only. No catalog fixtures, no account creation, no database writes.
const {chromium} = require('playwright');
const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const root=path.resolve(__dirname,'..');
async function main() {
 let text='';for await(const chunk of process.stdin) text+=chunk;
 const {origin,token}=JSON.parse(text);
 const out=path.resolve(root,'../artifacts/rec02');fs.mkdirSync(out,{recursive:true});
 const server=http.createServer((req,res)=>{
  const file=path.resolve(root,new URL(req.url,'http://localhost').pathname.slice(1)||'index.html');
  if(!file.startsWith(root+path.sep)||!fs.existsSync(file)||!fs.statSync(file).isFile()){res.writeHead(404);res.end();return;}
  res.setHeader('Content-Type',({'.html':'text/html','.js':'application/javascript','.css':'text/css'})[path.extname(file)]||'application/octet-stream');fs.createReadStream(file).pipe(res);
 });
 await new Promise(r=>server.listen(5500,'127.0.0.1',r));
 let browser;const results=[];
 try {
  browser=await chromium.launch({headless:true});
  for(const width of [1280,390]) {
   const context=await browser.newContext({viewport:{width,height:900}});
   await context.addInitScript(({origin,token})=>{window.FOODAI_API_BASE_URL=origin;localStorage.setItem('foodai-token',token);window.__gps=0;Object.defineProperty(navigator,'geolocation',{value:{getCurrentPosition(){window.__gps++;}}});},{origin,token});
   await context.route('**/*',route=>{const u=new URL(route.request().url());return ['127.0.0.1','localhost'].includes(u.hostname)?route.continue():route.fulfill({body:'',contentType:u.pathname.endsWith('.js')?'application/javascript':'text/css'});});
   const page=await context.newPage();const errors=[];page.on('pageerror',e=>errors.push(e.message));
   await page.goto('http://127.0.0.1:5500/#recommendations');
   await page.locator('#recommendation-form').waitFor();
   await page.locator('[name=budgetVnd]').fill('0');
   assert.equal(await page.locator('[name=budgetVnd]').evaluate(e=>e.checkValidity()),false);
   await page.locator('[name=budgetVnd]').fill('100000');
   await page.locator('#recommendation-form button').click();
   await page.getByText('Chưa đủ dữ liệu giá để đề xuất theo ngân sách.',{exact:false}).waitFor();
   await page.locator('[name=allowUnverifiedCost]').check();
   await page.locator('[name=mealCount]').fill('5');
   await page.locator('#recommendation-form button').click();
   await page.locator('.rec-dish').first().waitFor();
   assert.equal(await page.locator('.rec-dish').count(),5);
   assert.ok(await page.getByText('Chưa có dữ liệu dinh dưỡng',{exact:false}).count()>0);
   assert.ok(await page.getByText('Chưa có dữ liệu giá',{exact:false}).count()>0);
   await page.locator('.rec-dish > details').first().locator('summary').first().click();
   assert.ok(await page.locator('.rec-dish').first().locator('ol li').count()>0);
   assert.equal(await page.evaluate(()=>window.__gps),0);
   assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);
   await page.screenshot({path:path.join(out,`live-${width}.png`),fullPage:true});
   assert.deepEqual(errors,[]);
   results.push({width,strict:'INSUFFICIENT_COST_DATA',optIn:'UNVERIFIED_COST',dishes:5,unknownNutrition:true,unknownCost:true,noGps:true,noOverflow:true,noPageErrors:true});
   await context.close();
  }
  fs.writeFileSync(path.join(out,'browser-result.json'),JSON.stringify({live:true,results},null,2));
  process.stdout.write(JSON.stringify({live:true,results}));
 } finally {await browser?.close();await new Promise(r=>server.close(r));}
}
main().catch(e=>{process.stderr.write(e.message.replace(/Bearer\s+[^\s]+/g,'Bearer [redacted]'));process.exitCode=1;});
