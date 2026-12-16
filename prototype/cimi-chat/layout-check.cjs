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
    // 第一轮原型的版本和身份仍能从工作台回访。
    await set(1440,900);
    const noModal=async()=>assert.equal(await p.locator('dialog:visible,[aria-modal=true],.shade,.modal,#app[inert]').count(),0);
    const sideBySide=async()=>{
      const main=await p.locator('main').boundingBox(),tools=await p.locator('#dock').boundingBox();
      assert.ok(main&&tools&&main.x+main.width<=tools.x+1);
      await noModal();
    };
    await noModal();await act('page desk');
    const input=await p.locator('#desk-text').boundingBox(),rail=await p.locator('.desk-rail').boundingBox();
    assert.ok(input.x+input.width<rail.x);
    assert.match(await p.innerText('.desk-rail'),/我的待办[\s\S]*我参与的任务/);
    await fill('desk-text','先留在草稿');await act('deskFold');assert.ok(await p.isHidden('.desk-rail'));
    await p.reload();assert.ok(await p.isHidden('.desk-rail'));await act('deskFold');
    assert.equal(await p.inputValue('#desk-text'),'先留在草稿');
    await act('page tasks mine');assert.equal(await p.innerText('.toolbar .on'),'我参与');await act('page desk');
    await act('checkpoint');await act('acceptReport 001 1');await sideBySide();await dock('finishReport 001 1');
    await act('task 001');await act('detail summary');await act('control 001');await sideBySide();
    assert.match(await p.innerText('#dock'),/已完成/);
    await dock('manage 001');assert.equal(await p.locator('#dock [data-act="updateTask"]').count(),0);await has('只供回看');
    await dock('close');assert.ok(await p.isVisible('.panel [data-act="detail summary"].on'));
    console.log('minimal desk, right rail, saved draft, completed task controls OK');

    await act('task 042');
    for(const tab of ['summary','context','log']){
      await act('detail '+tab);
      assert.equal(await p.locator('.panel [data-act^="manage "],.panel [data-act^="control "],.panel [data-act^="snapshot "]').count(),0);
      assert.equal(await p.locator('.head [data-act="roomMore"]').count(),1);
      assert.equal(await p.locator('.panel-top .tabs button').count(),3);
      assert.equal(await p.locator('.room-main>.tabs').count(),0);
    }
    await act('control 042');await sideBySide();await dock('manage 042');
    await fill('reason','我还在核对');await fill('draft','查一下进度');await send();
    assert.match(await p.innerText('.feed'),/最近记录/);
    assert.equal(await p.inputValue('#reason'),'我还在核对');
    await dock('snapshot 042');await has('团队版本');await dock('manage 042');
    assert.equal(await p.inputValue('#reason'),'我还在核对');
    await dock('feedback');await noModal();await p.click('#noteClose');
    assert.equal(await p.inputValue('#reason'),'我还在核对');
    await dock('control 042');await sizes('task controls');await dock('close');
    await set(1440,900);await act('detail log');await act('control 042');await p.keyboard.press('Escape');
    assert.ok(await p.isVisible('.panel [data-act="detail log"].on'));
    console.log('single management entry, non-blocking task controls, chat and settings drafts OK');

    await act('page teams');await act('teamConfig sales');await noModal();
    await act('teamSection resources');assert.match(p.url(),/#team\/sales\/resources/);
    await p.reload();assert.ok(await p.isVisible('#searchResources'));
    await choose('resourceKind','代码库');
    assert.equal(await p.locator('.team-resources .choice:visible').count(),2);
    await check('resource','trade');await act('unbind weekly');
    await act('teamSection basic');await fill('teamName','待核对的团队名');await act('teamSection resources');
    await act('addResource');await sideBySide();await choose('resourceType','文档');
    await fill('resourceName','经营口径补充');await fill('resourceSource','示例文档');await fill('resourceBody','仅供本地复测');
    await dock('saveResource');assert.match(await p.innerText('#selectedResources'),/经营口径补充/);
    await act('teamSection basic');assert.equal(await p.inputValue('#teamName'),'待核对的团队名');
    await act('cancelTeam');assert.equal((await team('sales')).name,'经营分析团队');
    assert.ok(!(await team('sales')).resources.some(x=>x.name==='经营口径补充'));
    await act('bind sales');await check('resource',(await read()).library[0].id);await act('saveTeam');
    assert.ok((await team('sales')).resources.some(x=>x.name==='经营口径补充'));
    assert.ok(!(await task('042')).resources.some(x=>x.name==='经营口径补充'));
    await act('page teams');await p.locator('main [data-act=createGroup]').click();await noModal();
    await fill('teamName','临时草稿');await act('saveTeam');assert.ok(await p.isVisible('#searchAgents'));
    await sizes('members');await act('teamSection resources');await sizes('resources');await act('teamSection basic');
    assert.equal(await p.inputValue('#teamName'),'临时草稿');
    await act('cancelTeam');await act('task 042');await set(390,844);
    await act('control 042');await noModal();await has('运行与权限');await dock('close');
    assert.ok(await p.isEditable('#draft'));
    console.log('team page tabs, deep link, resource creation, binding, cancel, mobile return OK');
    const checkSide=async (body,right)=>{
      const msg=p.locator('.feed .msg').filter({hasText:body}).last();
      const avatar=await msg.locator(':scope > .sender, :scope > .avatar').boundingBox();
      const bubble=await msg.locator('.body').boundingBox();
      assert.ok(right?bubble.x+bubble.width<=avatar.x:avatar.x+avatar.width<=bubble.x,body);
    };
    await fill('draft','现在进度怎么样？');await send();
    await checkSide('现在进度怎么样？',true);await checkSide('最近记录',false);
    await act('nav');await act('settings');await act('settingsTab chat');await choose('messageSide','left');await act('settingsBack');await p.waitForSelector('#draft');
    await p.reload();await checkSide('现在进度怎么样？',false);
    await set(1440,900);await act('group sales');
    await checkSide('帮我看看各区域的变化',false);
    await act('identity');await dock('switch lan');
    await checkSide('补进周报模板',true);await checkSide('帮我看看各区域的变化',false);
    await act('identity');await dock('switch lin');
    await act('settings');await act('settingsTab chat');assert.equal(await p.inputValue('#messageSide'),'left');
    await choose('messageSide','right');await act('settingsBack');await p.waitForSelector('#draft');await p.reload();
    await checkSide('帮我看看各区域的变化',true);await checkSide('华东增幅最明显',false);
    const count=(await read()).tasks.length;
    await fill('draft','上周华东地区的退货率是多少？');await send();
    await checkSide('上周华东地区的退货率是多少',true);await checkSide('上升 3 个百分点',false);
    await act('quickDraft order');const order=await p.inputValue('#draft');
    assert.match(order,/请查清华东退货率/);
    await p.locator('.composer [data-act="issue"]').click();
    assert.equal(await p.inputValue('#goal'),order);
    assert.equal(await p.locator('#relation').count(),0);
    await dock('close');await act('routeMenu');await act('chooseRoute link');
    await choose('relation','042');assert.equal(await p.inputValue('#more'),order);
    assert.equal(await p.locator('#subject').count(),0);
    await dock('close');assert.equal((await read()).tasks.length,count);
    await send();assert.equal((await read()).tasks.length,count+1);
    await sizes('chat with task receipt');
    console.log('personal message alignment, mobile settings, handoff draft and task form OK');
    assert.deepEqual(errors,[]);
  }finally{await b.close()}
}
main().catch(e=>{console.error(e);process.exitCode=1});
