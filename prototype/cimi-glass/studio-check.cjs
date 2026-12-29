const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
(async()=>{
 const b=await chromium.launch({args:process.env.NO_GPU?['--disable-webgl']:[],headless:true});
 try{
  const p=await b.newPage({offline:true,viewport:{width:1440,height:900}});
  p.setDefaultTimeout(20000);
  const act=a=>p.locator('[data-act="'+a+'"]:visible').first().click();
  await p.goto(pathToFileURL(process.argv[2]||'index.html').href);
  await act('task 001');
  assert.equal(await p.locator('.brief').count(),1);
  await act('history 001');
  assert.ok(await p.locator('.feed .msg').count()>7);
  await act('history 001');
  assert.equal(await p.locator('.feed .msg').count(),1);
  await act('page desk');await act('checkpoint');await act('wideRead');
  assert.ok(await p.isHidden('.room-main'));
  assert.ok((await p.locator('.preview-panel').boundingBox()).width>1200);
  await act('wideRead');assert.ok(await p.isVisible('.room-main'));
  assert.ok(await p.evaluate(()=>Object.keys(localStorage).every(k=>!k.startsWith('cimi.teams.'))));
  console.log('Glass history, report reading and storage isolation OK');
 }finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
