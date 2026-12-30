"""Build, check and archive only the sanitized acceptance packet; never include a profile."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
from collections import Counter
import csv
import hashlib
import json
import re
import subprocess
import sys

here = Path(__file__).resolve().parent
web = here.parents[1]
root = web.parents[1]
read = lambda p: p.read_text(encoding='utf-8').strip()
release = read(root/'.trellis/.runtime/teams-acceptance/ready')
assert re.fullmatch(r'\d{8}-\d{6}\.\w+', release)
dest = root / 'outputs' / ('cimi-teams-' + release)
subprocess.run([sys.executable, str(here/'report.py')], cwd=web, check=True)
subprocess.run(['node', str(here/'check-report.mjs'), str(dest)], cwd=web, check=True)
subprocess.run(['sh', str(here/'workbook.sh'), str(dest)], cwd=web, check=True)
proof = dest/'evidence'
load = lambda name: json.loads(read(proof / (name + '.json')))
s = json.loads(read(dest/'summary.json'))
recovery = load('recovery')
assert recovery.get('packageVerified') and recovery['verified']
timings = recovery.get('timingsSeconds')
duration = (f"本次停写、备份至验收服务重新就绪约 {timings['stopBackupRestart']} 秒，"
            f"另起空白实例从恢复开始到健康检查通过约 {timings['restoreToReady']} 秒。"
            "这是单次实测，不能作为生产恢复时限承诺。") if timings else ''
assert s['other']==0 and s['release']==release and recovery['batch']==s['batch']
java = read(proof/'java-tests.log')
assert '[INFO] BUILD SUCCESS' in java
totals = re.findall(r'Tests run: (\d+), Failures: 0, Errors: 0, Skipped: 0',java)
assert len(totals)==java.count('Tests run:')
worker = read(proof/'worker-tests.log')
assert 'fail 0' in worker and 'skipped 0' in worker
wt = re.search(r'pass (\d+)',worker)[1]
business = load('business/results')
code = sum(row.get('tests',0) for row in business)
rate = next(row['expected'] for row in business if row['label']=='analytics')
counter = Counter(row[4] for row in list(csv.reader(open(dest/'蓝图逐项.csv',encoding='utf-8-sig')))[1:])
reads = load('continuity')
states = s['states']
applied = s['operated']
dispatch = load('dispatch')
usage = dispatch['samples'][-1]['usage']
queue = load('queue-recovery')
refresh = load('refresh-comparison')
assert queue['pass'] and queue['dispatchBatch']==dispatch['batch']
assert queue['queueId']==recovery['queueRecovery']['queueId']
delivery = refresh['after']['checked']
refresh_times = '、'.join(str(item['receiptToReloadMs']) for item in delivery[:3])
refresh_coverage = '这四次未触发 409。' if not refresh['after']['writeConflicts'] else '本次强刷曾发生写冲突，详见回执。'
baseline_note = (f"补测前的基线版本 {s['baseline']} 有 {s['baselineOperated']} 个编号有直接操作。当前制品新增 {s['added']} 个，原有 {s['lost']} 个未再次记录。" if s['baselineOperated'] else '上版清单不可用，未比较差异。')
conflict = load('refresh-conflict')
v1 = conflict['checks'][1]['evidence']['before']['version']
v2 = conflict['checks'][1]['evidence']['after']['version']
v3 = conflict['checks'][3]['evidence']['final']['version']
loads = [entry['ms'] for entry in load('conversations').get('loads',[])]
boot = f"最新一轮记录 {len(loads)} 次重载，最慢 {max(loads)/1000:.2f} 秒。" if loads else ''
full_loads = load('business/page-loads')
load_note = (f"本批业务场景的 {len(full_loads)} 次页面加载中，最慢 {max(x['ms'] for x in full_loads)/1000:.2f} 秒，"
             f"单次加载最多发起 {max(x['requests'] for x in full_loads)} 个服务请求。")
if (proof/'business-startup.json').exists() and load('business-startup')['revision']==release:
    load_note = '与 Java 集成测试并行时，有一次进入群聊前工作台加载超过 20 秒。复测沿用原来的 20 秒限时。'+load_note
cards = load('suggestion-cards')
touch = [r['evidence'] for r in cards['checks'] if 'hitTest' in r.get('evidence', {})]
assert {r['width'] for r in touch} == {320, 390, 768}
for r in touch:
    assert {b['name'] for b in r['hitTest']['after']} == {'确认发送', '取消'}
    assert all(b['accessible'] for b in r['hitTest']['after']) and r['publicMessages'] == 0
overlap = [r['width'] for r in touch if any(b['latest'] and not b['accessible'] for b in r['hitTest']['before'])]
touch_note = ('、'.join(map(str, overlap))+' 像素宽时，转发预览底部靠近输入框，「最新消息」会遮住「取消」按钮中心。向上滑动后两个按钮都能点到，实际取消未产生群消息。'
              if overlap else '三个宽度下，确认与取消均可直接命中。')
touch_gap = ('| 窄屏操作 | '+touch_note+' | 调整浮层避让，在各滚动位置确认按钮可直接操作，复测取消与发送。 |' + chr(10)) if overlap else ''
base = 'Cimi-Teams-'+release
kit = dest/(base+'.tar.gz')
kit_sum = hashlib.sha256(kit.read_bytes()).hexdigest()
assert kit_sum == read(proof/'kit.log').split()[0]
counts = len(load('runs'))
retry_note = ('首轮有失败记录的套件已重测通过，包括 ' + '、'.join(s['rechecked']) + '。') if s['rechecked'] else ''
visual_note = ''
if (proof/'offline-parity.json').is_file():
    pairs = load('offline-parity')
    exact = sum(p['pixels'] == 0 for p in pairs)
    checks = re.search(r'通过 (\d+) 组，失败 0 组',read(proof/'offline-checks.md'))[1]
    visual_note = f"另以相同示例数据重建离线原型，{checks} 组交互检查通过。桌面与手机共 {len(pairs)} 组截图文字及控件坐标一致，{exact} 组逐像素一致，其他组差异在抗锯齿容差内。可在报告中并排核对任务中心与成果中心的原型、重建和真实服务截图。"
text = f"""## 当前结论

**本机独立服务已通过双执行进程的排队和接管验证。全蓝图与跨主机生产上线仍未签收。** 交付制品 `{release}`，业务批次 `{s['batch']}`。日常使用、验收和恢复三套实例都从同一版本启动。当前验收不含任何企业环境或第三方服务。

- **场景**　十个场景全部通过，包含两账号群聊、共享资料修订、订单核算、审批退回重提、库存逻辑编码、文档交接、协作开发、返工复核、自动派工和新人入组。核算结果为{rate}。浏览器自动操作真实账号，数据为验收专设。人工业务签字未发生。
- **结果**　服务端读取 6 个已完成任务和 7 个成果版本。两份代码从真实版本取回，{code} 个测试通过。实现内容由验收用例提供，未验证模型独立编程。两名文件操作者验证了 {len(load('files-ui')['downloads'])} 次逐字节下载。工作项改派由接手人重载核对交接说明。
- **重复建单**　原版本中同一请求并发写入会发生数据库唯一键冲突，导致部分请求返回 500。修复后浏览器双击仅创建一单。表单建单和讨论转任务各四次并发请求均按同一个任务编号核对，改动请求内容后仍沿用原编号会收到 409。公共讨论只回写一张任务卡，补充关联重复提交沿用同一条记录。
- **多窗口**　同一账号的两个窗口同时编辑工作台时，旧版本保存收到 409，提示刷新后继续。独立双窗口验证确认先保存的内容不被覆盖，刷新后可重新修改，两边最终读到同一版本。实际使用时，刷新前应先保留本窗口未提交的内容。
- **范围**　{counts} 组程序化测试在最终版本通过。{retry_note}Java 共 {sum(map(int,totals))} 项，含 {totals[-1]} 项集成测试。Worker 共 {wt} 项通过。四个账号在 {reads['durationMs']/1000:.1f} 秒内完成 {reads['rounds']} 轮并发读，{reads['responses']['200']} 次取回预期内容，{reads['responses']['403']} 次访客请求按预期拒绝。95% 的请求在 {reads['p95ms']} 毫秒内返回。样本仅覆盖本机小规模访问。
- **界面**　52 条产品要求中，{counter['主流程实测']} 条取得主流程证据，{counter['部分实测']} 条部分实测，{counter['范围限定']} 条限定范围。29 个界面逐项列出入口、布局、操作方法和边界。30 条实际路由按 320、390、768、1280、1440 像素采样，150 组均未检出外框溢出、路由偏移、无名称按钮或脚本异常。窄屏下额外检查任务和成果筛选栏控件的中心能否命中。{visual_note}实际业务数据下未进行逐像素或跨浏览器签收。
- **控件**　源代码登记 {s['ids']} 个控件位置，在制品中检出 {s['packaged']} 个编号，{applied} 个有真实浏览器点击或变更事件，共 {s['events']} 条。另有 {states.get('选项回读',0)} 个有独立选项回读，{states.get('已呈现未操作',0)} 个仅呈现。密码值不采集。一个编号可对应多种角色、选项或动态文案。点击本身不证明其全部行为通过。
- **控件增量**　{baseline_note}有 {s['packaged'] - applied} 个正式包编号未记录直接事件。其中{'，'.join(f'{k} {n} 个' for k,n in s['remaining'].items())}。控件表可筛选本轮新增和仍无直接事件的编号，逐行查看原因。制品中未检出的 {states.get('制品未含编号',0)} 个编号单独列示。
- **复杂交互**　补测表共 {s['branches']} 组，涵盖聊天 {s['branchSuites']['deep-chat']} 组、私人建议卡 {s['branchSuites']['suggestion-cards']} 组、工作与交付 {s['branchSuites']['deep-tasks']} 组、资源和治理 {s['branchSuites']['deep-assets']} 组、平台管理 {s['branchSuites']['platform-ui']} 组、刷新和冲突 {s['branchSuites']['refresh-chat']+s['branchSuites']['refresh-conflict']} 组、派发和队列 {s['branchSuites']['dispatch']+s['branchSuites']['dispatch-touch']+s['branchSuites']['queue-recovery']+s['branchSuites']['dispatch-boundaries']+s['branchSuites']['dispatch-dependency']} 组。逐项核对工作项协作设置、分支委托撤销、同名工作流隔离、跨团队授权与撤权、失败重试、平台管理员发布 Bot、附件和断网恢复等。工作项协作偏好可存储并传给执行器，此次没有衡量多模型推理差异。
- **私人助理**　两条私人指令在旧版均未生成建议。当前版本收到消息回执后按明确指令和完整团队名识别，八个按钮和字段均有真实操作。双击转发只生成一条公共消息。收件人只收到修改后的正文、所选引用和附件，下载的字节与原件一致。未选文件在公共消息中不存在，私聊附件拒绝他人访问。团队停用后禁止转发，恢复后仍需确认。任务草稿在表单取消时没有建单，先讨论和立即执行分别建立待开始和进行中的独立任务。侧栏的待办计数另经点击和回车核对，未改变审批状态。{touch_note}
- **发送后立即刷新**　旧版复现 3 次发送者页面重复显示、收件人只有一条的现象。新版只向本人返回发送编号，按会话和编号合并本地占位与正式回执。前三次分别在收到服务回执后 {refresh_times} 毫秒重新载入，双方各一条，附件字节一致，关联保留并可解除。第四次主动重发同文同附件，两个不同编号的消息均保留。{refresh_coverage}另一次双标签测试在强制刷新后让另一标签先写入。同一会话从版本 {v1} 升至 {v2}，原标签解除关联时收到 409 和刷新提示，先写入的内容保持不变。原标签重新载入并提交后版本升至 {v3}，消息仍只有一条，双方下载的文件与原件一致。
- **工作空间调度**　同一主机上的两个独立 Worker 通过 Kafka、gRPC、Java 和 PostgreSQL 处理两个空间、六个团队。并发上限为 1 时另有 3 项等待，其他空间照常执行。同队并发 4 时第 5 项等待，只有一条排队防护记录。核对周期、调用数、活跃时长、成员权限、优先级、过期、取消、暂停与重新派发。副进程仅在本批真实运行回执后延长等待，并短暂停收主进程以控制分配。两进程竞争最后一个名额，实际终止副进程后，租约到期由主进程第 2 次领取，最终只收到一条有效回复。320、390、768 像素的触屏浏览器都能展开队列、打开并取消确认框、检查无效上限和放弃修改，服务端配置及排队项未变。调度测试结束主空间结算 {usage['settled']['turns']} 次，运行、预留和等待均为 0。
- **依赖与限额**　旧版同一会话内的后续任务会阻止自己的前置任务执行。新版按任务核对条件，先核算 7%，等前置项完成后再核算 8%。首批 20 项全部等待依赖时，第 21 项可独立领取。暂停一项不阻止其他可执行项。扩大空间额度无法绕过团队上限，扩大团队额度无法绕过根任务上限。活跃时长用尽后增加调用次数仍然等待。两组独立验收各结算 7 次，回执逐一对应，最终等待、运行和占位都为零。
- **排队恢复**　备份前保留一个已入库且因调用额度耗尽而等待的请求。重启原实例、从独立包恢复副本，均先核对同一队列编号和账本，再恢复原限额。每个实例各执行一次并返回一次，核算结果为 {queue['expected']}，无残余等待或占位。两个实例使用彼此隔离的数据库。
- **恢复**　在验收实例停写后备份、重启并读取十个场景。从运行包重新解压启动 5445，核对 {recovery['files']} 个受管文件与账号校验记录，再次读取十个场景、交接附件、目标和团队记忆历史、失败重试轨迹与访客权限。暂停恢复实例 Worker 后，重复提交同一消息，恢复时仅收到一个回复和一次完成回执。{duration}

## 交付前仍需处理

| 优先级 | 差距与证据 | 验收条件 |
| --- | --- | --- |
| 调度边界 | 内置核算引擎的实际 Token 用量为 0。已真机回读 Token 配置，非零用量与跨周期判定由 Java 测试覆盖。两执行进程在同一主机。 | 如需非零 Token 实扣或跨主机容灾，须接入产生实际用量的服务并在多台主机验证。 |
{touch_gap}| 大工作台性能 | 多次验收累积数据后，有一次重载等待 9 秒未出现空间选择器。重测将整页加载等待上限调至 18 秒，业务断言不变。{boot}{load_note} | 优先减少首屏逐任务和逐会话读取。确定目标容量并测试冷启动、切换和历史数据增长。当前未验证大规模下的加载时限。 |
| 上线前 | 单机自签证书、后台 screen、回环地址和本地账号。网关同时处理 3 次登录，4 个并行登录曾收到 429。Kafka 为单节点本机链路。 | 针对实际用户数做峰值、长稳、限流恢复与失败重启验证。补可信证书、凭据管理、进程托管、监控告警和受控运维权限。 |
| 上线前 | 验证了停写快照与短时 Worker 暂停。尚未演练断电、整机丢失、在线备份、消息中间件数据丢失与多节点容灾。 | 明确允许的数据损失和恢复时间，验证独立备份、恢复耗时、队列补偿及版本回退。 |
| 运维复核 | 本机启动时 KafkaJS 的 RequestQueue 出现过负定时器告警，恢复库启动初期出现组协调器等待，随后 Worker 就绪并完成核算。Java 集成测试期间本机未连接 OTLP 接收器。 | 核查依赖与 Node.js 版本兼容性、消息消费者启动与重连指标，并联通监控端后验证告警。 |
| 全蓝图签收前 | 控件仍有未直接操作与未覆盖分支，目录按首个文件保存创建，未提供单独新建空目录按钮。 | 对照正式任务、审批和委托的不同入口，补验跨端长历史、任务图拖动、局部退回、历史版本和多空间动态授权。 |
| 外部集成另行验收 | 此次仅用本机团队服务与内置规则引擎。 | 如启用企业身份、模型或设备、Cimi Pack、外部知识库、真实计费或业务系统签收，须另接目标环境实测。 |

逐项证据见同批次的验收报告与 CSV。运行包只包含发布文件和运维脚本，校验摘要为 `{kit_sum}`。"""
guide = root/'docs/product/Cimi_Teams_V5_生产交付.md'
doc = read(guide)
a = doc.index('## 当前结论') if '## 当前结论' in doc else doc.index('<!-- ACCEPTANCE -->')
b = doc.index('## 使用本机实例')
relative = '../../outputs/cimi-teams-'+release+'/'
guide.write_text(doc[:a]+text+'\n\n[打开本地验收报告]('+relative+'验收报告.html) · [逐项验收工作簿]('+relative+'Cimi-Teams-逐项验收.xlsx) · [控件验收表]('+relative+'控件验收.csv) · [未直接操作清单]('+relative+'未直接操作.csv) · [补测分支]('+relative+'补测分支.csv) · [建议卡实测]('+relative+'evidence/suggestion-cards.json) · [任务依赖]('+relative+'evidence/dispatch-dependency.json) · [三级配额]('+relative+'evidence/dispatch-boundaries.json) · [双执行进程回执]('+relative+'evidence/dispatch.json) · [排队恢复]('+relative+'evidence/queue-recovery.json) · [恢复记录]('+relative+'evidence/recovery.json)\n\n'+doc[b:]+'\n')
(dest/'说明.md').write_text('# Cimi Teams V5 验收记录\n\n'+text+'\n\n解压后使用浏览器打开同目录的「验收报告.html」。截图、服务回执与报告需保留在同一个目录结构中。\n')
files = [f for f in dest.rglob('*') if f.is_file() and (proof in f.parents or f.suffix in {'.md','.html','.csv','.json','.xlsx'})]
assert all(not f.is_symlink() for f in files)
manifest = dest/'验收文件.sha256'
manifest.write_text(''.join(hashlib.sha256(f.read_bytes()).hexdigest()+'  '+str(f.relative_to(dest))+'\n' for f in sorted(files)))
archive=dest/'Cimi-Teams-验收证据.zip'
with ZipFile(archive,'w',compression=ZIP_DEFLATED,compresslevel=6) as bundle:
    for f in files+[manifest]:
        bundle.write(f,str(f.relative_to(dest)))
with ZipFile(archive) as bundle:
    assert bundle.testzip() is None
print('PASS checked',len(files),'files',archive)
