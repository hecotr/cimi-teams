"""Build the local Teams evidence packet. Never read account files or collect form values."""
import csv
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
from collections import defaultdict
from pathlib import Path

here = Path(__file__).resolve().parent
web = here.parents[1]
root = web.parents[1]
src = web / 'test-results/production'
draft = '--draft' in sys.argv
runtime = root / '.trellis/.runtime'
release = (runtime / 'teams-acceptance/revision').read_text().strip()
dest = runtime / 'report-draft' if draft else root / 'outputs' / ('cimi-teams-' + release)
proof = dest / 'evidence'
proof.mkdir(parents=True, exist_ok=True)
audit = web / 'tests/audit'
read = lambda path: path.read_text(encoding='utf-8').strip()
lines = lambda path: [s.split('|') for s in read(path).splitlines() if s and not s.startswith('#')]
batch = read(src / 'batch.txt')
assert re.fullmatch('[a-z0-9]+', batch)
business = web / 'test-results/business' / batch
blueprint = read(root / 'docs/product/Cimi_Teams_V5.0_产品设计与完整蓝图.md')
blue = {row[0]: row[1:] for s in blueprint.splitlines() if re.match(r'^\| (PR|UI)\d\d \|', s)
        for row in [[x.strip() for x in s.strip('|').split('|')]]}
ui_rows = [[key, blue[key][0], notice, path, blue[key][-1]] for key, notice, path, _ in lines(audit / 'surfaces.psv')]
assert len(ui_rows) == 29
names = 'access-acceptance access-production access-restore lifecycle failure decisions goal automation conversations workflow participation governance evaluation handoff resources onboarding draft-trial operations team-memory geometry navigation journeys keyboard view-conflict capacity goal-ui workspace-ui routine-ui sharing files-ui task-ui channel-ui continuity interruption prior-handoffs recovery'.split()
extended = ['deep-chat','deep-tasks','deep-assets','dispatch','platform-ui','refresh-chat','refresh-conflict','dispatch-touch','suggestion-cards','dispatch-boundaries','dispatch-dependency']
names.extend(extended)
names.append('toolbar')
allowed = set(names + ['business','runtime','timed','recovery','queue-recovery'])
for name in names:
    file = src / (name + '.json')
    if (draft or name in {'prior-handoffs','onboarding-first'}) and not file.is_file():
        continue
    json.loads(read(file))
    shutil.copyfile(file, proof / file.name)
for name in ['runtime', 'timed', 'acceptance']:
    log = src / (name + '.log')
    if log.exists():
        shutil.copyfile(log, proof / log.name)
for file in business.iterdir():
    if file.suffix in {'.tap', '.png', '.json'}:
        folder = proof / 'business'
        folder.mkdir(exist_ok=True)
        shutil.copyfile(file, folder / file.name)
screens_for_extra=set()
for suite in extended:
    path=src/(suite+'.json')
    if not path.exists(): continue
    details=json.loads(read(path))
    for screen in details.get('screens',details.get('screenshots',[])):
        if isinstance(screen,dict): screen=screen.get('file') or screen.get('path')
        if screen: screens_for_extra.add(Path(screen).name)
for file in src.glob('*.png'):
    if not draft and file.stat().st_mtime < (runtime/'teams-releases'/release/'SHA256SUMS').stat().st_mtime:
        continue
    if any(file.stem.startswith(name+'-') for name in extended):
        if file.name not in screens_for_extra: continue
    elif re.search(r'failed|before|error|probe|debug|initial|interrupted|081611', file.stem):
        continue
    if re.match(r'^(deep-|suggestion-cards-|platform-ui|refresh-chat-|refresh-conflict-|dispatch-|layout|navigation|journeys|view-conflict|capacity|goal-ui|workspace-ui|routine-ui|sharing|files-ui|task-ui|channel-ui|operations|workflow|conversations|governance|evaluation|handoff|goal|draft-trial|onboarding|participation|login|failure|resources|decisions)', file.stem):
        folder = proof / 'screens'
        folder.mkdir(exist_ok=True)
        shutil.copyfile(file, folder / file.name)

requirements = []
for code, status, observed, gap, files in lines(here / 'requirements-live.psv'):
    title, criteria, ui = blue[code][:3]
    assert set(files.split(',')) <= allowed
    requirements.append([code, title, ui, criteria, status, observed.replace('；','，'), gap, files])
assert len(requirements) == len(set(r[0] for r in requirements)) == 52

# An event can prove that a specific control was used, never that every branch passed.
events = []
by_id = defaultdict(list)
all_ids = set()
logdir = proof / 'observations'
logdir.mkdir(exist_ok=True)
traces = 'access acceptance decisions goals workflow participation governance evaluation handoff resources draft-trial conversations operations geometry onboarding failure navigation journeys keyboard view-conflict capacity goal-ui workspace-ui routine-ui sharing files-ui task-ui channel-ui'.split()
traces.extend(extended)
for name in traces:
    path = src / 'observations' / (name + '.jsonl')
    if not path.exists():
        continue
    with (logdir / path.name).open('w') as log:
        for line in read(path).splitlines():
            event = json.loads(line)
            if event['type'] == 'response':
                safe = {k:event[k] for k in ('at','role','type','method','pathname','status')}
                log.write(json.dumps(safe,ensure_ascii=False) + '\n')
                continue
            if event['type'] not in {'click','change'}:
                if not draft and event['type'] == 'error':
                    raise AssertionError((name,event))
                continue
            safe = {k:event.get(k,'') for k in ('at','role','type','route','control','id','caption')}
            log.write(json.dumps(safe,ensure_ascii=False) + '\n')
            events.append([name] + list(safe.values()))
            if safe['id']:
                by_id[safe['id']].append((name,safe))
events.sort(key=lambda x:x[1])
readbacks = defaultdict(list)
select_suites = defaultdict(set)
for suite in ['routine-ui','files-ui','governance',*extended]:
    path=src/(suite+'.json')
    if not path.exists():
        continue
    for receipt in json.loads(read(path)).get('selections',[]):
        label=receipt.get('label') or receipt.get('option') or receipt.get('selected')
        if receipt.get('id') and label and receipt.get('changed')!=False:
            readbacks[receipt['id']].append(str(label))
            select_suites[receipt['id']].add(suite)
mapping = dict(s.split('\t') for s in read(here / 'control-map.tsv').splitlines())
old = {r[0]:r[1:] for module in ('conversation','delivery','operations') for r in lines(audit/(module+'.psv'))}
delta = defaultdict(list)
for row in lines(here / 'controls-delta.psv'):
    if row[0].startswith('@'):
        prefix,ui,pr,entry = row
        prefix = prefix[1:]
        continue
    caption, expected = row
    delta[prefix].append((ui,pr,entry,caption,expected))
data = json.loads(subprocess.check_output(['node','--input-type=module','-e',
    "import {all} from './tests/audit/inventory.mjs';process.stdout.write(JSON.stringify(all()))"],cwd=web))
sightings = defaultdict(list)
for result in json.loads(read(src/'geometry.json'))['results']:
    for identifier, seen in result.get('controls',{}).items():
        sightings[identifier].append((result['route'], result['width'], seen['count'], seen['disabled']))
bundle = runtime/'teams-releases'/release
sources = [bundle/'index.html', bundle/'login.html']
markup = ''.join(read(path) for path in sources)
release_meta = {p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in sources+[bundle/'teams.jar',bundle/'SHA256SUMS',bundle/'worker/dist/main.js']}
(proof/'release.json').write_text(json.dumps(dict(revision=release,sha256=release_meta),indent=2))
packaged = set()
controls = []
def add(key, values, where, tag):
    ui, pr, entry, caption, step, expected, boundary = values
    obs = by_id.get(key,[])
    seen = sightings.get(key,[])
    state = '实际操作' if obs else ('已呈现未操作' if seen else ('原型分支' if '原型分支' in entry or '模拟' in caption else '未记录操作'))
    widths = '、'.join(str(v) for v in sorted(set(e[1] for e in seen)))
    evidence = '、'.join(dict.fromkeys(e[0] for e in seen))
    if key in readbacks and not obs: state='选项回读'
    if key in markup:
        packaged.add(key)
    elif not obs and not seen:
        state='制品未含编号'
    if key == 'login-password': state = '登录验证，未采集输入'
    flows = ', '.join(sorted(set(name for name,_ in obs)))
    for suite in sorted(select_suites.get(key,[])):
        if suite not in flows: flows=(flows+', ' if flows else '')+suite
    roles = ', '.join(sorted(set(e['role'] for _,e in obs)))
    captions = list(dict.fromkeys(e['caption'] for _,e in obs if e['caption']))
    controls.append([key, ui, pr, entry, caption, tag, step, expected, boundary, state, len(obs), flows, roles,
                     ' / '.join(captions[:4] if key=='WorkspaceDispatch-64-11' else captions[:3]), where, widths, evidence, sum(x[3] for x in seen), '、'.join(dict.fromkeys(readbacks[key]))])
    all_ids.add(key)
for slug,caption,verb,outcome in [
    ('account','账号','输入本机账号，按 Tab','焦点转到密码，空账号不能提交'),
    ('password','密码','填写当前密码','输入被遮蔽，登录记录不含输入值'),
    ('submit','登录','点击或按 Enter','进入本人工作台，未创建工作空间时进入首建页')]:
    add('login-'+slug,['UI01','PR02','登录',caption,verb,outcome,'登录前、退出后个人接口均拒绝未登录访问'],
        'scripts/production/login.html', 'button' if slug=='submit' else 'input')
for c in data:
    key=c['id']
    prefix=key.split('-')[0]
    if key in mapping:
        v=list(old[mapping[key]])
        if mapping[key]=='workGraph-982-17':
            v[5]='确认交接后同一事务保存执行者和说明。接手人重载工作项，可在交接记录查看原文和当时进度。'
            v[6]='取消后执行者不变，交接列表仍为空。旧执行者无权代替新执行者继续交接。'
        if key=='admin-431-15':
            v[3]='工作空间规划额度（仅用于任务分配）'
        if key=='admin-1030-21':
            v[3]='撤回邀请'
        if key=='main-387-9':
            v[3:7]=['服务连接','打开顶部服务连接入口，核对当前实例和执行服务','显示网关、Java 和执行服务状态，允许重新检查','未连接或执行服务不可用时应显示原因，不能按已连接展示']
        if key=='resources-199-11':
            v[5]='服务端返回真实配置预览，说明时区、执行人和派发方式，编辑后清除旧预览'
            v[6]='预览不创建任务、消息或运行记录。无权限的团队和执行者不能绑定。'
        if mapping[key]=='home-413-9':
            v[-1]='空白不可保存。个人反馈按工作空间和当前账号保留。'
    else:
        ui,pr,entry,caption,expected=delta[prefix].pop(0)
        if c['tag'] in ('select','Options','Tabs','Pick','Picker'):
            step='切换「'+caption+'」并核对选中项和对应内容'
        elif c['tag'] in ('input','Text','textarea','Search'):
            if 'readOnly' in c['source']:
                step='查看「'+caption+'」，确认不能修改'
            elif 'checkbox' in c['source']:
                step='勾选再取消「'+caption+'」，检查依赖选项'
            else:
                step='填写「'+caption+'」，修改后核对提示及预览'
        else:
            step='激活「'+caption+'」，核对当前对象和反馈'
        boundary='未取得权限时不得提交。取消或失败不应显示成功。'
        if c['disabled']: boundary='核对禁用条件，操作过程中不得重复提交。'
        if '原型分支' in entry: boundary='仅用于对照蓝图，不计入服务实测。'
        v=[ui,pr,entry,caption,step,expected,boundary]
    add(key,v,'prototype/cimi-teams-v5/'+c['file']+':'+str(c['line']),c['tag'])
assert not any(delta.values()) and len(all_ids)==len(controls)
unknown=(set(by_id)|set(sightings)|set(readbacks))-all_ids
if unknown and not draft: raise ValueError('控件编号与制品不一致 '+str(sorted(unknown)[:8]))
print('IDs',len(controls),'events',len(events),'operated',len(set(by_id)&all_ids),'unmapped',len(unknown))

# Keep older evidence out of the current pass count. Use the baseline only to identify new actions.
previous='20261230-093550.avC4nB'
baseline=root/'outputs'/('cimi-teams-'+previous)/'控件验收.csv'
prior={}
if baseline.is_file():
    with baseline.open(encoding='utf-8-sig') as io:
        prior={row['控件编号']:row['直接证据'] for row in csv.DictReader(io)}
gap={}
branches=[]
notices=[]
for name in extended:
    source=src/(name+'.json')
    if draft and not source.is_file(): continue
    info=json.loads(read(source))
    if not draft:
        assert info['revision']==release and info['pass'] and not info.get('errors'), name
        assert info['checks'] and all(c['pass'] for c in info['checks']),name
        for file in info.get('screens',info.get('screenshots',[])):
            if isinstance(file,dict): file=file.get('file') or file.get('path')
            if file: assert (proof/'screens'/Path(file).name).is_file(),(name,file)
    for entry in info.get('gaps',[]):
        gap[entry['id']]=entry['reason']
    for i,case in enumerate(info['checks']):
        receipt=case.get('evidence') or {}
        labels=list(receipt) if isinstance(receipt,dict) else []
        branches.append([name,i+1,case['name'],'通过' if case.get('pass') else '未通过',
                        case.get('started') or case.get('startedAt') or case.get('at') or info.get('startedAt') or info.get('started',''),
                        '、'.join(labels) or '详见同名回执',name+'.json'])
        if name == 'suggestion-cards' and 'hitTest' in receipt:
            buttons = receipt['hitTest']
            obscured = [b['name'] for b in buttons['before'] if b['latest'] and not b['accessible']]
            if obscured:
                assert obscured == ['取消'] and all(b['accessible'] for b in buttons['after'])
                assert receipt['publicMessages'] == 0 and case['pass']
                width = receipt['width']
                before = f'evidence/screens/suggestion-cards-scroll-{width}.png'
                after = f'evidence/screens/suggestion-cards-touch-{width}.png'
                assert (dest/before).is_file() and (dest/after).is_file()
                notice = f'{width} 像素下，转发预览靠近输入框时「最新消息」遮住「取消」按钮中心。向上滑动后成功取消，群里未收到消息。'
                branches[-1][3] = '滑动后通过'
                branches[-1][2] += '。' + notice
                next(row for row in controls if row[0]=='chatV5Cards-383-9')[8] += '。' + notice
                next(row for row in requirements if row[0]=='PR05')[6] += '。' + notice
                notices.append([notice, [[before, '滑动前'], [after, '滑动后']]])
# The restart drill runs separately from browser suites and uses the same dispatch project.
queueFile = src/'checks/queue-recovery.json'
if not draft or queueFile.exists():
    queue = json.loads(read(queueFile))
    if not draft:
        assert queue['pass'] and queue['revision']==release and queue['batch']==batch
        assert queue['dispatchBatch']==json.loads(read(src/'dispatch.json'))['batch']
        assert queue['queueId']==json.loads(read(src/'dispatch-touch.json'))['queueId']
        assert len(queue['checks'])==3 and all(c['pass'] for c in queue['checks'])
        assert queue['snapshot']==json.loads(read(src/'recovery.json'))['backup']
        for label in ['restarted','restored']:
            copy = queue['copies'][label]
            assert copy['pass'] and copy['receipt']['triggerId']==queue['queueId']
            assert copy['queued']['waiting']==1 and copy['receipt']['executions']==copy['receipt']['replies']==1
            assert copy['after']['waiting']==copy['after']['usage']['running']==copy['after']['usage']['reserved']==0
    if queue['revision']==release and queue['batch']==batch:
        shutil.copyfile(queueFile, proof/queueFile.name)
        for i,case in enumerate(queue['checks']):
            branches.append(['queue-recovery',i+1,case['name'],'通过' if case['pass'] else '未通过',
                case['at'],['queued','copies.restarted','copies.restored'][i],queueFile.name])
if not draft:
    refresh=json.loads(read(src/'refresh-chat.json'))
    conflict=json.loads(read(src/'refresh-conflict.json'))
    assert conflict['passed']==4 and len(conflict['conflicts'])==1
    record=conflict['conflicts'][0]
    assert record['http']==409 and record['code']=='COMMON_4090' and '刷新' in record['warning']
    assert conflict['checks'][2]['evidence']['unchanged']
    accepted=conflict['checks'][3]['evidence']
    assert accepted['accepted']['http']==200 and accepted['counts']==[1,1]
    assert accepted['receiverFile']==accepted['senderFile']==conflict['checks'][0]['evidence']['original']
    mobile=json.loads(read(src/'dispatch-touch.json'))
    assert {row['evidence']['width'] for row in mobile['checks']}=={320,390,768}
    assert refresh['passed']==4 and len(refresh['checks'])==4
    after=src/'archive'/('refresh-chat-'+release+'-'+refresh['batch'])/'summary.json'
    now=json.loads(read(after))
    assert now['revision']==release and now['pass']
    for item in now['checked'][:3]:
        assert item['senderVisible']==item['recipientVisible']==item['afterDetachVisible']==1
        assert item['senderMappingExact'] and item['recipientMappingExcluded'] and item['hashMatches']
        assert item['localOnlyCountAfterDetach']==0 and not item['promptedToContinue']
    before=src/'archive/refresh-chat-20261230-101337.mVWD2M-my9inngd/summary.json'
    history=dict(after=now)
    if before.exists():
        history['before']=json.loads(read(before))
        assert all(item['senderVisible']==2 for item in history['before']['checked'])
    (proof/'refresh-comparison.json').write_text(json.dumps(history,indent=2))
gap.update({
    'login-password':'已实际完成密码登录，主动排除密码输入事件。仅记录登录结果。',
    'work-480-49':'只读运行环境。已直接聚焦并核对内容，无变更事件。',
    'ui-160-5':'通用弹窗需要通过外部遮罩关闭，并核对焦点回到原入口。',
})
for row in controls:
    key=row[0]
    was=prior.get(key,'新增编号' if prior else '无旧版清单')
    reason=gap.get(key,'')
    if row[9]=='实际操作': reason=''
    elif row[9]=='选项回读': reason='已选择并读取结果，浏览器未记录可信变更事件。'
    elif row[9]=='制品未含编号': reason='本机正式制品中未检出该控件编号，未计入正式版实测。'
    elif row[9]=='原型分支' and not reason: reason='本机独立服务未提供对应的原型入口。'
    elif not reason: reason='尚未取得该编号的直接操作证据。'
    if key=='main-277-11':
        row[6:9]=['点击侧栏待办计数，再返回工作台并聚焦计数按 Enter','两次均进入待我处理。上层任务中心按钮不应拦截','验收中的任务保持原状态，跳转不会提交审批。']
    if key=='GovernanceMonitor-286-9':
        row[3]='运行与效能 → 异常与恢复 → 团队防护事件'
        row[6]='同队占用四个名额后发起第五个工作项。点击「并发限制 · 排队等待」，查看详情后按 Esc'
        row[8]='同一请求重复检查只保留一条排队防护记录，不产生需要人工放行的待办。无事件时显示空状态。'
    if key=='WorkspaceDispatch-50-9':
        row[6]='进入「调整空间配额」后用键盘切换至每月，保存并回读版本，再将周期改为每日'
        row[8]='统计周期改变不应清空旧账本。旧版本不能覆盖其他管理员先提交的配置。'
    if key=='WorkspaceDispatch-64-11':
        row[6]='并发先填 0 再改 1，调用 1000 次，活跃时长 600000 毫秒，Token 90000。提交后从调度接口回读四个值'
        row[8]='0 禁止提交。清空调用上限后可重新派发。实际 Token 消耗为 0，未触发非零 Token 限制。'
    if key=='WorkspaceDispatch-136-11':
        row[6]='占满一个名额，在另外三个团队发起请求。点击刷新并对照服务端排队数，等待释放后再点刷新'
        row[8]='刷新仅更新状态。执行、预留、排队数互相独立，完成后均为 0。'
    if key=='WorkspaceDispatch-140-13':
        row[6]='点击「调整空间配额」，修改上限。在其他会话先保存新版本，返回旧表单保存并取消'
        row[8]='旧版提交收到 409，重新读取前不可再次提交。普通成员没有对应写权限。'
    if key=='WorkspaceDispatch-172-13':
        row[6]='点击「配额与队列」，核对统计周期、用量、余额、原因和顺序，再点击「收起调度详情」'
        row[8]='普通成员仅查看汇总。管理员可查看前 100 项详情，触屏操作不能意外取消排队。'
    if key=='WorkspaceDispatch-228-23':
        row[6]='选中待派发的一项，核对编号并取消确认，确认原项保留。再次打开并确认取消，核对其他等待项'
        row[8]='非管理员不能撤单。重复提交不会重复产生业务动作，已领取的执行不会被取消。'
    if key=='ui-160-5':
        row[4]='弹窗外部遮罩'
        row[6:9]=['在全局搜索弹窗外按下并松开鼠标','关闭弹窗，焦点回到原来的搜索入口，重新按 Enter 能再次打开','从内部按下后拖到外部松开不得误关闭。未验证所有弹窗的拖动组合。']
    if key=='workDetail-465-5':
        row[3:5]=['草稿 → 编辑并发起','编辑并发起']
        row[6:9]=['打开真实草稿，编辑并发起任务','服务端创建任务，重载后草稿不再重复发起','仅覆盖编辑并发起，复用同一编号的其他文案须单独验证。']
    if key=='workGraph-392-7':
        row[3:5]=['任务图 → 委托','关闭委托']
        row[6:9]=['在工作项中打开委托并关闭','返回原工作项，核对另一分支的状态','取消已提交的委托需要单独确认。']
    if key=='resources-793-11':
        row[3:5]=['自动化 → 触发事件','提交触发事件']
        row[6:9]=['展开表单并提交真实事件','核对运行记录和派工任务编号','同一事件重放不重复创建任务。']
    if key=='EvaluationLab-216-15':
        row[4]='时长单位'
        row[6:9]=['切换评测时长单位并读回','展示所选时长单位，按该单位解释阈值','单位选择不代表已运行评测。']
    row.extend([reason,was])

for ui in ui_rows:
    group=[row for row in controls if row[1]==ui[0]]
    ui.extend([len(group),sum(row[9]=='实际操作' for row in group),
               sum(row[9]=='已呈现未操作' for row in group),
               '、'.join(sorted(set(s for row in group for s in row[11].split(', ') if s)))])
table_headers = [
    ['蓝图','模块','界面','完整预期','证据范围','本机已验证','尚缺验证或明确边界','回执'],
    ['界面','名称','界面结构','交互核对方法','需覆盖状态','登记控件','有操作记录','仅呈现','关联用例'],
    ['控件编号','界面','蓝图','入口','按钮或字段','类型','操作方法','预期效果','边界与异常','直接证据','次数','用例','账号','页面实测文字举例','源位置','呈现宽度 px','呈现路由','禁用样本数','另有选项回读','未直接操作的说明','上版证据'],
    ['用例','时间 UTC','账号','事件','路由','元素','控件编号','可见文字'],
]
tables=[requirements,ui_rows,controls,events]
files=['蓝图逐项','界面与交互','控件验收','浏览器操作']
for title,header,rows in zip(files,table_headers,tables):
    with (dest / (title+'.csv')).open('w', encoding='utf-8-sig', newline='') as io:
        writer=csv.writer(io)
        writer.writerow(header)
        for row in rows:
            assert len(header)==len(row)
            writer.writerow([("'"+x if isinstance(x,str) and x.lstrip().startswith(('=','@','-','+')) else x) for x in row])
record = json.loads(read(business/'results.json'))
assert len(record)==10
directory=next(row['project'] for row in record if row['label']=='directory')
assert re.fullmatch('[a-zA-Z0-9_-]+',directory)
for file in (web/'test-results/directory'/directory).glob('*.png'):
    shutil.copyfile(file,proof/'business'/('directory-'+file.name))
cases = {
    'library':'共享文件两次修订和团队范围',
    'chat':'两个账号在同一公共讨论双向发言',
    'analytics':'按本批次上传的门店有效订单和退货单实算退货率',
    'approval':'执行范围扩大、驳回后重提、批准与成果提交',
    'coding':'库存逻辑编码、从成果版本取回并执行测试',
    'handoff':'访谈文档与附件跨账号交接',
    'collaboration':'两份上游输入合并开发及复核',
    'rework':'发布清单退回、修订与再验收',
    'routine':'售后事件触发派工和复核',
    'directory':'新人入组、角色变更与空间隔离',
}
assert {r['label'] for r in record}==cases.keys()
tables.append([[i+1,cases[row['label']], row['label'], '通过', ' · '.join(k+' '+str(v) for k,v in row.items() if k not in {'label','path','scope'})] for i,row in enumerate(record)])
table_headers.append(['序号','场景','用例','结果','服务端回执与核对值'])
with (dest/'十个场景.csv').open('w', encoding='utf-8-sig', newline='') as io:
    csv.writer(io).writerows([table_headers[-1],*tables[-1]])
files.append('十个场景')
captures = []
screens_by_control = defaultdict(list)
for item in json.loads(read(src/'geometry.json'))['results']:
    screen = item.get('screenshot','')
    if not draft:
        assert screen and (proof / 'screens' / screen).is_file(), screen
    if screen:
        for identifier in item.get('controls',{}):
            screens_by_control[identifier].append(len(captures))
    captures.append([item['route'], item['width'], item['height'], item['title'], item['buttons'],
                     len(item.get('controls',{})), len(item['missing']), len(item['overflow']),
                     '一致' if item['route']==item['actual'] else '存在偏移', screen])
if not draft: assert len(set(x[-1] for x in captures))==150
visuals = []
parity = web/'test-results/parity'
offline = web/'test-results/测试结果.md'
comparison = parity/'results.json'
if comparison.exists() and offline.exists() and comparison.stat().st_mtime >= max(
        path.stat().st_mtime for path in (web/'src').rglob('*') if path.is_file()):
    pairs = json.loads(read(comparison))
    assert len(pairs) == 24
    for row in pairs:
        assert not row['textChanged'] and not row['controls'], row['key']
        def changed(value):
            return value['pixels'] > 20 or value['peak'] > 12
        assert not changed(row) or not changed(row['repeated']), row['key']
    shutil.copyfile(comparison, proof/'offline-parity.json')
    shutil.copyfile(offline, proof/'offline-checks.md')
    (proof/'visual').mkdir(exist_ok=True)
    for route,title in [('tasks','任务中心'),('artifacts','成果中心')]:
        key = route + '-390'
        group = []
        for which,caption in [('before','原型参考'),('after','相同示例数据重建')]:
            shot = key + '-' + which + '.png'
            shutil.copyfile(parity/shot, proof/'visual'/shot)
            group.append([caption,'evidence/visual/'+shot])
        live = next(item for item in captures if item[0] == route and item[1] == 390)
        group.append(['本机服务实测','evidence/screens/'+live[-1]])
        visuals.append([title,group])
tables.append(captures)
table_headers.append(['路由','宽度','高度','页面首行','可见按钮','不同控件编号','未命名按钮','溢出区域','路径核对','实测截图'])
files.append('布局采样')
with (dest/'布局采样.csv').open('w', encoding='utf-8-sig', newline='') as io:
    csv.writer(io).writerows([table_headers[-1],*captures])
branch_header=['用例','组内序号','实测步骤与判定','结果','时间 UTC','回执字段','服务证据']
tables.append(branches)
table_headers.append(branch_header)
files.append('补测分支')
with (dest/'补测分支.csv').open('w',encoding='utf-8-sig',newline='') as io:
    csv.writer(io).writerows([branch_header,*branches])
# Keep every shipped identifier without a trusted click/change visible, including fixed fields.
fixed={}
for suite in ['deep-assets','platform-ui','deep-tasks','deep-chat']:
    path=src/(suite+'.json')
    if draft and not path.exists(): continue
    receipts=json.loads(read(path))
    for receipt in receipts.get('nonEditable',[])+receipts.get('readOnly',[]):
        if receipt.get('readOnly') or receipt.get('disabled'): fixed[receipt['id']]=suite
    for case in receipts.get('checks',[]):
        evidence=case.get('evidence') or {}
        if isinstance(evidence,dict) and evidence.get('fallbackId'):
            fixed[evidence['fallbackId']]=suite

related = {}
for ids, category, targets, explanation in lines(here/'alternate-controls.psv'):
    for key in ids.split(','):
        assert key in all_ids and key not in related, key
        other = targets.split(',')
        assert all(t in all_ids and t != key for t in other)
        if not draft:
            assert all(by_id.get(t) for t in other), (key, other)
        related[key] = (category, explanation, [t for t in other if by_id.get(t)])

def classify(row):
    key=row[0]
    if key=='login-password':
        return '密码不采集','按登录成功和退出后拒绝访问核验，不记录字段值。','access-acceptance'
    if key in fixed:
        return '只读或禁用已核对','按只读内容、禁用条件或全文选中结果验收，不要求修改。',fixed[key]
    if key in related:
        category, explanation, targets = related[key]
        sources = {name for t in targets for name,_ in by_id[t]}
        entry = 'handoff' if key in {'workGraph-358-15','workGraph-370-15','workGraph-618-11','workGraph-641-11','workGraph-647-11'} else ''
        suite = next((s for s in [entry,'deep-tasks','deep-chat','deep-assets','acceptance','sharing','channel-ui',
            'task-ui','handoff','evaluation','failure','access','governance'] if s in sources), '')
        return category, explanation, 'business' if suite=='acceptance' else ('access-acceptance' if suite=='access' else suite)
    if key=='workDetail-798-25':
        return '外部业务回传','需要真实来源系统和签收回执，当前范围未接入。','deep-tasks'
    if row[9]=='选项回读':
        return '仅回读选项','复测键盘选择及保存，核对页面和服务状态。',row[11].split(', ')[0]
    return '缺少操作证据','需在正式服务重新验证。',''
unobserved=[]
for row in controls:
    if row[0] not in packaged or row[9]=='实际操作': continue
    kind, follow, suite=classify(row)
    other = related.get(row[0], ('', '', []))[2]
    unobserved.append([row[0],row[1],row[2],row[4],kind,row[19],follow,suite,row[14],', '.join(other)])
if not draft:
    assert not any(row[4]=='缺少操作证据' for row in unobserved), [r[0] for r in unobserved if r[4]=='缺少操作证据']
    assert len(unobserved)+len(set(by_id)&all_ids)==len(packaged)
unobserved.sort(key=lambda r:(r[4],r[0]))
tables.append(unobserved)
table_headers.append(['控件编号','界面','蓝图','按钮或字段','原因类别','本轮核查结果','验收处理','相关用例','源位置','相关实测编号（不计入本项覆盖）'])
files.append('未直接操作')
with (dest/'未直接操作.csv').open('w',encoding='utf-8-sig',newline='') as io:
    csv.writer(io).writerows([table_headers[-1],*unobserved])
if not draft:
    dispatch=json.loads(read(src/'dispatch.json'))
    assert dispatch['primary']!=dispatch['replica']
    assert {x['worker'] for x in dispatch['receipts']}=={'teams-acceptance','teams-acceptance-dispatch'}
    assert any(x.get('evidence',{}).get('error')=='WORKER_LOST' for x in dispatch['checks'])
    assert dispatch['samples'][-1]['waiting']==dispatch['samples'][-1]['usage']['running']==dispatch['samples'][-1]['usage']['reserved']==0
    guard = next(x['evidence'] for x in dispatch['checks'] if 'event' in x.get('evidence',{}))
    assert guard['event']['action']=='DEFER' and guard['event']['rule']=='CONCURRENCY'
    assert guard['detail']['activeConcurrentTurns']==guard['detail']['maxConcurrentTurnsPerTeam']==4
    assert any(suite=='dispatch' for suite, _ in by_id['GovernanceMonitor-286-9'])
if not draft:
    badge = next(r['evidence'] for r in json.loads(read(src/'deep-chat.json'))['checks']
                 if 'badge' in (r.get('evidence') or {}))
    assert badge['badge']['id']=='main-277-11' and badge['keyboard']=='Enter' and not badge['decisionChanged']
    assert any(suite=='deep-chat' for suite,_ in by_id['main-277-11'])
    cards = json.loads(read(src/'suggestion-cards.json'))
    targets = {'chatV5Cards-'+i for i in '257-13 262-13 344-7 365-7 368-11 374-11 380-9 383-9'.split()}
    assert set(cards['targetControls'])==targets and not cards['missing']
    assert all(any(name=='suggestion-cards' for name,_ in by_id[k]) for k in targets)
    share = next(c['evidence'] for c in cards['checks'] if c.get('evidence',{}).get('attempt')=='双击')
    assert share['sourceCardLinked'] and share['published']==len(share['refs'])==1 and share['bytes']>0
    assert share['privateFileDenied']==403 and share['absentIndex']==404
    tasks = [c['evidence'] for c in cards['checks'] if 'autoStart' in c.get('evidence',{})]
    assert {(c['status'],c['autoStart']) for c in tasks}=={('READY',False),('IN_PROGRESS',True)}
    assert len({c['conversationId'] for c in tasks})==2 and all(c['reopenedSameDiscussion'] for c in tasks)
    loads = json.loads(read(business/'page-loads.json'))
    assert loads and all(r['ready'] and r['requests']>0 for r in loads)
    chain = json.loads(read(src/'dispatch-dependency.json'))
    same = chain['checks'][1]['evidence']
    assert same['first']['memberSession']==same['second']['memberSession']
    assert same['first']['ended']<=same['second']['claimed']
    assert len(chain['checks'][3]['evidence']['blocked'])==20
    for name in ('dispatch-boundaries','dispatch-dependency'):
        detail = json.loads(read(src/(name+'.json')))
        final = detail['samples'][-1]
        for field in ('activation','reply'):
            assert len({r[field] for r in detail['receipts']})==len(detail['receipts'])==final['usage']['settled']['turns']==7, name
        assert final['waiting']==final['usage']['running']==final['usage']['reserved']==0, name
    # Failure records are separate from the measured release and its pass count.
    for name, source in {
        'suggestion-cards': 'my9jmzgl-suggestion-cards.json',
        'dispatch-dependency': 'dispatch-dependency-20261230-103235.fIWG9P-depmy9jjfty.json',
    }.items():
        source = src/'archive'/source
        if source.exists():
            previous_result = json.loads(read(source))
            assert previous_result['revision']=='20261230-103235.fIWG9P' and not previous_result['pass']
            if name=='suggestion-cards':
                assert set(previous_result['missing'])==targets
            else:
                assert previous_result['blockingEvidence']['a']=={'status':'READY','activations':0}
                assert previous_result['blockingEvidence']['b']=={'status':'BLOCKED','activations':0}
            filtered = {key:previous_result[key] for key in
                        ('revision','batch','startedAt','finishedAt','pass','preflight','missing','blockingEvidence','samples')
                        if key in previous_result}
            (proof/(name+'-before.json')).write_text(json.dumps(filtered,ensure_ascii=False,indent=2))
    assert 'PASS 10/10' in read(src/'acceptance.log')
    assert batch in read(src/'acceptance.log')
    assert not set(by_id)-packaged
    assert not set(sightings)-packaged
    for mode in ['acceptance','production','restore']:
        acc=json.loads(read(src/('access-'+mode+'.json')))
        assert acc['status']['revision']==release and acc['signedOut']==401
    recovery = json.loads(read(src/'recovery.json'))
    assert recovery['verified'] and recovery['revision']==release and recovery['batch']==batch
    recovery['queueRecovery']['evidence']='queue-recovery.json'
    (proof/'recovery.json').write_text(json.dumps(recovery,indent=2))
    for name in ['navigation','journeys','keyboard','view-conflict','capacity','goal-ui','workspace-ui','routine-ui','sharing','files-ui','task-ui','channel-ui','continuity','interruption']:
        result = json.loads(read(src/(name+'.json')))
        assert result['pass'] and not result.get('errors'), (name, result.get('errors'))
    assert json.loads(read(src/'interruption.json'))['revision']==release
    views = json.loads(read(src/'view-conflict.json'))
    assert views['revision'] == release and views['passed'] == views['total'] == 6
    assert [write['code'] for write in views['writes']] == ['OK','COMMON_4090','COMMON_4090','OK']
    handoff=json.loads(read(src/'task-ui.json'))['nodeHandoff']
    assert handoff['persistedInHistory'] and handoff['visibleAfterReload']
    consistency=json.loads(read(src/'continuity.json'))
    assert consistency['batch']==batch and consistency['revision']==release
    assert consistency['rounds'] == 120 and consistency['responses'] == {'200':960, '403':120}
    assert consistency['durationMs'] >= 119000
    manual = json.loads(read(src/'capacity.json'))
    assert manual['manualTasks'] == 14 and manual['afterDeliveries'] == 12
    channel = json.loads(read(src/'channel-ui.json'))
    details = [row['evidence'] for row in channel['checks'] if row['pass']]
    assert any(item.get('tasksAfterDoubleClick') == 1 for item in details)
    submissions = next(item['checks'] for item in details if 'checks' in item)
    assert {item['path'] for item in submissions} == {'/tasks','/messages:toTask'}
    for item in submissions:
        assert len(item['attempts']) == 4 and item['matches'] == 1 and item['changed']['code'] == 'COMMON_4092'
        assert all(r == item['receipt'] or r['code']=='COMMON_4091' for r in item['attempts'])
        if item['path'] == '/messages:toTask':
            assert all(item.get(key) for key in ['card','related','source','linkedMessage'])
    for name in ['sharing','workspace-ui','task-ui','channel-ui']:
        assert json.loads(read(src/(name+'.json')))['build']==release_meta['index.html'],name
    auto=json.loads(read(src/'automation.json'))
    assert len(auto['checks'])==14 and not auto['errors']
    conversations=json.loads(read(src/'conversations.json'))
    assert len(conversations['rows'])==24 and all(row['pass'] for row in conversations['rows'])
    assert len(json.loads(read(src/'geometry.json'))['results'])==150
    assert len(sightings)>100
    assert json.loads(read(src/'failure.json'))['pass']
    assert json.loads(read(src/'geometry.json'))['batch']==batch
    touch = json.loads(read(src/'toolbar.json'))
    assert touch['pass'] and not touch['errors'] and touch['revision'] == release
    assert {(row['route'],row['width']) for row in touch['checks']} == {
        (route,width) for route in ('tasks','artifacts') for width in (320,390)}
    for row in touch['checks']:
        assert (proof/'screens'/row['file']).is_file()
        assert len(row['nodes']) >= 4 and all(n['inside'] and n['hit'] for n in row['nodes'])
    assert json.loads(read(src/'operations.json'))['batch']==batch
    runs={}
    attempts=[]
    for row in read(src/'runs.tsv').splitlines():
        rev,suite,first,last,rc=row.split('\t')
        if rev==release:
            runs[suite]=[first,last,rc]
            attempts.append(dict(suite=suite, start=first, end=last, exitCode=int(rc)))
    expected=set('access navigation journeys keyboard view-conflict capacity goal-ui workspace-ui routine-ui sharing files-ui task-ui channel-ui continuity automation onboarding lifecycle failure acceptance decisions goals workflow participation governance evaluation handoff resources draft-trial team-memory conversations operations runtime timed geometry'.split())
    expected.update(extended)
    assert expected <= runs.keys() and all(runs[k][-1]=='0' for k in expected), runs
    (proof/"all-attempts.json").write_text(json.dumps(attempts,indent=2))
    (proof/'runs.json').write_text(json.dumps(runs,indent=2))
    for file in (src/'checks').glob('*'):
        if file.name == 'regressions.json' and json.loads(read(file))['after']['revision'] != release:
            continue
        if file.suffix in ['.log','.json']: shutil.copyfile(file,proof/file.name)
    for file in proof.rglob('*'):
        if file.suffix in {'.log','.json','.jsonl','.tap'}:
            assert not re.search(r'(?i)(authorization:\s*bearer|BEGIN PRIVATE KEY|password["\s]*[:=]|__Host-cimi-|set-cookie:)',read(file)),file
summary = dict(release=release,batch=batch,ids=len(all_ids),packaged=len(packaged),operated=len(set(by_id)&all_ids),events=len(events),
               states={k:sum(c[9]==k for c in controls) for k in sorted(set(c[9] for c in controls))},rendered=len(set(sightings)&all_ids),renderedOnly=len((set(sightings)-set(by_id)) & all_ids),untagged=sum(not ev[6] for ev in events),other=len(unknown),cases=10,blueprint=len(requirements),screens=len(ui_rows))
summary.update(remaining={key:sum(row[4]==key for row in unobserved) for key in sorted(set(row[4] for row in unobserved))},
    branches=len(branches),baseline=previous,baselineOperated=sum(v=='实际操作' for v in prior.values()),
    added=sum(c[9]=='实际操作' and c[20]!='实际操作' for c in controls),
    lost=sum(c[9]!='实际操作' and c[20]=='实际操作' for c in controls))
if not draft:
    summary['suites'] = len(runs)
    summary['branchSuites'] = {k:sum(c[0]==k for c in branches) for k in dict.fromkeys(c[0] for c in branches)}
    assert all(c[19] and not c[19].startswith(('尚未取得','本轮未记录')) for c in controls if c[9]!='实际操作')
    assert all(row[3] in ('通过', '滑动后通过') for row in branches)
    summary['afterScroll'] = sum(row[3]=='滑动后通过' for row in branches)
    startup = proof/'business-startup.json'
    if startup.is_file() and json.loads(read(startup))['revision'] == release:
        failure = json.loads(read(startup))
        assert re.fullmatch('[a-z0-9]+', failure['batch']) and failure['batch'] != batch
        shot = web/'test-results/business'/failure['batch']/'failed-me.png'
        shutil.copyfile(shot, proof/'screens/business-startup.png')
        longest = max(x['ms'] for x in loads)
        requests = max(x['requests'] for x in loads)
        notices.append([f"曾有一次进入群聊前加载超过 {failure['timeoutMs']/1000:g} 秒。原时限下复测 {len(loads)} 次，最慢 {longest/1000:.2f} 秒，单次最多 {requests} 个请求。",
                        [['evidence/screens/business-startup.png','首次超时'],['evidence/business/page-loads.json','逐次耗时']]])
    summary['notices'] = len(notices)
    summary['rechecked'] = sorted({x['suite'] for x in attempts if x['exitCode']})
packet = dict(summary=summary,notices=notices,headers=table_headers,tables=tables,files=files,screenIndex=screens_by_control,visuals=visuals,
              parityPairs=len(pairs) if visuals else 0,
              images=sorted(str(x.relative_to(dest)) for x in proof.rglob('*.png')),
              proofs=sorted(str(x.relative_to(dest)) for x in proof.glob('*') if x.is_file()))
html=(here/'report.html').read_text().replace('/*PACKET*/null', json.dumps(packet,ensure_ascii=False).replace('<','\\u003c'))
(dest/'验收报告.html').write_text(html)
(dest/'summary.json').write_text(json.dumps(summary,indent=2))
print(dest)
