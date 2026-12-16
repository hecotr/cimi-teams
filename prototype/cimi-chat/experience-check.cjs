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
    const p=await b.newPage({offline:true,locale:'zh-CN',viewport:{width:1440,height:900}});
    p.setDefaultTimeout(5000);
    const errors=[];
    p.on('pageerror',e=>errors.push(e.stack||e.message));
    const see=()=>p.locator('body').innerText();
    const has=async text=>assert.ok((await see()).includes(text),'missing '+text);
    const act=require('./browser-actions.cjs').navigation(p);
    const first=prefix=>p.locator('[data-act^="'+prefix+'"]:visible').first().click();
    const primary=()=>require('./browser-actions.cjs').nextWork(p);
    const dock=key=>p.locator('.detail-dock [data-act="'+key+'"]:visible').first().click();
    const send=()=>p.press('#draft','Enter');
    const fill=(k,v)=>p.fill('#'+k,v);
    const set=(width,height=820)=>p.setViewportSize({width,height});
    const next=async(n=1)=>{for(let i=0;i<n;i++)await primary()};
    const sizes=async label=>{
      for(const w of [320,375,790,791,1024,1160,1366]){
        await set(w);await p.waitForTimeout(50);
        const overflow=await p.evaluate(()=>[...document.querySelectorAll('main,.head,.desk,.desk-rail,.detail-dock,.dock-body,.team-body,.panel-body,.preview-scroll,.preview-actions,.attention,.feed,.next,.button-row,.compose-area,.record,.btn,.toolRow')].filter(el=>el.clientWidth&&el.scrollWidth>el.clientWidth+4).map(el=>el.className));
        assert.deepEqual(overflow,[],label+' at '+w);
      }
    };
    await p.goto(pathToFileURL(file).href);
    await has('需要我拍板');await sizes('agenda');
    if(process.env.CIMI_CAPTURE==='1'){
      await set(1440,900);await p.waitForTimeout(250);
      await p.screenshot({path:path.join(__dirname,'shots/desk.png')});
    }
    await act('page desk');await has('继续验收');await sizes('home');
    await act('checkpoint');await sizes('report');await has('退回修改');
    await p.locator('.decision .reject-note').click();await dock('feedback');
    await fill('noteText','希望对着报告改');await p.click('#noteSave');
    await act('returnReport 001 1');await has('返工中');await next(2);await has('退回意见');
    const preview=key=>p.locator('.preview-panel [data-act="'+key+'"]').first().click();
    await preview('version 001 1');assert.equal(await p.locator('[data-act^="acceptReport"]').count(),0);
    await has('查看待验收 v2');
    await p.locator('.decision [data-act="version 001 2"]').click();await act('acceptReport 001 2');await dock('finishReport 001 2');
    await p.reload();await has('任务已结束');await sizes('room');
    await act('page guide');await act('feedback list');await has('我的反馈 · 1');
    assert.match(await p.inputValue('#notesList'),/T-001.*退回修改/);
    await p.click('#noteClose');await sizes('guide');
    console.log('report revision, old version, persistence, feedback OK');

    await act('fresh');await act('sendDesk sales');await has('3 个百分点');
    assert.equal(await p.locator('.modal').count(),0);
    await act('quickDraft order');
    assert.match(await p.inputValue('#draft'),/查清华东/);
    await send();await p.locator('.receipt .open-room').last().click();await next();await first('storyYes ');
    await act('quickDraft goods');await send();await next();await first('storyYes ');
    await act('policy');await act('setPolicy 3');await act('quickDraft mixed');await send();
    await has('最近记录');await has('调整为前 5 款');
    await next();await first('storyYes ');await next(2);await first('storyYes ');await next(2);
    await p.reload();await next();await has('折叠伞');await preview('endPreview');
    await act('detail log');await act('detail summary');
    for(const section of ['work','files'])assert.ok(await p.isVisible('.panel [data-section='+section+']'));
    await act('page tasks');await p.goBack();await has('华东退货分析报告');
    console.log('query, group handoff, mixed messages, expert, navigation OK');

    await act('page guide');await act('launch takeover');await next(3);await first('confirmHand ');
    await next(2);await first('approve ');await has('任务已结束');
    await act('page guide');await act('launch access');await next(3);await first('grantLogs ');
    await next(3);await first('approve ');await has('任务已结束');
    await act('page guide');await act('launch nested');await next(2);await first('loop ');await next();
    await p.getByText('上游任务',{exact:true}).first().click();await next(2);await first('approve ');await has('任务已结束');
    console.log('takeover, limited grants, nested delegation OK');

    await act('page guide');await act('supply');await act('newSupply');await next(2);
    await first('impact ');await first('applyImpact ');await next(3);await dock('switch bai');await first('approve ');
    await has('任务已结束');await act('identity');await dock('switch lin');
    await act('page lab');await act('schedule');await fill('eventID','EV-SAME');await act('trigger');
    await next();await has('独立核对');await act('page lab');await act('schedule');
    await fill('eventID','EV-SAME');await act('trigger');await has('已受理该编号');
    console.log('targeted revalidation, recurring delivery, duplicate event OK');

    await act('page hub');await act('service sales');await act('doService sales');await has('8%');await dock('close');
    await act('page teams');await act('release dev');await p.selectOption('#access','项目成员');
    await act('doRelease dev');await act('service dev');await act('doService dev');await has('受理');await dock('close');
    await act('page lab');await act('evaluation');await act('compare');await has('23 分钟');await dock('close');
    await act('policyTest');await act('simulatePolicy');await has('Atlas');await dock('close');
    await act('task 042');await act('detail summary');await act('adapt 042');await act('doAdapt 042');
    await act('commitAdapt 042');await has('物流抽样');
    await act('detail summary');await first('file 042 ');await first('merge 042 ');await first('mergeFile 042 ');await has('v2');
    for(const k of ['teams','lab','hub','todo','tasks','artifacts','library']){await act('page '+k);await sizes(k)}
    await act('group sales');await sizes('group');await act('flow sales');await sizes('flow');
    await act('trial sales');await sizes('trial');await dock('close');
    assert.deepEqual(errors,[]);
    console.log('service, publishing, evaluation, adjustment, merge, responsive checks OK');
  }finally{await b.close()}
}
main().catch(e=>{console.error(e);process.exitCode=1});
