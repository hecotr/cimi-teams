const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
(async()=>{
 const b=await chromium.launch({args:process.env.NO_GPU?['--disable-webgl']:[]});
 try{
 const p=await b.newPage({offline:true,viewport:{width:1440,height:900}});
 const errors=[];p.on('pageerror',e=>{console.log(e);errors.push(e)});
 const act=k=>p.locator('[data-act="'+k+'"]:visible').first().click();
 const tab=k=>p.locator('#workViews').getByText(k,{exact:true}).click();
 const data=()=>p.evaluate(()=>JSON.parse(localStorage.getItem('cimi.glass.workspace.v5')));
 await p.goto(pathToFileURL(process.argv[2]||'../Cimi-ryan.html').href);
 assert.equal(await p.locator('.side [data-act="page tasks"],.side [data-act="page todo"]').count(),0);
 await tab('我的待办');await p.waitForSelector('.toolbar');
 await tab('任务中心');await act('view board');await act('view list');
 await tab('总览');await act('group sales');await act('policy');await act('setPolicy 3');
 assert.equal((await data()).groups.find(g=>g.id==='sales').config.policy,'人工讨论');
 await act('issue');assert.equal(await p.inputValue('#roomPolicy'),'人工讨论');
 await p.selectOption('#roomPolicy','指定响应');await p.fill('#subject','新会话权限验证');await act('doIssue');
 await p.waitForSelector('.room-main .room-policy');
 assert.equal((await data()).tasks[0].config.policy,'指定响应');
 assert.equal(await p.locator('.composer [data-act="policy"]').count(),0);
 await act('policy');await act('setPolicy 1');await p.reload();
 assert.equal((await data()).tasks[0].config.policy,'智能路由');
 await act('identity');await act('switch lan');await act('policy');
 assert.equal(await p.locator('[data-act^="setPolicy"]').count(),0);
 await p.evaluate(()=>dispatch('setPolicy 3'));
 assert.equal(await p.evaluate(()=>context().config.policy),'智能路由');
 await act('group sales');await act('policy');assert.equal(await p.locator('[data-act^="setPolicy"]').count(),0);
 await p.evaluate(()=>dispatch('setPolicy 1'));
 assert.equal(await p.evaluate(()=>context().config.policy),'人工讨论');
 assert.deepEqual(errors,[]);console.log('workbench tabs, board, inheritance, creation, reload and non-admin guards OK');
 }finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1})
