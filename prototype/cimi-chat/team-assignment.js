'use strict';

// 离线演示用岗位和业务词示例匹配职责。成员名单的排列顺序、消息中的 @ 都不决定分工。
const teamDuties=[
  [/销售|销量|数据|退货率|指标|渠道|毛利|转化率|漏斗|归因/,/数据|分析|统计/,'核对数据与统计口径'],
  [/售后|投诉|物流|配送|退货|库存|促销|双十二|运营/,/运营|售后|物流/,'核查运营情况和影响范围'],
  [/代码|修复|开发|接口|实现/,/开发|实现/,'核查实现并处理问题'],
  [/运行日志|监控|观测|链路|超时/,/观测|日志|监控/,'核对运行记录'],
  [/测试|回归|独立验证/,/测试|独立验证/,'独立验证并记录结果'],
  [/资质|证照/,/资质|证照/,'核验资质材料'],
  [/收款|财务|账户/,/财务|收款/,'复核财务信息'],
  [/数据库|慢查询/,/数据库/,'诊断数据库问题']
];
function assignmentHint(g,cfg){
  const first=cfg.stages[0],lead=cfg.mode==='中心化'&&cfg.lead;
  const action=lead?'由 '+nameOf(lead)+' 协调分工':['圆桌讨论','Council'].includes(cfg.mode)?'成员分别提出意见，再汇总':
    ['自定义策略','Custom'].includes(cfg.mode)?'按已配置的团队规则分工':'按成员职责分工或开放认领';
  return g.name+'承接任务，'+action+'。'+(first?'「'+first.name+'」阶段采用'+first.mode+'。':'');
}
function assignTeamWork(t){
  const cfg=t.config,stage=currentStage(t),mode=stage?.mode||cfg.mode;
  const pool=(stage?.actors||t.members).filter(k=>t.members.includes(k)&&people[k]&&!people[k].locked&&
    !t.discussionGuests?.includes(k)&&k!=='guest');
  const role=k=>t.roles?.[k]||people[k].role;
  const lead=(mode==='中心化'||cfg.mode==='中心化')&&t.members.includes(cfg.lead)?cfg.lead:'';
  const outputName=['成果报告','任务交付报告','任务成果','成果说明','服务交付摘要'].includes(t.expected)?'':t.expected;
  const topic=stage?stage.goal:[t.name,t.goal,outputName].join(' ').replace(/@\S+/g,'').trim();
  const start=t.steps.length,parts=[];
  const add=(name,who='',depends=[],candidates=pool)=>{
    const state=who&&!depends.length&&parts.length<cfg.parallel?'running':'open';
    const step=work(name,who,state,depends);
    step.teamPlanned=true;
    if(stage)step.stage=t.stage;
    if(!who)step.candidates=[...candidates];
    parts.push(step);
  };
  if(!pool.length){
    t.state='blocked';t.fault='members';
    post(t,'cimi','当前阶段没有可分工的成员，请检查参与者和授权。');
    log(t,'缺少可用的阶段参与者，已停止派工','分工');return;
  }
  const council=['圆桌讨论','Council'].includes(mode);
  const split=council||mode==='并行协作'||mode==='交叉评审';
  if(split){
    const verb=council?'提出意见':mode==='交叉评审'?'独立评审':'提交材料';
    // 有明确阶段时以该阶段参与者为准。直接开圆桌时，发起人可在会话中补充意见。
    const members=stage||pool.length===1?pool:pool.filter(k=>k!==t.owner);
    for(const k of members)add((stage?.goal||t.name)+' · '+role(k)+' · '+verb,k);
    if(!stage&&members.length>1){
      const writer=members.filter(k=>/汇总|报告|撰写/.test(role(k)));
      add('汇总各方意见和分歧',writer.length===1?writer[0]:'',parts.map((_,i)=>start+i),pool);
    }
  }else if(mode==='BuildReview'&&!stage){
    const author=pool.find(z=>/开发|实现/.test(role(z)));
    const reviewer=pool.find(z=>z!==author&&/评审|验证|测试/.test(role(z)));
    add('实现 · '+t.name,author);
    add('独立审阅 · '+t.name,reviewer,[start],pool.filter(z=>z!==author));
  }else if(['自定义策略','Custom'].includes(mode)){
    // 不把自由文本当成已获授权的派工指令。
    add('按团队规则确认分工 · '+t.name,'',[],pool);
  }else{
    const matches=re=>pool.filter(k=>re.test(role(k)));
    const select=(name,possible,depends=[])=>{
      const candidates=possible.length?possible:pool;
      if(candidates.length===1)add(name,candidates[0],depends);
      else if(mode==='中心化'&&lead&&candidates.includes(lead))add(name,lead,depends);
      else if(candidates.every(bot)){
        // 候选人全是 Agent 时，由当前负载较小的成员处理，同负载按稳定的成员编号排序。
        const load=k=>D.tasks.reduce((n,task)=>n+(live(task)?activeSteps(task).filter(s=>s.who===k).length:0),0)+parts.filter(s=>s.who===k).length;
        const available=[...candidates].sort((a,b)=>load(a)-load(b)||a.localeCompare(b));
        add(name,available[0],depends);
      }else add(name,'',depends,candidates);
    };
    if(stage){
      const skill=teamDuties.find(([words])=>words.test(topic));
      const writing=/汇总|报告|撰写|结论/.test(topic);
      select(stage.goal,skill?matches(skill[1]):writing?matches(/撰写|报告|汇总/):[]);
    }else{
      for(const [words,skill,job] of teamDuties){
        if(!words.test(topic))continue;
        const candidates=matches(skill);
        if(candidates.length){
          const detail=job==='核查运营情况和影响范围'&&/售后|投诉/.test(topic)?'核查售后记录和影响范围':job;
          select(detail,candidates);
        }
      }
      const writers=matches(/报告|撰写|汇总/);
      const output=topic.match(/执行计划|分析报告|报告|汇总|周报|文案/)?.[0];
      if(writers.length&&output){
        const deps=parts.map((_,i)=>start+i);
        select(output==='汇总'?'汇总工作结果':'整理'+output,writers,deps);
      }
      if(!parts.length)select(t.name,pool.filter(k=>topic.includes(role(k))));
    }
  }
  t.steps.push(...parts);
  const plan=parts.map(s=>(s.depends.length?'待上述工作完成，':'')+(s.who?'由 '+nameOf(s.who)+' 负责':'开放认领')+'「'+s.name+'」。').join('\n');
  const context=stage?'「'+stage.name+'」阶段采用'+mode:G(t.team).name+'已接到任务';
  const note=mode==='自定义策略'?'团队规则为「'+cfg.rule+'」。请按规则确认分工。':
    lead?'由 '+nameOf(lead)+' 协调。':split?'各成员分别提交结果。':'团队按职责分工。';
  post(t,bot(lead)?lead:'cimi',context+'，'+(bot(lead)?'我来协调分工。':note)+'\n'+plan);
  log(t,(stage?stage.name+' · ':'')+mode+' · '+plan,'分工');
}
