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
    const task=async id=>(await read()).tasks.find(t=>t.id===id);
    const post=async text=>{await p.fill('#draft',text);await act('send')};
    const last=async()=>(await read()).tasks[0];
    const plan=t=>t.steps.map(({who,depends})=>({who,depends}));
    const finish=async(t,i)=>{
      const key=t.id+' '+t.steps[i].id;
      await act('work '+key);await act('finish '+key);
    };
    const create=async(name,flow)=>{
      await act('issue');
      assert.equal(await p.locator('#worker').count(),0);
      await p.fill('#subject',name);
      if(flow)await choose('workflow',flow);
      await act('doIssue');
      return last();
    };
    await p.goto(url+'#room/sales/chat');
    const request='请核查售后投诉，给我一份报告。';
    await post('@Atlas '+request);
    const chat=await last();
    assert.deepEqual(plan(chat),[{who:'pico',depends:[]},{who:'echo',depends:[0]}]);
    assert.equal(chat.team,'sales');
    const sales=(await read()).groups.find(g=>g.id==='sales');
    assert.equal(sales.messages.at(-1).from,'atlas');
    await post('@Echo '+request);
    assert.deepEqual(plan(await last()),plan(chat));
    assert.deepEqual(plan(await create(request)),plan(chat));
    await act('group sales');await act('issue');
    await p.check('input[name=startMode][value=discuss]');
    await p.fill('#subject','售后投诉');await act('doIssue');
    const pending=await last();
    assert.equal(pending.steps.length,0);
    await post('开始执行，'+request);
    assert.equal((await last()).id,pending.id);
    assert.deepEqual(plan(await last()),plan(chat));
    console.log('mentions, form and deferred launch result in the same team assignments');

    await act('group sales');
    const shared=await create('核对双十二各渠道销售数据和售后情况，给我一份复盘报告');
    assert.deepEqual(plan(shared),[{who:'atlas',depends:[]},{who:'pico',depends:[]},{who:'echo',depends:[0,1]}]);
    await act('tab work');await finish(shared,0);
    assert.equal((await last()).steps[2].state,'open');
    await finish(shared,1);
    assert.equal((await last()).steps[2].state,'running');
    await finish(shared,2);
    assert.equal((await last()).steps.filter(s=>s.state==='done').length,3);
    await act('group sales');const solo=await create('核查库存');
    assert.deepEqual(plan(solo),[{who:'pico',depends:[]}]);
    await act('group sales');const open=await create('筹备全员例会');
    assert.equal(open.steps[0].who,'');await act('group sales');
    const claim=open.id+' '+open.steps[0].id;
    await act('claim '+claim);await act('take '+claim);
    assert.equal((await last()).steps[0].who,'lin');
    assert.equal((await last()).team,'sales');
    console.log('parallel checks, dependent summary, single member and claim from team chat OK');

    await act('flow sales');await choose('mode','中心化');await choose('lead','echo');
    await act('enableFlow sales');await act('activate');
    const central=await create('核查售后投诉');
    assert.equal(central.messages.at(-1).from,'echo');
    assert.deepEqual(plan(central),[{who:'pico',depends:[]}]);
    assert.equal((await task(chat.id)).config.mode,'去中心化');
    await act('group sales');await act('issue');await choose('workflow','round');
    assert.match(await p.innerText('#assignmentHint'),/Echo.*圆桌讨论/);
    await p.fill('#subject','核查售后投诉');await act('doIssue');
    const round=await last();
    assert.equal(round.config.mode,'中心化');
    assert.deepEqual(round.steps.map(s=>s.who).sort(),round.config.stages[0].actors.slice().sort());
    await act('group sales');await act('issue');await choose('workflow','supplier');
    await p.fill('#subject','准入材料');await act('doIssue');
    const staged=await last();
    assert.equal(staged.steps[0].stage,0);
    assert.ok(staged.steps.length===1);
    console.log('leader, stage override, existing configuration snapshot and single-stage launch OK');
    assert.deepEqual(errors,[]);
  }finally{await b.close()}
}
main().catch(e=>{console.error(e);process.exitCode=1});
