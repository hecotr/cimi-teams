'use strict';
// Exercise the real screens in a new, offline browser context. No development server required.
const {chromium}=require('playwright');
const path=require('node:path');
const {pathToFileURL}=require('node:url');
const assert=require('node:assert/strict');

async function main(){
  const file=path.resolve(process.argv[2]||path.join(__dirname,'index.html'));
  const b=await chromium.launch({headless:true,channel:process.env.BROWSER_CHANNEL||(process.platform==='win32'?'msedge':undefined)});
  try{
    const context=await b.newContext({offline:true,locale:'zh-CN',viewport:{width:1440,height:900}});
    const p=await context.newPage();
    p.setDefaultTimeout(5000);
    const errors=[];
    p.on('pageerror',e=>errors.push(e.stack||e.message));
    const see=()=>p.locator('body').innerText();
    const has=async text=>assert.ok((await see()).includes(text),'missing '+text);
    const act=require('./browser-actions.cjs').navigation(p);
    const dock=key=>p.locator('.detail-dock [data-act="'+key+'"]:visible').first().click();
    const send=()=>p.press('#draft','Enter');
    const fill=(k,v)=>p.fill('#'+k,v);
    const set=(width,height=820)=>p.setViewportSize({width,height});
    const sizes=async label=>{
      for(const w of [320,375,790,791,1024,1160,1366]){
        await set(w);await p.waitForTimeout(50);
        const overflow=await p.evaluate(()=>[...document.querySelectorAll('main,.head,.desk,.desk-rail,.detail-dock,.dock-body,.team-body,.panel-body,.preview-scroll,.preview-actions,.attention,.feed,.next,.button-row,.compose-area,.record,.btn,.toolRow')].filter(el=>el.clientWidth&&el.scrollWidth>el.clientWidth+4).map(el=>el.className));
        assert.deepEqual(overflow,[],label+' at '+w);
      }
    };
    await p.goto(pathToFileURL(file).href);
    const read=()=>p.evaluate(()=>JSON.parse(localStorage.getItem('cimi.teams.workspace.v5')));
    const task=async k=>(await read()).tasks.find(t=>t.id===k);
    const team=async k=>(await read()).groups.find(g=>g.id===k);
    const choose=(id,v)=>p.selectOption('#'+id,v);
    const check=(name,v)=>p.check('input[name="'+name+'"][value="'+v+'"]');
    const panel=()=>p.locator('.panel').innerText();
    const noDialog=async()=>assert.equal(await p.locator('.modal').count(),0);
    const before=await read();
    // Reproduce the previous browser's persisted workspace without clearing it.
    await p.evaluate(()=>{
      const key='cimi.teams.workspace.v5',data=JSON.parse(localStorage.getItem(key));
      delete data.library;
      for(const r of [...data.groups,...data.tasks]){
        delete r.resources;delete r.references;
        if(r.config.stages.length)r.config.mode='阶段协作';
      }
      data.drafts.sales='原有讨论草稿';localStorage.setItem(key,JSON.stringify(data));
      localStorage.setItem('cimi.teams.feedback.v1',JSON.stringify([{text:'旧意见',place:'工作台',when:'昨天'}]));
    });
    await p.reload();
    await act('feedback list');assert.match(await p.inputValue('#notesList'),/旧意见/);
    await p.click('#noteToggle');await fill('noteText','反馈的半句话');
    await p.click('#noteToggle');await p.click('#noteToggle');
    assert.equal(await p.inputValue('#noteText'),'反馈的半句话');await p.click('#noteClose');

    await act('page desk');await act('hint ask');const query=await p.inputValue('#desk-text');
    await choose('deskTeam','dev');await choose('deskTeam','sales');
    assert.equal(await p.inputValue('#desk-text'),query);
    assert.equal((await team('sales')).messages.length,before.groups.find(g=>g.id==='sales').messages.length);
    await act('sendDesk sales');await noDialog();
    assert.match(p.url(),/#room\/sales\/chat/);assert.match(await p.innerText('.feed'),/上升 3 个百分点/);
    assert.equal(await p.inputValue('#draft'),'原有讨论草稿');
    assert.equal((await read()).tasks.length,before.tasks.length);
    assert.equal((await team('sales')).messages.at(-2).body,query);
    await p.locator('.side [data-act="switchGroup"]').click();await p.locator('#pop [data-act="group dev"]').click();
    assert.match(p.url(),/#room\/dev/);await fill('draft','开发讨论草稿');
    await p.locator('.head [data-act="switchGroup"]').click();await p.locator('#pop [data-act="group sales"]').click();
    assert.equal(await p.inputValue('#draft'),'原有讨论草稿');
    await act('invite sales');await fill('searchPeople','夏知遥');assert.equal(await p.locator('.picker:has(#searchPeople) .choice:visible').count(),1);await check('roster','xia');
    await fill('searchPeople','找不到的人');assert.ok(await p.isVisible('.picker:has(#searchPeople) .no-results'));await fill('searchAgents','sage');assert.equal(await p.locator('.picker:has(#searchAgents) .choice:visible').count(),1);await check('roster','sage');
    assert.match(await p.innerText('.picker:has(#searchAgents) .chosen-count'),/已选 4/);
    await fill('searchAgents','Orbit');assert.ok(await p.isDisabled('input[value=orbit]'));
    await act('saveTeam');
    for(const z of ['xia','sage']){
      assert.ok((await team('sales')).members.includes(z));assert.ok(!(await task('042')).members.includes(z));
    }
    console.log('workspace upgrade, feedback drafts, direct public chat, switcher and invitations OK');

    await act('task 001');await act('detail summary');
    assert.equal(await p.locator('#draft').count(),0);
    await fill('decisionNote','请补充改善建议');await p.locator('.decision .reject-note').click();
    assert.equal(await p.inputValue('#reason'),'请补充改善建议');
    await dock('returnReport 001 1');await fill('draft','当前进展如何？');
    await p.locator('.panel .filelink',{hasText:'汇总一页报告'}).first().click();await noDialog();
    assert.match(await panel(),/5% 升至 8%/);assert.ok(await p.isEditable('#draft'));
    await send();assert.match(await p.innerText('.feed'),/最近记录/);assert.match(await panel(),/汇总一页报告/);
    await act('endPreview');assert.ok(await p.isVisible('.panel [data-act="detail summary"].on'));
    await p.locator('.panel [data-act="version 001 1"]').click();await noDialog();
    await p.locator('.preview-scroll details summary').first().click();await fill('draft','任务进度如何？');await send();
    assert.ok(await p.isVisible('.preview-scroll details[open]'));
    await act('feedback');await has('华东退货分析报告 · v1');await fill('noteText','看报告');await p.click('#noteSave');
    await sizes('preview');await act('endPreview');await act('task 042');await act('detail context');
    assert.match(await panel(),/4\.8%/);assert.match(await panel(),/待确认/);
    await p.locator('.panel [data-act^="file 042 "]').first().click();await noDialog();await act('endPreview');
    assert.ok(await p.isVisible('.panel [data-act="detail context"].on'));
    await p.locator('.panel details').first().locator('summary').click();await act('reference 042 metric');
    assert.equal((await task('042')).references[0].id,'metric');
    await act('group sales');await act('bind sales');await p.uncheck('input[name="resource"][value="metric"]');await act('saveTeam');
    assert.ok(!(await team('sales')).resources.some(r=>r.id==='metric'));await p.reload();
    await act('task 042');await act('detail context');assert.match(await panel(),/经营指标知识库/);
    assert.equal((await task('042')).references.length,1);
    console.log('side-by-side previews, sending during reading, evidence and resource snapshot OK');

    await act('page tasks');await act('view board');await choose('teamFilter','sales');
    assert.equal(await p.locator('.board-card').count(),3);
    await fill('filterText','042');assert.equal(await p.locator('.board-card').count(),1);
    await act('view teams');assert.equal(await p.locator('.record-group').count(),1);
    await act('view board');await sizes('board');await p.locator('.board-card').click();assert.match(p.url(),/#room\/042/);
    await act('page artifacts');await act('view teams');await choose('teamFilter','dev');
    assert.equal(await p.locator('.record-group').count(),1);assert.match(await p.innerText('#pageContent'),/支付修复包/);
    await p.locator('#pageContent [data-act="version 108 2"]').click();await noDialog();assert.match(await panel(),/支付修复包/);
    await act('page library');await act('addResource');await choose('resourceType','文档');
    await fill('resourceName','新规范');await fill('resourceSource','团队文件夹');await fill('resourceBody','核验摘要');
    await dock('saveResource');await check('boundTeam','lab');await dock('setTeams '+(await read()).library[0].id);
    assert.ok((await team('lab')).resources.some(r=>r.name==='新规范'));
    await act('filter 代码库');assert.match(await p.innerText('#pageContent'),/交易服务代码库/);
    await act('page teams');await p.locator('main [data-act="createGroup"]').click();await sizes('create');
    await fill('teamName','反馈验证组');await choose('mode','中心化');await choose('teamWorkflow','supplier');await act('teamSection members');
    await fill('searchPeople','采购');await check('roster','bai');await fill('searchAgents','Pico');await check('roster','pico');
    await act('teamSection basic');await choose('teamLead','pico');await act('teamSection resources');await fill('searchResources','交易服务');assert.equal(await p.locator('.picker:has(#searchResources) .choice:visible').count(),1);await check('resource','trade');
    await fill('searchResources','新规范');await check('resource',(await read()).library[0].id);
    await act('saveTeam');const added=(await read()).groups.find(g=>g.name==='反馈验证组');
    assert.equal(added.resources.length,2);assert.ok(added.members.includes('bai'));assert.equal(added.config.lead,'pico');
    assert.equal(added.config.mode,'中心化');assert.equal(added.config.stages.length,3);
    await act('flow '+added.id);await choose('mode','圆桌讨论');await choose('preset','free');
    assert.equal(await p.inputValue('#mode'),'圆桌讨论');assert.equal(await p.inputValue('#policy'),'Leader 响应');
    await act('addStage');assert.equal(await p.inputValue('#mode'),'圆桌讨论');await act('removeStage');
    assert.equal(await p.inputValue('#mode'),'圆桌讨论');await choose('preset','native');
    await act('enableFlow '+added.id);await dock('activate');const updated=await team(added.id);
    assert.equal(updated.config.stages.length,5);assert.equal(updated.config.mode,'圆桌讨论');
    assert.equal(updated.config.policy,'Leader 响应');assert.equal(updated.config.lead,'pico');
    await fill('draft','请交办核验规范');await send();const work=(await read()).tasks[0];
    assert.equal(work.team,added.id);assert.equal(work.config.mode,'圆桌讨论');assert.equal(work.resources.length,2);
    await act('task '+work.id);await act('detail context');await has('新规范');
    await act('task 001');await act('version 001 1');
    assert.ok(await p.isVisible('.preview-panel'));
    const other=await context.newPage();
    await other.goto(pathToFileURL(file).href);
    await other.evaluate(()=>{
      const key='cimi.teams.workspace.v5',d=JSON.parse(localStorage.getItem(key));
      d.tasks.find(t=>t.id==='001').grant=false;
      localStorage.setItem(key,JSON.stringify(d));
    });
    await p.locator('.preview-panel').waitFor({state:'detached'});
    assert.doesNotMatch(await panel(),/退货率从 5% 升至 8%/);
    await other.close();
    assert.deepEqual(errors,[]);
    console.log('board, team filters, version links, searchable rosters, resources, mode and workflow independence OK');
  }finally{await b.close()}
}
main().catch(e=>{console.error(e);process.exitCode=1});
