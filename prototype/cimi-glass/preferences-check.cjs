'use strict';
// Exercise the real screens in a new, offline browser context. No development server required.
const {chromium}=require('playwright');
const path=require('node:path');
const {pathToFileURL}=require('node:url');
const assert=require('node:assert/strict');

async function main(){
  const file=path.resolve(process.argv[2]||path.join(__dirname,'index.html'));
  const b=await chromium.launch({args:process.env.NO_GPU?['--disable-webgl']:[],headless:true,channel:process.env.BROWSER_CHANNEL||(process.platform==='win32'?'msedge':undefined)});
  try{
    const context=await b.newContext({offline:true,locale:'zh-CN',viewport:{width:1440,height:900}});
    const p=await context.newPage();
    p.setDefaultTimeout(5000);
    const errors=[];
    p.on('pageerror',e=>errors.push(e.stack||e.message));
    const url=pathToFileURL(file).href;
    const act=key=>p.locator('[data-act="'+key+'"]:visible').first().click();
    const choose=(id,v)=>p.selectOption('#'+id,v);
    const read=()=>p.evaluate(()=>JSON.parse(localStorage.getItem('cimi.glass.workspace.v5')));
    const sales=async()=>(await read()).groups.find(g=>g.id==='sales').messages;
    const task=async id=>(await read()).tasks.find(t=>t.id===id);
    const post=async text=>{await p.fill('#draft',text);await act('send')};
    const tab=k=>act('settingsTab '+k);

    await p.goto(url+'#room/sales/chat');
    const original=await read();
    const count=original.tasks.length;
    const q='上周华东退货率是多少？';
    await post(q);await post(q);
    assert.equal(await p.locator('.next-suggestion').count(),2);
    await act('settings');
    assert.equal(await p.locator('#dock .detail-dock').count(),0);
    await choose('landing','tasks');await choose('deskTeam','sales');
    await p.uncheck('#showRail');await p.uncheck('#panel');
    await tab('chat');await choose('shortcut','ctrl');await p.uncheck('#suggestions');
    await tab('tasks');await choose('tasks','board');await choose('artifacts','teams');
    await p.uncheck('#notifyTodo');await p.uncheck('#badges');
    await p.reload();assert.match(p.url(),/#page\/settings\/tasks/);
    assert.equal(await p.inputValue('#tasks'),'board');
    assert.equal(await p.locator('.navitem .counter,.room .lit').count(),0);
    await tab('account');
    for(const key of ['account','chat','tasks','general']){
      await tab(key);
      for(const width of [320,390,791,1024,1440]){
        await p.setViewportSize({width,height:820});
        const overflow=await p.evaluate(()=>[...document.querySelectorAll('.preferences,.pref-main,.pref-nav,.pref-row,.head')].filter(el=>el.clientWidth&&el.scrollWidth>el.clientWidth+2).map(el=>el.className));
        assert.deepEqual(overflow,[],key+' at '+width);
      }
    }
    await act('settingsBack');await p.waitForSelector('#draft');
    assert.equal(await p.locator('.next-suggestion,.panel').count(),0);
    await p.fill('#draft','仅讨论');await p.press('#draft','Enter');
    assert.equal(await p.inputValue('#draft'),'仅讨论\n');
    await p.press('#draft','Control+Enter');assert.equal(await p.inputValue('#draft'),'');
    await act('page desk');assert.equal(await p.inputValue('#deskTeam'),'sales');
    assert.ok(await p.isHidden('.desk-rail'));
    await act('page artifacts');assert.ok(await p.isVisible('.record-group'));
    await p.goto(url);await p.waitForSelector('.task-board');
    await act('settings');await tab('account');await p.locator('.pref-link[data-act=identity]').click();
    await act('switch lan');await tab('chat');assert.equal(await p.inputValue('#shortcut'),'enter');
    assert.ok(await p.isChecked('#suggestions'));
    await act('identity');await act('switch lin');
    assert.equal(await p.inputValue('#shortcut'),'ctrl');await p.check('#suggestions');
    await choose('shortcut','enter');await act('group sales');
    assert.deepEqual((await read()).groups[0].config,original.groups[0].config);
    console.log('Teams settings, responsive sections, persistence, views, toggles and identities OK');

    const replies=(await sales()).filter(m=>m.metric);
    await act('quickDraft order');
    assert.ok(await p.isVisible('.composer .quote'));
    assert.match(await p.innerText('#routeHint'),/创建任务/);
    assert.equal((await read()).tasks.length,count);
    await act('send');
    assert.equal((await read()).tasks.length,count+1);
    const created=(await read()).tasks[0];
    assert.equal((await sales()).find(m=>m.id===replies[0].id).follow,created.id);
    assert.equal((await sales()).find(m=>m.id===replies[1].id).follow,undefined);
    assert.equal(await p.locator('#arrival').count(),0);
    assert.ok((await read()).todos.some(a=>a.tid===created.id&&!a.answer));
    await post('暂不创建任务，先讨论发货时效。');
    await post('今天我整理完了一份各渠道退货明细清单。');
    await post('需要创建一个任务吗？');
    assert.equal((await read()).tasks.length,count+1);
    await post('给 T-042 补充一条信息，华东仓周日盘点。');
    const before=(await task('042')).sources;
    assert.ok(before.includes((await sales()).at(-1).id));
    await post('补充到 T-108，请查清原因。');
    assert.equal((await read()).tasks.length,count+1);
    assert.equal((await task('108')).sources.length,original.tasks.find(t=>t.id==='108').sources.length);
    await post('周日盘点从下午两点开始');
    const source=(await sales()).at(-1).id;
    const line=p.locator('#m'+source);
    await line.hover();await line.locator('.msg-tools [data-act^="msgMenu "]').click();
    await act('addToTask '+source);
    await act('doIssue');assert.ok(await p.isVisible('#relation'));
    await choose('relation','042');await act('doIssue');await p.waitForURL('**#room/042/chat');
    assert.equal((await read()).tasks.length,count+1);
    assert.ok((await task('042')).sources.includes(source));
    assert.ok(!(await task(created.id)).sources.includes(source));
    console.log('suggested draft, original query, no accidental creation, scoped task updates OK');

    await act('group sales');
    await post('帮我整理一份各渠道退货明细清单。');
    assert.equal((await read()).tasks.length,count+2);
    await p.fill('#draft','这条草稿留在群里');
    await act('page desk');await p.fill('#desk-text','请整理本周门店清单');
    await act('issue');assert.equal(await p.inputValue('#goal'),'请整理本周门店清单');
    assert.equal(await p.inputValue('#groupKey'),'sales');
    assert.equal(await p.locator('#relation').count(),0);
    await p.fill('#subject','门店清单');await act('doIssue');
    const submitted=await read();
    assert.equal(submitted.tasks.length,count+3);
    assert.equal(submitted.tasks[0].name,'门店清单');
    assert.equal(submitted.drafts.sales,'这条草稿留在群里');
    assert.equal(submitted.drafts.desk,'');
    console.log('natural language and task form creation, desk and room draft separation OK');
    assert.deepEqual(errors,[]);
  }finally{await b.close()}
}
main().catch(e=>{console.error(e);process.exitCode=1});
