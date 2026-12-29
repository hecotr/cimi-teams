/* Cimi Teams prototype · flows layer
   Shared-record workflows for acceptance routes A/B and the ten review items.
   Loaded after app.js; talks to the app through window.CIMI. */

(function () {
  'use strict';

  var C = window.CIMI;
  if (!C) return;
  var H = C.helpers;
  var state = C.state;
  var MEMBERS = C.MEMBERS;
  var WORKITEMS = C.WORKITEMS;
  var DECISIONS = C.DECISIONS;
  var ARTIFACTS = C.ARTIFACTS;
  var RESOURCES = C.RESOURCES;
  var TEAM = C.TEAM;
  var PROJECT = C.PROJECT;
  var DELIVERIES = C.DELIVERIES;
  var VERIFICATIONS = C.VERIFICATIONS;
  var REWORK_ROUNDS = C.REWORK_ROUNDS;
  var EXTERNAL_OPS = C.EXTERNAL_OPS;
  var RESOURCE_EVENTS = C.RESOURCE_EVENTS;
  var INVITE_POOL = C.INVITE_POOL;
  var auditLog = C.auditLog;
  var $ = H.$;
  var $$ = H.$$;
  var esc = H.esc;
  var icon = H.icon;
  var avatar = H.avatar;
  var toast = H.toast;
  var now = H.nowLabel;

  if (!PROJECT.delegations.length) {
    PROJECT.delegations.push({
      taskId: 'task-pay',
      title: '支付 P95 超时修复',
      teamVersion: 'v2',
      orchestrationVersion: 'v3',
      at: '09:12',
      status: '受理'
    });
  }

  var ACTIONS = {};
  var INJECTORS = [];
  var dialogHandlers = {};
  var identityOpen = false;

  window.CIMI_FLOWS = {
    inject: inject,
    afterChange: function () { window.setTimeout(function () { inject(state.view); }, 0); },
    afterIdentity: function (id) { identityOpen = false; renderIdentityMenu(); toast('当前身份：' + memberName(id) + (id === 'observer' ? '（只读）' : '')); },
    resolveDecision: function (record, decision, reason) { resolveFlowDecision(record, decision, reason); },
    openTaskFromMessage: function () { openTaskFromMessage.apply(null, arguments); },
    actions: ACTIONS
  };

  function memberName(id) { return MEMBERS[id] ? MEMBERS[id].name : id; }
  function taskById(id) { return C.conversations.find(function (conv) { return conv.id === id; }); }
  function activeConv() { return taskById(state.activeId) || C.conversations[0]; }
  function refresh() { H.refreshWorld(); }
  function pushAudit(entry) { H.pushAudit(entry); }
  function append(conv, item) { H.appendMessage(conv, item); }

  /* ---------- drawer / modal ---------- */

  function openDrawer(title, sub, bodyHtml) {
    $('#drawer-title').textContent = title;
    $('#drawer-sub').textContent = sub || '';
    $('#drawer-body').innerHTML = bodyHtml;
    $('#drawer-backdrop').hidden = false;
    $('#drawer').scrollTop = 0;
  }

  function closeDrawer() {
    $('#drawer-backdrop').hidden = true;
  }

  function openModal(title, sub, bodyHtml, actions, options) {
    $('#generic-title').textContent = title;
    $('#generic-sub').textContent = sub || '';
    $('#generic-body').innerHTML = bodyHtml;
    dialogHandlers = {};
    var actionHtml = (actions || [{ label: '关闭', kind: 'ghost', id: 'close' }]).map(function (action, index) {
      if (action.handler) dialogHandlers[action.id || 'a' + index] = action.handler;
      return '<button class="' + (action.kind === 'primary' ? 'btn-primary' : 'btn-ghost') + '" type="button" data-modal-act="' + esc(action.id || 'a' + index) + '">' + esc(action.label) + '</button>';
    }).join('');
    $('#generic-actions').innerHTML = actionHtml;
    $('#generic-modal').hidden = false;
    if (options && options.focus) {
      var focus = document.getElementById(options.focus);
      if (focus) focus.focus();
    }
  }

  function closeModal() {
    $('#generic-modal').hidden = true;
  }

  function modalValue(id) {
    var el = document.getElementById(id);
    return el ? el.value.trim() : '';
  }

  function modalChecked(id) {
    var el = document.getElementById(id);
    return !!(el && el.checked);
  }

  function optionList(items, selected, valueKey, labelKey) {
    return items.map(function (item) {
      var value = valueKey ? item[valueKey] : item;
      var label = labelKey ? item[labelKey] : item;
      return '<option value="' + esc(value) + '"' + (value === selected ? ' selected' : '') + '>' + esc(label) + '</option>';
    }).join('');
  }

  function memberOptions(ids, selected) {
    return ids.map(function (id) {
      return '<option value="' + esc(id) + '"' + (id === selected ? ' selected' : '') + '>' + esc(memberName(id)) + '</option>';
    }).join('');
  }

  function field(label, inner) {
    return '<div class="field"><label>' + esc(label) + '</label>' + inner + '</div>';
  }

  function input(id, value, placeholder) {
    return '<input id="' + esc(id) + '" type="text" value="' + esc(value || '') + '" placeholder="' + esc(placeholder || '') + '">';
  }

  function textarea(id, value, placeholder) {
    return '<textarea id="' + esc(id) + '" rows="3" placeholder="' + esc(placeholder || '') + '">' + esc(value || '') + '</textarea>';
  }

  function select(id, optionsHtml) {
    return '<select id="' + esc(id) + '">' + optionsHtml + '</select>';
  }

  /* ---------- identity ---------- */

  function toggleIdentityMenu() {
    identityOpen = !identityOpen;
    renderIdentityMenu();
  }

  function renderIdentityMenu() {
    var menu = $('#identity-menu');
    if (!menu) return;
    menu.hidden = !identityOpen;
    if (!identityOpen) return;
    $$('#identity-menu [data-identity]').forEach(function (btn) {
      btn.setAttribute('aria-current', btn.dataset.identity === state.identity ? 'true' : 'false');
    });
    var rect = $('#identity-btn').getBoundingClientRect();
    menu.style.left = Math.max(12, Math.min(rect.left - 180, window.innerWidth - 252)) + 'px';
    menu.style.top = Math.max(12, rect.top - 132) + 'px';
    menu.style.right = 'auto';
    menu.style.bottom = 'auto';
  }

  function switchIdentity(id) {
    identityOpen = false;
    renderIdentityMenu();
    if (state.identity === id) {
      toast('当前身份已经是 ' + memberName(id));
      return;
    }
    C.setIdentity(id);
  }

  /* ---------- action dispatch ---------- */

  ACTIONS['identity.open'] = function () { toggleIdentityMenu(); };
  ACTIONS['drawer.close'] = closeDrawer;

  ACTIONS['decision.transfer'] = function (recordId) {
    var record = DECISIONS[recordId];
    if (!record) { toast('待办不存在'); return; }
    if (record.state !== 'pending') { toast('该待办已处理：' + (record.outcome || '')); return; }
    var candidates = ['yue', 'zhou'].filter(function (id) { return H.canDecide(record) ? id !== H.decisionHandler(record) : true; });
    openModal('转派待办', record.title + ' · ' + (record.targetVersion || ''),
      field('转派给', select('transfer-to', memberOptions(candidates.length ? candidates : ['yue', 'zhou'], candidates[0] || 'yue'))) +
      field('转派原因', input('transfer-reason', '职责调整，需要当前处理人接手')) +
      '<p class="hint">转派后旧卡片和注意力中心会显示新的当前处理人；只有新的处理人可以提交决定。</p>',
      [{ label: '取消', kind: 'ghost', id: 'close' },
        { label: '确认转派', kind: 'primary', id: 'go', handler: function () {
          var next = modalValue('transfer-to');
          var reason = modalValue('transfer-reason');
          if (!next) { toast('请选择接手人'); return; }
          record.reassignedTo = next;
          record.waitingFor = [next];
          record.eligible = [next];
          record.transferredAt = now();
          record.transferReason = reason;
          pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '转派待办', object: record.title + ' → ' + memberName(next), result: '成功', tone: 'ok' });
          append(taskById(record.taskId), { type: 'event', kind: '转派', time: now(), text: '待办「' + record.title + '」已转派给 ' + memberName(next), meta: '原因：' + reason + '；只有新处理人可以提交决定' });
          closeModal();
          refresh();
          toast('已转派给 ' + memberName(next) + '：旧卡片会显示当前处理人');
        } }]);
  };

  ACTIONS['decision.escalate'] = function (recordId) {
    var record = DECISIONS[recordId];
    if (!record) return;
    if (record.state !== 'pending') { toast('该待办已处理'); return; }
    record.escalatedAt = now();
    record.waitingFor = [record.escalatedTo || 'yue'];
    if (record.eligible.indexOf(record.escalatedTo || 'yue') < 0) record.eligible.push(record.escalatedTo || 'yue');
    pushAudit({ time: now(), actor: '系统', member: '', action: '待办超时升级', object: record.title + ' → ' + memberName(record.escalatedTo || 'yue'), result: '已升级', tone: 'wait' });
    append(taskById(record.taskId), { type: 'event', kind: '升级', time: now(), text: '待办「' + record.title + '」超时，已升级给 ' + memberName(record.escalatedTo || 'yue'), meta: '超时提醒与升级记录写入审计' });
    refresh();
    toast('已模拟超时：当前处理人升级为 ' + memberName(record.escalatedTo || 'yue'));
  };

  ACTIONS['create.lightweight'] = function () {
    var blank = { id: 'blank', name: '空白画布', stages: [] };
    C.orchestration.stages = [];
    C.orchestration.enabledStages = [];
    C.orchestration.presetId = 'blank';
    C.orchestration.dirty = false;
    pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '启用轻量协作配置', object: '无阶段', result: '成功', tone: 'ok' });
    C.helpers.fillOrchestrationSelect();
    C.helpers.openTaskModal('', '轻量协作示例：整理发布检查清单');
    closeDrawer();
    toast('已切换为轻量协作配置：新任务不设阶段，直接按工作项推进');
  };

  function runAction(name, target, button) {
    var action = ACTIONS[name];
    if (!action) {
      toast('这个操作在原型中尚未接入');
      return;
    }
    try {
      action(target, button);
    } catch (error) {
      console.error(error);
      toast('操作失败：' + error.message);
    }
  }

  document.addEventListener('click', function (event) {
    var flowBtn = event.target.closest('[data-flow-action]');
    if (flowBtn) {
      event.preventDefault();
      runAction(flowBtn.dataset.flowAction, flowBtn.dataset.target, flowBtn);
      return;
    }
    var modalBtn = event.target.closest('[data-modal-act]');
    if (modalBtn) {
      var key = modalBtn.dataset.modalAct;
      if (key === 'close') { closeModal(); return; }
      var handler = dialogHandlers[key];
      if (handler) {
        event.preventDefault();
        handler();
      }
      return;
    }
    if (event.target.closest('#identity-btn') || event.target.closest('#rail-avatar')) {
      event.preventDefault();
      toggleIdentityMenu();
      return;
    }
    var identityBtn = event.target.closest('#identity-menu [data-identity]');
    if (identityBtn) {
      event.preventDefault();
      switchIdentity(identityBtn.dataset.identity);
      return;
    }
    if (event.target.closest('#pack-btn')) {
      event.preventDefault();
      openPack();
      return;
    }
    if (event.target.closest('#guide-btn')) {
      event.preventDefault();
      openGuide();
      return;
    }
    if (event.target.closest('#drawer-close') || event.target.id === 'drawer-backdrop') {
      closeDrawer();
      return;
    }
    if (event.target.id === 'generic-modal') {
      closeModal();
      return;
    }
    if (!event.target.closest('#identity-menu')) {
      identityOpen = false;
      renderIdentityMenu();
    }
  });

  document.addEventListener('keydown', function (event) {
    if (event.key !== 'Escape') return;
    if (!$('#drawer-backdrop').hidden) { closeDrawer(); return; }
    if (!$('#generic-modal').hidden) { closeModal(); return; }
    if (identityOpen) {
      identityOpen = false;
      renderIdentityMenu();
    }
  });

  document.addEventListener('input', function (event) {
    if (event.target.id !== 'tm-search') return;
    var query = event.target.value.trim().toLowerCase();
    var select = $('#tm-link');
    if (!select) return;
    var current = select.value;
    var options = C.conversations.filter(function (conv) {
      return conv.kind === 'task' && (!query || conv.title.toLowerCase().indexOf(query) >= 0);
    });
    select.innerHTML = options.map(function (conv) {
      return '<option value="' + esc(conv.id) + '"' + (conv.id === current ? ' selected' : '') + '>' + esc(conv.title + '（' + conv.status.text + '）') + '</option>';
    }).join('');
    if (!options.some(function (conv) { return conv.id === current; }) && options.length) select.value = options[0].id;
  });

  /* ---------- render injection ---------- */

  function inject(view) {
    INJECTORS.forEach(function (injector) {
      try {
        injector(view);
      } catch (error) {
        console.error(error);
      }
    });
  }

  function addInjector(fn) { INJECTORS.push(fn); }

  function chainItem(index, title, meta, actionsHtml, stateClass) {
    return '<div class="chain-item' + (stateClass ? ' ' + stateClass : '') + '">' +
      '<span class="chain-index">' + index + '</span>' +
      '<div class="chain-main">' +
        '<div class="chain-title">' + title + '</div>' +
        (meta ? '<div class="chain-meta">' + meta + '</div>' : '') +
        (actionsHtml ? '<div class="chain-actions">' + actionsHtml + '</div>' : '') +
      '</div>' +
    '</div>';
  }

  function actionBtn(label, action, target, kind) {
    return '<button class="' + (kind || 'linkbtn') + '" type="button" data-flow-action="' + esc(action) + '"' +
      (target ? ' data-target="' + esc(target) + '"' : '') + '>' + label + '</button>';
  }

  /* ---------- guide drawer ---------- */

  function routeAStatus() {
    var conv = taskById('task-pay');
    var delivery = deliveriesOf('task-pay')[0];
    var round = Object.keys(REWORK_ROUNDS).map(function (id) { return REWORK_ROUNDS[id]; }).filter(function (item) { return item.taskId === 'task-pay'; })[0];
    var ver = VERIFICATIONS['ver-v3'];
    return {
      lateV2: !!conv.flowA && !!conv.flowA.v2Late,
      dual: !!ver,
      approval: DECISIONS['ap-1'] && DECISIONS['ap-1'].state !== 'pending',
      delivery: !!delivery,
      accepted: delivery && delivery.state === 'accepted',
      rework: !!round
    };
  }

  function routeBStatus() {
    var conv = taskById('task-return');
    return {
      tasks: !!conv.flowB && conv.flowB.created > 0,
      revoked: !!conv.flowB && !!conv.flowB.revoked,
      late: !!conv.flowB && !!conv.flowB.late,
      opinions: !!conv.flowB && !!conv.flowB.opinions,
      adjudicated: DECISIONS['adj-1'] && DECISIONS['adj-1'].state !== 'pending'
    };
  }

  function openGuide() {
    var a = routeAStatus();
    var b = routeBStatus();
    var spot = [
      ['团队版本切换', 'team.enableVersion', 'v1', '在团队视图启用 v1，再从任务中心发起任务，检查任务头使用 v1 快照。'],
      ['负责人/验收人互换', 'task.swapRoles', '', '任务侧栏「调整负责人 / 验收人」，互换后检查会话头、任务中心与成员面板。'],
      ['待办转派', 'decision.transfer', 'ap-1', '在审批卡或注意力中心转派给 林越，旧卡片显示当前处理人。'],
      ['无阶段任务', 'create.lightweight', '', '编排页载入「空白画布」并启用，然后新建任务。'],
      ['文件合并', 'artifact.conflict', 'merge', '产物中心选「连接池配置.json」，创建合并工作项。'],
      ['引用中的 @', 'quote.demo', '', '讨论会话用「引用」引用含 @Probe 的旧消息，检查唤醒预览与回执。'],
      ['故障恢复', 'control.fail', 'probe', '任务控制抽屉模拟成员失败，再从检查点恢复。'],
      ['在途取消', 'control.cancel', '', '任务控制抽屉取消任务，查看在途外部操作与人工核实入口。']
    ];
    var html =
      '<div class="drawer-section"><h3>路线 A · 支付 P95 超时修复</h3>' +
        chainItem('A', '从 Pack 委托进入任务', '项目卡 → 委托 → 支付 P95 超时修复', actionBtn('打开 Pack 项目卡', 'pack.open')) +
        chainItem('1', 'v2 测试中提交 v3 / 迟到报告归档', a.lateV2 ? '已归档：v2 报告只证明 v2' : '待操作', actionBtn('去处理', 'guide.jump', 'routeA')) +
        chainItem('2', '订阅 + @Probe 双触发，只运行一次 v3 验证', a.dual ? '验证记录已合并两个来源' : '待操作', actionBtn('去处理', 'guide.jump', 'routeA')) +
        chainItem('3', '真人批准团队验收', a.approval ? '已处理' : '待操作', actionBtn('去处理', 'guide.jump', 'routeA')) +
        chainItem('4', '提交 Pack 业务验收 / 两次驳回只建一轮返工', a.delivery ? (a.accepted ? '业务已验收' : '交付处理中') : '未提交', actionBtn('去处理', 'guide.jump', 'routeA')) +
        chainItem('5', '返工后重新交付并完成业务验收', a.accepted ? '已完成' : '待完成', actionBtn('去处理', 'guide.jump', 'routeA')) +
      '</div>' +
      '<div class="drawer-section"><h3>路线 B · 华东退货归因</h3>' +
        chainItem('B', '从公共讨论一条消息交办', b.tasks ? '已产生任务卡' : '待操作', actionBtn('打开讨论消息', 'guide.jump', 'discussion')) +
        chainItem('1', '授权 → 撤权 → 迟到结果复核', b.revoked && b.late ? '已完成' : '待操作', actionBtn('去处理', 'guide.jump', 'routeB')) +
        chainItem('2', '两种归因意见与定向验证', b.opinions ? '已产生意见与验证' : '待操作', actionBtn('去处理', 'guide.jump', 'routeB')) +
        chainItem('3', '真人裁决并形成决策记录', b.adjudicated ? '已裁决' : '待操作', actionBtn('去处理', 'guide.jump', 'routeB')) +
      '</div>' +
      '<div class="drawer-section"><h3>点验项</h3><div class="detail-list">' +
        spot.map(function (item) {
          return '<div class="detail-row"><span><b>' + esc(item[0]) + '</b><br><span class="hint">' + esc(item[3]) + '</span></span>' +
            actionBtn('打开', item[1], item[2]) + '</div>';
        }).join('') +
      '</div></div>' +
      '<div class="record-note">' + icon('i-info') + '<span>所有步骤都写入同一条任务/工作项/待办/产物版本记录，处理后在任一入口查看应显示同一结果。</span></div>';
    openDrawer('验收导航', '两条业务流程与十个修改项的可点击入口', html);
  }

  ACTIONS['guide.jump'] = function (target) {
    closeDrawer();
    if (target === 'routeA') {
      C.setView('chat');
      C.selectConversation('task-pay');
      H.renderInspector();
      setTimeout(function () { window.CIMI_FLOWS.inject('chat'); }, 30);
      return;
    }
    if (target === 'routeB' || target === 'discussion') {
      C.setView('chat');
      C.selectConversation(target === 'discussion' ? 'discussion' : 'task-return');
      H.renderInspector();
      setTimeout(function () { window.CIMI_FLOWS.inject('chat'); }, 30);
      return;
    }
    if (target === 'team') { C.setView('team'); return; }
    if (target === 'artifacts') { C.setView('artifacts'); return; }
  };

  /* ---------- chat injection: source link ---------- */

  addInjector(function (view) {
    if (view !== 'chat') return;
    var conv = activeConv();
    var meta = $('#thread-meta');
    if (!meta || !conv) return;
    if (meta.querySelector('[data-flow-source]')) return;
    if (!conv.source) return;
    var sourceId = conv.source.messageId;
    if (!sourceId && conv.source.type !== 'pack') return;
    var label = conv.source && conv.source.type === 'pack'
      ? '来源 Pack / ' + (PROJECT.id)
      : '来源消息 / ' + (sourceId || '');
    meta.insertAdjacentHTML('beforeend', '<span class="meta-item" data-flow-source="1">' +
      '<button class="linkbtn" type="button" data-flow-action="task.source">' + esc(label) + '</button></span>');
  });

  /* Feature modules append below through registerFeature(). */

  function registerFeature(name, feature) {
    if (!name || !feature) return;
    if (feature.actions) {
      Object.keys(feature.actions).forEach(function (key) { ACTIONS[key] = feature.actions[key]; });
    }
    if (feature.inject) addInjector(feature.inject);
    if (feature.init) feature.init();
  }

  // Remaining feature modules are appended in the same closure below.

  /* ==========================================================
     Feature: Pack project card, team enable, delegation
     ========================================================== */

  function deliveriesOf(taskId) {
    return Object.keys(DELIVERIES).map(function (id) { return DELIVERIES[id]; }).filter(function (item) { return item.taskId === taskId; });
  }

  function deliveryStateLabel(delivery) {
    if (!delivery) return '';
    if (delivery.state === 'pending') return '待业务验收';
    if (delivery.state === 'accepted') return '业务已验收';
    if (delivery.state === 'rejected') return '业务已驳回';
    return delivery.state;
  }

  function openPack() {
    var delegations = PROJECT.delegations.slice().reverse();
    var deliveryCards = Object.keys(DELIVERIES).map(function (id) { return DELIVERIES[id]; }).reverse();
    var packDecisions = Object.keys(DECISIONS).map(function (id) { return DECISIONS[id]; }).filter(function (record) { return record.kind === 'pack-acceptance'; });
    var openPackTask = false;
    var pending = packDecisions.filter(function (record) {
      if (record.state === 'pending') { openPackTask = true; return true; }
      return false;
    });

    var delegationRows = delegations.length ? delegations.map(function (item) {
      var task = taskById(item.taskId);
      return '<div class="pack-row">' +
        '<div class="pack-row-main"><div class="pack-row-title">' + esc(task ? task.title : item.title) + '</div>' +
          '<div class="pack-row-meta">团队 ' + esc(item.teamVersion) + ' · 编排 ' + esc(item.orchestrationVersion) +
          ' · 受理 ' + esc(item.at) + '</div></div>' +
        '<span class="tag ' + (item.status === '业务已验收' ? 'tag-ok' : item.status === '已拒绝' ? 'tag-fail' : 'tag-run') + '">' + esc(item.status) + '</span>' +
        (task ? actionBtn('打开任务', 'taskref.open', task.id) : '') +
      '</div>';
    }).join('') : '<p class="hint">还没有委托记录。</p>';

    var deliveryRows = deliveryCards.length ? deliveryCards.map(function (delivery) {
      var task = taskById(delivery.taskId);
      var record = DECISIONS['pack-accept-' + delivery.id.replace('D', '')];
      return '<div class="pack-row">' +
        '<div class="pack-row-main"><div class="pack-row-title">交付 ' + esc(delivery.id) + ' · ' + esc(task ? task.title : '') + '</div>' +
          '<div class="pack-row-meta">产品版本 ' + esc(delivery.version) + ' · 被验证报告 ' + esc(delivery.reportVersion || delivery.version) +
          ' · 驳回 ' + (delivery.rejections || []).length + ' 次' +
          (delivery.reworkRoundId ? ' · 返工 ' + esc(delivery.reworkRoundId) : '') + '</div></div>' +
        '<span class="tag ' + (delivery.state === 'accepted' ? 'tag-ok' : delivery.state === 'rejected' ? 'tag-fail' : 'tag-wait') + '">' + esc(deliveryStateLabel(delivery)) + '</span>' +
        (record && record.state === 'pending' ? actionBtn('去验收', 'taskref.open', delivery.taskId) : '') +
      '</div>';
    }).join('') : '<p class="hint">还没有提交给 Pack 的交付版本。</p>';

    var pendingRows = pending.length ? pending.map(function (record) {
      return '<div class="pack-row"><div class="pack-row-main"><div class="pack-row-title">' + esc(record.title) + '</div>' +
        '<div class="pack-row-meta">' + esc(record.targetVersion) + ' · 等待 ' + esc(memberName(H.decisionHandler(record))) + '</div></div>' +
        '<button class="btn-ghost" type="button" data-flow-action="pack.openTask" data-target="' + esc(record.taskId) + '">去处理</button></div>';
    }).join('') : '<p class="hint">没有等待 Pack 侧处理的交付。</p>';

    var html =
      '<div class="drawer-section"><h3>项目</h3>' +
        '<div class="detail-list">' +
          '<div class="detail-row"><span>' + esc(PROJECT.name) + '</span><span class="tag">' + esc(PROJECT.id) + '</span></div>' +
          '<div class="detail-row"><span>项目内已启用团队版本</span><span class="tag ' + (PROJECT.authorized ? 'tag-ok' : 'tag-fail') + '">' + esc(PROJECT.enabledTeamVersion) + (PROJECT.authorized ? ' 已授权' : ' 未授权') + '</span></div>' +
          '<div class="detail-row"><span>当前团队启用</span><span class="tag tag-run">' + esc(TEAM.version) + '</span></div>' +
          '<div class="detail-row"><span>编排启用版本</span><span class="tag tag-run">' + esc(C.orchestration.enabledVersion) + '</span></div>' +
        '</div>' +
        '<div class="drawer-actions">' +
          '<button class="btn-primary" type="button" data-flow-action="pack.delegate">委托新任务</button>' +
          '<button class="btn-ghost" type="button" data-flow-action="pack.denied">模拟未授权委托</button>' +
          '<button class="btn-ghost" type="button" data-flow-action="project.enable">项目内启用</button>' +
        '</div>' +
      '</div>' +
      '<div class="drawer-section"><h3>委托记录</h3>' + delegationRows + '</div>' +
      '<div class="drawer-section"><h3>交付与业务验收</h3>' + deliveryRows +
        '<div class="drawer-note">Pack 业务验收绑定具体交付版本；重复驳回同一交付只累加原因，不新建返工轮次。</div></div>' +
      '<div class="drawer-section"><h3>Pack 待办</h3>' + pendingRows + '</div>';
    openDrawer('Cimi Pack · ' + PROJECT.name, '首期由 Pack 委托项目内已授权的 Team，业务验收在 Pack 完成', html);
  }

  ACTIONS['pack.open'] = openPack;
  ACTIONS['pack.delegate'] = function () { openDelegateModal(false); };
  ACTIONS['pack.denied'] = function () { openDelegateModal(true); };
  ACTIONS['pack.openTask'] = function (taskId) {
    closeDrawer();
    C.setView('chat');
    C.selectConversation(taskId);
    setTimeout(function () { C.helpers.refreshWorld(); }, 10);
  };
  ACTIONS['project.enable'] = function () { openProjectEnableModal(); };

  function teamVersionOptions(selected) {
    return TEAM.versions.map(function (version) {
      return '<option value="' + esc(version.v) + '"' + (version.v === selected ? ' selected' : '') + '>' +
        esc(version.v) + ' · ' + esc(version.note) + '</option>';
    }).join('');
  }

  function openDelegateModal(denied) {
    var preferred = denied ? 'v4' : PROJECT.enabledTeamVersion;
    var html =
      '<div class="field"><label for="deleg-goal">任务目标</label>' +
        '<input id="deleg-goal" type="text" value="检查库存接口慢查询并给出修复与验证结论">' +
      '</div>' +
      '<div class="field-row">' +
        '<div class="field"><label for="deleg-team">团队配置版本</label><select id="deleg-team">' + teamVersionOptions(preferred) + '</select></div>' +
        '<div class="field"><label for="deleg-orch">编排版本</label><select id="deleg-orch">' +
          '<option value="' + esc(C.orchestration.enabledVersion) + '">' + esc(C.orchestration.enabledVersion) + ' · 已启用</option>' +
          '<option value="' + esc(C.orchestration.draftVersion) + '">' + esc(C.orchestration.draftVersion) + ' · 草稿</option>' +
        '</select></div>' +
      '</div>' +
      '<div class="field-row">' +
        '<div class="field"><label for="deleg-owner">业务负责人</label><select id="deleg-owner">' + memberOptions(['yue', 'zhou'], 'yue') + '</select></div>' +
        '<div class="field"><label for="deleg-verifier">验收人</label><select id="deleg-verifier">' + memberOptions(['zhou', 'yue'], 'zhou') + '</select></div>' +
      '</div>' +
      '<div class="record-note ' + (denied ? 'is-bad' : '') + '">' + icon('i-info') +
        '<span>' + (denied ? '将模拟一次未获项目授权的委托：Pack 会拒绝并说明原因。' : '只有项目内已启用并授权的团队版本可以受理；受理后生成独立任务与启动快照。') + '</span>' +
      '</div>';
    openModal(denied ? '模拟未授权委托' : '从 Pack 委托任务', '委托指向具体团队配置与编排版本，受理后固定启动快照', html, [
      { label: '取消', kind: 'ghost', id: 'close' },
      { label: denied ? '发起未授权委托' : '发起委托', kind: 'primary', id: 'go', handler: function () {
        var version = modalValue('deleg-team');
        var orch = modalValue('deleg-orch');
        var goal = modalValue('deleg-goal') || '检查库存接口慢查询';
        var owner = modalValue('deleg-owner');
        var verifier = modalValue('deleg-verifier');
        closeModal();
        if (denied || version !== PROJECT.enabledTeamVersion || !PROJECT.authorized) {
          showDenial(version, orch);
          return;
        }
        var task = createDelegatedTask({ goal: goal, teamVersion: version, orchVersion: orch, ownerId: owner, verifierId: verifier });
        PROJECT.delegations.push({ taskId: task.id, title: task.title, teamVersion: version, orchestrationVersion: orch, at: now(), status: '受理' });
        pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '项目委托', object: task.title + ' / 团队 ' + version + ' / 编排 ' + orch, result: '受理', tone: 'ok' });
        refresh();
        openDrawer('委托已受理', PROJECT.id + ' → ' + task.title,
          '<div class="drawer-section"><h3>受理结果</h3><div class="detail-list">' +
            '<div class="detail-row"><span>任务</span><b>' + esc(task.title) + '</b></div>' +
            '<div class="detail-row"><span>团队快照</span><span class="tag tag-run">' + esc(version) + '</span></div>' +
            '<div class="detail-row"><span>编排快照</span><span class="tag tag-run">' + esc(orch) + '</span></div>' +
            '<div class="detail-row"><span>业务负责人 / 验收人</span><span>' + esc(memberName(owner)) + ' / ' + esc(memberName(verifier)) + '</span></div>' +
          '</div><div class="drawer-actions">' + actionBtn('打开任务入口', 'pack.openTask', task.id) + '</div></div>' +
          '<div class="record-note is-ok">' + icon('i-check') + '<span>Pack 可随时查询同一协作任务的进度、待办与版本化产物；业务验收仍在 Pack 完成。</span></div>');
      } }
    ]);
  }

  function showDenial(version, orch) {
    pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '项目委托', object: '团队 ' + version + ' / 编排 ' + orch, result: '拒绝', tone: 'fail' });
    openModal('委托被拒绝', '未获项目授权的配置不能承接任务',
      '<div class="record-note is-bad">' + icon('i-alert') + '<span>拒绝原因：团队配置 ' + esc(version) + ' 未在项目 ' + esc(PROJECT.id) + ' 内启用或授权。项目内当前启用的是 ' + esc(PROJECT.enabledTeamVersion) + '。</span></div>' +
      '<div class="detail-list"><div class="detail-row"><span>调用来源</span><span>Pack / ' + esc(PROJECT.id) + '</span></div>' +
        '<div class="detail-row"><span>候选版本</span><span>' + esc(version) + '</span></div>' +
        '<div class="detail-row"><span>处理建议</span><span>由项目管理员在团队视图「项目内启用」该版本后再委托</span></div></div>',
      [{ label: '关闭', kind: 'ghost', id: 'close' }, { label: '去项目内启用', kind: 'primary', id: 'enable', handler: function () {
        closeModal();
        C.setView('team');
        setTimeout(function () { openProjectEnableModal(version); }, 120);
      } }]);
  }

  function createDelegatedTask(opts) {
    var time = now();
    var id = 'task-packed-' + Date.now();
    var sourceStages = (C.orchestration.enabledStages || []).map(function (stage, index) {
      return Object.assign({}, stage, { code: 'P' + (index + 1), note: stage.exit });
    });
    if (opts.orchVersion !== C.orchestration.enabledVersion) {
      sourceStages = (C.orchestration.stages || []).map(function (stage, index) {
        return Object.assign({}, stage, { code: 'P' + (index + 1), note: stage.exit });
      });
    }
    var lightweight = !sourceStages.length;
    var first = sourceStages[0] || null;
    var task = {
      id: id,
      kind: 'task',
      title: (opts.goal.length > 18 ? opts.goal.slice(0, 18) + '…' : opts.goal),
      avatarText: '库',
      status: { text: lightweight ? '轻量协作' : '进行中', tone: 'run' },
      preview: '阿蓝：任务由 Pack 委托创建，启动快照已固定。',
      time: time,
      unread: 0,
      policy: 'leader',
      stageIndex: 0,
      paused: false,
      cancelled: false,
      stages: sourceStages,
      config: { team: opts.teamVersion, orchestration: opts.orchVersion },
      ownerId: opts.ownerId,
      verifierId: opts.verifierId,
      source: { type: 'pack', projectId: PROJECT.id, delegationId: 'DEL-' + Date.now() },
      due: '12-13 18:00',
      priority: 'P2',
      meta: [
        { label: '团队', value: opts.teamVersion },
        { label: '阶段', value: first ? first.code + ' ' + first.name : '轻量协作（无阶段）' },
        { label: '负责人', value: memberName(opts.ownerId) },
        { label: '验收人', value: memberName(opts.verifierId) }
      ],
      members: [
        { id: 'lan', stateText: '拆解中', tone: 'work', doing: '拆解 Pack 委托任务', wake: '未 @ 时由 Leader 响应' },
        { id: opts.ownerId, stateText: '负责', tone: 'idle', doing: '关注进度', wake: '人工' },
        { id: opts.verifierId, stateText: '待验收', tone: 'idle', doing: '等待产物提交', wake: '被验收请求唤醒' }
      ],
      messages: [
        { type: 'day', text: '今天 12月8日' },
        { type: 'event', kind: '委托', time: time,
          text: '任务由 Cimi Pack 委托受理，团队 ' + opts.teamVersion + ' 与编排 ' + opts.orchVersion + ' 已固定为启动快照',
          meta: '来源 ' + PROJECT.id + '，业务验收由 Pack 保存' },
        { type: 'msg', author: 'lan', time: time, provenance: 'flow',
          text: lightweight ? '任务已受理，采用轻量协作，直接按工作项推进。' : '任务已受理，按 ' + opts.orchVersion + ' 的 ' + sourceStages.length + ' 个阶段推进。先确认验收条件，再拆工作项。' }
      ],
      inspector: {
        goal: opts.goal,
        success: [
          { text: '接口 P95 ≤ 300ms', done: false },
          { text: memberName(opts.verifierId) + ' 确认交付版本与验收记录一致', done: false },
          { text: 'Pack 业务验收通过', done: false }
        ],
        stageNotes: sourceStages.map(function (stage) { return stage.exit; }),
        workitems: [],
        artifacts: [],
        events: [
          { time: time, text: 'Pack 委托受理，快照固定', src: PROJECT.id },
          { time: time, text: '业务负责人 ' + memberName(opts.ownerId) + '，验收人 ' + memberName(opts.verifierId), src: '委托记录' }
        ],
        subscriptions: [{ text: '阿蓝 监听验收条件确认事件，确认后拆解工作项。' }],
        runtime: [['并发', '0 / 5'], ['活跃执行', '1'], ['等待成员', '0'], ['本轮消耗', '0.1k tokens']]
      }
    };
    C.conversations.unshift(task);
    state.activeId = id;
    state.taskSelected = id;
    C.helpers.renderChannels();
    C.helpers.renderThread();
    C.helpers.renderInspector();
    C.setView('chat');
    return task;
  }

  function openProjectEnableModal(presetVersion) {
    var html =
      '<div class="field"><label for="enable-team">要启用的团队版本</label><select id="enable-team">' + teamVersionOptions(presetVersion || TEAM.version) + '</select></div>' +
      '<div class="field"><label for="enable-orch">项目默认编排版本</label><select id="enable-orch">' +
        '<option value="' + esc(C.orchestration.enabledVersion) + '">' + esc(C.orchestration.enabledVersion) + ' · 已启用</option>' +
        '<option value="' + esc(C.orchestration.draftVersion) + '">' + esc(C.orchestration.draftVersion) + ' · 草稿</option>' +
      '</select></div>' +
      '<label class="record-note"><input id="enable-auth" type="checkbox" checked> 我确认项目管理员已授权该版本在 ' + esc(PROJECT.id) + ' 内启用，并同意 Pack 委托</label>' +
      '<p class="hint">启用只影响后续新任务；已有任务继续使用自己的启动快照。撤权会实时重新校验，不受快照保护。</p>';
    openModal('项目内启用团队配置', '确认版本、授权范围后，Pack 才能委托该版本',
      html, [
        { label: '取消', kind: 'ghost', id: 'close' },
        { label: '确认启用', kind: 'primary', id: 'enable', handler: function () {
          var version = modalValue('enable-team');
          var orch = modalValue('enable-orch');
          var auth = modalChecked('enable-auth');
          if (!auth) { toast('需要项目管理员确认授权'); return; }
          TEAM.version = version;
          TEAM.versions.forEach(function (item) {
            item.state = item.v === version ? '已启用' : item.state === '已启用' ? '已归档' : item.state;
          });
          PROJECT.enabledTeamVersion = version;
          PROJECT.authorized = true;
          pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '项目内启用团队版本', object: version + ' / 编排 ' + orch, result: '成功', tone: 'ok' });
          closeModal();
          refresh();
          toast('团队 ' + version + ' 已在项目内启用并授权；新任务将使用该快照');
        } }
      ]);
  }

  /* ==========================================================
     Feature: E18 version verification, team acceptance, Pack rework
     ========================================================== */

  ACTIONS['e18.lateV2'] = function () {
    var conv = taskById('task-pay');
    if (conv.flowA && conv.flowA.v2Late) { toast('v2 迟到报告已归档，只证明 v2'); return; }
    conv.flowA = Object.assign({}, conv.flowA, { v2Late: true });
    var report = H.artifactByName('压测报告.md');
    var v2 = report.versions.find(function (item) { return item.version === 'v2'; });
    if (v2) v2.state = '迟到归档 · 仅证明 v2';
    append(conv, { type: 'event', kind: '版本', time: now(), text: 'v2 迟到报告到达：验证记录输入版本为 v2，报告归入 v2', meta: '不并入 v3 验证；v3 必须取得适用证据' });
    append(conv, { type: 'msg', author: 'probe', time: now(), provenance: 'manual',
      text: '补充说明：这份报告是在 v2 输入上跑的，只能证明 v2。后来提交的 v3 需要重新验证，不能复用 v2 的结论。',
      blocks: [{ type: 'artifacts', title: '产物', meta: 'v2 迟到归档', items: [
        { name: '压测报告.md', version: 'v2', state: '迟到归档 · 仅证明 v2', tone: 'wait' }
      ], foot: '报告版本、输入版本与验收条件版本一起固定；迟到的 v2 报告留在 v2。' }]
    });
    pushAudit({ time: now(), actor: 'Probe', member: 'probe', action: '提交迟到测试报告', object: '压测报告 v2（输入 v2）', result: '归档仅证明 v2', tone: 'wait' });
    refresh();
    toast('v2 报告已归入 v2，不会证明 v3');
  };

  ACTIONS['e18.dualTrigger'] = function () {
    if (VERIFICATIONS['ver-v3']) { toast('同一验证记录已存在：两个触发只运行一次'); return; }
    var conv = taskById('task-pay');
    var time = now();
    VERIFICATIONS['ver-v3'] = {
      id: 'ver-v3', taskId: 'task-pay', targetVersion: 'v3', artifact: '压测报告.md', executorId: 'probe',
      triggers: [
        { type: 'subscription', label: 'Probe 订阅 dev-042 完成事件', at: '09:45' },
        { type: 'mention', label: '林越 在会话中 @Probe 要求验证 v3', at: '10:01' }
      ],
      stopCondition: 'v3 回归 P95 ≤ 1s 且 5xx = 0',
      state: 'passed', dedupeKey: 'qa-051 / 输入 v3 / 验收目的 N3'
    };
    DECISIONS['ver-v3'] = {
      id: 'ver-v3', taskId: 'task-pay', kind: 'verification', title: 'v3 定向回归验证', state: 'passed',
      targetVersion: 'v3', basis: ['触发来源：订阅 dev-042 完成', '触发来源：@Probe 明确要求', '去重键：qa-051 + 输入 v3 + 验收目的'],
      waitingFor: ['probe'], eligible: ['probe'], affectedWorkitems: ['qa-051'], decisionScope: '验证记录',
      decidedBy: 'probe', decidedAt: time, outcome: '两个触发合并为一次验证：v3 回归通过，报告 v3 提交待团队验收',
      items: [], reason: '同一输入版本、同一验收目的只建一条验证记录'
    };
    var report = H.artifactByName('压测报告.md');
    report.versions.forEach(function (item) { if (item.version === 'v3') item.state = '本期验证通过'; });
    append(conv, { type: 'event', kind: '验证', time: time, text: '订阅事件与人工 @ 同时要求验证 v3：合并为一条验证记录，只运行一次', meta: '两个触发来源均可追溯；重复事件被去重' });
    append(conv, { type: 'msg', author: 'probe', time: time, provenance: 'subscribe',
      text: '两个来源要求的是同一份输入 v3、同一个验收目的，已合并为一次回归。结果：P95 0.82s，5xx 0，报告 v3 待团队验收。',
      blocks: [{ type: 'decision', id: 'ver-v3' }]
    });
    pushAudit({ time: time, actor: 'Probe', member: 'probe', action: '执行合并验证', object: 'v3 / 触发 2 个 / 记录 1 条', result: '通过', tone: 'ok' });
    refresh();
    toast('验证记录 V3-1 已合并两个触发来源，只运行一次');
  };

  function activeDelivery(taskId) {
    var list = deliveriesOf(taskId);
    return list.length ? list[list.length - 1] : null;
  }

  function submitDelivery(version, reportVersion) {
    var conv = taskById('task-pay');
    if (activeDelivery('task-pay')) { toast('当前任务已有交付版本，等待 Pack 处理'); return; }
    var time = now();
    var id = 'D' + (Object.keys(DELIVERIES).length + 1);
    DELIVERIES[id] = {
      id: id, taskId: 'task-pay', version: version, reportVersion: reportVersion, testVersion: reportVersion,
      state: 'pending', submittedAt: time, submittedBy: state.identity,
      basis: ['团队验收通过', '压测报告 ' + reportVersion, '变更说明 ' + version],
      rejections: [], reworkRoundId: null
    };
    DECISIONS['pack-accept-' + id.replace('D', '')] = {
      id: 'pack-accept-' + id.replace('D', ''), taskId: 'task-pay', kind: 'pack-acceptance', title: 'Pack 业务验收 · 交付 ' + id,
      state: 'pending', targetVersion: '交付 ' + id + '（产品 ' + version + '）', basis: ['压测报告 ' + reportVersion, '团队验收记录'],
      waitingFor: ['yue'], eligible: ['yue'], affectedWorkitems: [], decisionScope: 'Pack 业务验收',
      deliveryId: id, items: [], decidedBy: null, decidedAt: null, outcome: null, reason: null
    };
    append(conv, { type: 'event', kind: '交付', time: time, text: '已向 Pack 提交交付 ' + id + '（产品 ' + version + ' / 报告 ' + reportVersion + '）', meta: '业务验收绑定交付版本与依据；团队验收已完成' });
    append(conv, { type: 'msg', author: 'lan', time: time, provenance: 'flow',
      text: '团队验收已完成，向 Pack 提交交付 ' + id + '。产物版本和业务验收绑定，Pack 退回只重做受影响工作。',
      blocks: [{ type: 'decision', id: 'pack-accept-' + id.replace('D', '') }]
    });
    conv.inspector.success[1].done = true;
    pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '提交 Pack 业务验收', object: '交付 ' + id + ' / 产品 ' + version + ' / 报告 ' + reportVersion, result: '待业务验收', tone: 'wait' });
    refresh();
    toast('已提交 Pack 业务验收：交付 ' + id + '（产品 ' + version + '）');
  }

  ACTIONS['e18.submitDelivery'] = function () {
    var ap = DECISIONS['ap-1'];
    if (!ap || ap.state !== 'approved') { toast('需要先由 周岚 完成团队验收'); return; }
    var ap2 = DECISIONS['ap-2'];
    if (ap2 && ap2.state === 'approved') { submitDelivery('v4', 'v4'); return; }
    submitDelivery('v3', 'v3');
  };

  function acceptDelivery(record) {
    var delivery = DELIVERIES[record.deliveryId];
    if (!delivery) return;
    var conv = taskById(delivery.taskId);
    var time = now();
    delivery.state = 'accepted';
    delivery.acceptedAt = time;
    delivery.acceptedBy = state.identity;
    record.state = 'approved';
    record.decidedBy = state.identity;
    record.decidedAt = time;
    record.outcome = 'Pack 业务验收通过：交付 ' + delivery.id + '（产品 ' + delivery.version + '）';
    record.reason = '交付版本与业务目标一致';
    var report = H.artifactByName('压测报告.md');
    report.version = delivery.reportVersion;
    H.setArtifactState(report, '业务已验收', 'ok');
    // A task cannot finish while a human handoff is still pending: close it with the business decision.
    Object.keys(DECISIONS).map(function (id) { return DECISIONS[id]; }).forEach(function (item) {
      if (item.taskId !== delivery.taskId || item.state !== 'pending') return;
      if (item.kind !== 'handoff') return;
      item.state = 'accepted';
      item.decidedBy = state.identity;
      item.decidedAt = time;
      item.outcome = '业务验收前确认由 林越 接手并完成 ' + (item.targetVersion || '交接工作');
      item.reason = 'Pack 业务验收要求未完成的工作项先收口';
      if (WORKITEMS['dev-043']) {
        WORKITEMS['dev-043'].assigneeId = 'yue';
        WORKITEMS['dev-043'].status = '已完成';
        WORKITEMS['dev-043'].tone = 'ok';
        WORKITEMS['dev-043'].blockedReason = '';
      }
      append(conv, { type: 'event', kind: '交接', time: time, text: '业务验收前收口 dev-043：交接已确认并完成，责任人 林越', meta: '未完成的人工待办不会被业务验收掩盖' });
    });
    if (!conv.inspector.success.some(function (item) { return item.text.indexOf('Pack 业务验收') >= 0; })) {
      conv.inspector.success.push({ text: 'Pack 业务验收通过（交付 ' + delivery.id + '）', done: true });
    } else {
      conv.inspector.success.forEach(function (item) { if (item.text.indexOf('Pack 业务验收') >= 0) item.done = true; });
    }
    conv.status = { text: '已完成', tone: 'ok' };
    conv.inspector.success.forEach(function (item) { item.done = true; });
    append(conv, { type: 'event', kind: '业务验收', time: time, text: 'Pack 业务验收通过：交付 ' + delivery.id + '（产品 ' + delivery.version + '）', meta: '业务验收决定与交付版本、报告版本绑定' });
    append(conv, { type: 'msg', author: 'lan', time: time, provenance: 'flow',
      text: 'Pack 业务验收已通过。交付 ' + delivery.id + ' 归档，任务完成；返工轮次与历史证据保留。'
    });
    PROJECT.delegations.forEach(function (item) { if (item.taskId === delivery.taskId) item.status = '业务已验收'; });
    pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: 'Pack 业务验收', object: '交付 ' + delivery.id + ' / 产品 ' + delivery.version, result: '通过', tone: 'ok' });
    refresh();
    toast('Pack 业务验收通过：交付 ' + delivery.id);
  }

  function rejectDelivery(record, reason) {
    var delivery = DELIVERIES[record.deliveryId];
    if (!delivery) return;
    var conv = taskById(delivery.taskId);
    var time = now();
    var isRepeat = delivery.state === 'rejected';
    delivery.rejections.push({ at: time, by: state.identity, reason: reason });
    delivery.state = 'rejected';
    record.state = 'rejected';
    record.decidedBy = state.identity;
    record.decidedAt = time;
    record.outcome = 'Pack 驳回交付 ' + delivery.id;
    record.reason = reason;
    var roundId = delivery.reworkRoundId;
    if (!roundId) {
      roundId = 'R' + (Object.keys(REWORK_ROUNDS).length + 1);
      delivery.reworkRoundId = roundId;
      REWORK_ROUNDS[roundId] = {
        id: roundId, taskId: delivery.taskId, deliveryId: delivery.id, status: '进行中',
        createdAt: time, createdBy: state.identity, reasons: [reason],
        affectedWorkitems: ['qa-051', 'dev-043'],
        baselineEvidence: ['压测报告 v3（团队已验收）', '变更说明 v3'],
        note: '只重做受影响工作项；已通过且输入未变的证据保留'
      };
      append(conv, { type: 'event', kind: '返工', time: time, text: 'Pack 驳回交付 ' + delivery.id + '：创建返工轮次 ' + roundId + '，只针对受影响工作项', meta: '被拒版本：' + delivery.version + '；保留已通过证据；责任人 周岚 / Probe' });
    } else {
      REWORK_ROUNDS[roundId].reasons.push(reason);
      append(conv, { type: 'event', kind: '返工', time: time, text: 'Pack 再次退回同一交付 ' + delivery.id + '：仅累加原因，返工轮次仍为 ' + roundId, meta: '不重复创建返工轮次；第 ' + delivery.rejections.length + ' 次驳回已记录' });
    }
    var report = H.artifactByName('压测报告.md');
    H.setArtifactState(report, '业务已驳回 · 保留证据', 'fail');
    var qa = WORKITEMS['qa-051'];
    if (qa) { qa.status = '返工中'; qa.tone = 'wait'; qa.blockedReason = 'Pack 业务驳回：' + reason; }
    conv.status = { text: '返工中', tone: 'wait' };
    conv.stageIndex = 1;
    pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: 'Pack 业务验收', object: '交付 ' + delivery.id + ' / 产品 ' + delivery.version, result: '驳回', tone: 'fail' });
    refresh();
    toast('已驳回交付 ' + delivery.id + '：' + (isRepeat ? '同一交付只保留返工轮次 ' + roundId : '创建返工轮次 ' + roundId));
  }

  ACTIONS['e18.rejectAgain'] = function () {
    var delivery = deliveriesOf('task-pay')[0];
    if (!delivery) { toast('还没有可驳回的交付'); return; }
    if (delivery.state !== 'rejected') {
      var record = DECISIONS['pack-accept-' + delivery.id.replace('D', '')];
      if (record) { openRejectModal(record); return; }
    }
    var round = delivery.reworkRoundId ? REWORK_ROUNDS[delivery.reworkRoundId] : null;
    delivery.rejections.push({ at: now(), by: state.identity, reason: '再次退回：口径说明仍缺少可核对证据' });
    if (round) round.reasons.push('再次退回：口径说明仍缺少可核对证据');
    append(taskById('task-pay'), { type: 'event', kind: '返工', time: now(), text: 'Pack 第二次驳回同一交付：只累加原因，不重复建轮次', meta: '返工轮次 ' + (round ? round.id : '—') + ' 保持进行中；受影响工作项 ' + (round ? round.affectedWorkitems.join('、') : '') });
    pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: 'Pack 二次驳回', object: '交付 ' + delivery.id, result: '驳回（同一轮次）', tone: 'fail' });
    refresh();
    toast('同一交付第二次驳回：没有新建返工轮次');
  };

  function openRejectModal(record) {
    var html = field('驳回原因', select('reject-reason', optionList([
      '口径说明缺少可核对证据',
      '压测结果没有绑定被交付版本',
      '业务验收条件未满足',
      '其他（在下方说明）'
    ], '口径说明缺少可核对证据'))) +
      field('补充说明', textarea('reject-note', '', '可补充影响范围或返工要求'));
    openModal('Pack 驳回交付', record.title, html, [
      { label: '取消', kind: 'ghost', id: 'close' },
      { label: '确认驳回', kind: 'primary', id: 'reject', handler: function () {
        var base = modalValue('reject-reason');
        var note = modalValue('reject-note');
        closeModal();
        rejectDelivery(record, base + (note ? '：' + note : ''));
      } }
    ]);
  }

  ACTIONS['e18.rework'] = function () {
    var delivery = deliveriesOf('task-pay')[0];
    var round = delivery && delivery.reworkRoundId ? REWORK_ROUNDS[delivery.reworkRoundId] : null;
    if (!round) { toast('需要先有一次业务驳回生成返工轮次'); return; }
    if (round.status === '已完成') { toast('返工轮次已完成，等待团队重新验收'); return; }
    var time = now();
    round.status = '已完成';
    round.completedAt = time;
    round.outcome = '补充口径与证据，生成 v4；qa-051 重新回归通过';
    var report = H.artifactByName('压测报告.md');
    report.version = 'v4';
    report.versions.push({ version: 'v4', time: time, note: '返工后重新压测，绑定 v4', preview: '# v4 压测报告\nP95 0.79s，P99 1.05s，5xx 0\n环境：预发\n结论：达到团队验收条件，等待团队验收', state: '待团队验收' });
    H.setArtifactState(report, '待团队验收', 'wait');
    var qa = WORKITEMS['qa-051'];
    if (qa) { qa.status = '待验收'; qa.tone = 'wait'; qa.blockedReason = ''; }
    DECISIONS['ap-2'] = {
      id: 'ap-2', taskId: 'task-pay', kind: 'release-approval', title: '返工后团队验收 v4',
      state: 'pending', targetVersion: 'v4', artifactName: '压测报告.md', basis: ['压测报告 v4', '返工轮次 ' + round.id + ' 受影响工作项'],
      waitingFor: ['zhou'], eligible: ['zhou'], affectedWorkitems: ['qa-051'], decisionScope: '团队验收 / 生产发布',
      items: [], decidedBy: null, decidedAt: null, outcome: null, reason: null
    };
    append(taskById('task-pay'), { type: 'event', kind: '返工', time: time, text: '返工轮次 ' + round.id + ' 完成：生成压测报告 v4，提交团队重新验收', meta: '只重做 qa-051 与 dev-043；v3 已通过证据保留，不覆盖' });
    append(taskById('task-pay'), { type: 'msg', author: 'probe', time: time, provenance: 'flow',
      text: '返工完成：口径说明补齐，v4 重新回归 P95 0.79s、5xx 0。请 周岚 重新做团队验收。',
      blocks: [{ type: 'artifacts', title: '产物', meta: 'v4 待团队验收', items: [
        { name: '压测报告.md', version: 'v4', state: '待团队验收', tone: 'wait' }
      ], foot: 'v3 的证据保留；v4 需重新验收，不能被 v3 的通过记录覆盖。' }]
    });
    append(taskById('task-pay'), { type: 'msg', author: 'lan', time: time, provenance: 'flow',
      text: 'v4 团队验收门禁已就绪：审批与返工范围、v4 产物版本绑定。请 周岚 处理。',
      blocks: [{ type: 'decision', id: 'ap-2' }]
    });
    DELIVERIES[delivery.id].state = 'rework-done';
    pushAudit({ time: time, actor: 'Probe', member: 'probe', action: '完成返工并重新提交', object: '返工轮次 ' + round.id + ' / 压测报告 v4', result: '待团队验收', tone: 'wait' });
    refresh();
    toast('返工轮次 ' + round.id + ' 已完成，生成 v4 待团队验收');
  };

  ACTIONS['e18.submitV4'] = function () {
    var ap2 = DECISIONS['ap-2'];
    if (!ap2 || ap2.state !== 'approved') { toast('需要先完成 v4 的团队验收'); return; }
    var existingD2 = Object.keys(DELIVERIES).map(function (id) { return DELIVERIES[id]; }).some(function (item) { return item.taskId === 'task-pay' && item.version === 'v4'; });
    if (existingD2) { toast('v4 交付已提交，等待 Pack 业务验收'); return; }
    var time = now();
    var id = 'D' + (Object.keys(DELIVERIES).length + 1);
    DELIVERIES[id] = {
      id: id, taskId: 'task-pay', version: 'v4', reportVersion: 'v4', testVersion: 'v4',
      state: 'pending', submittedAt: time, submittedBy: state.identity,
      basis: ['团队验收通过（v4）', '压测报告 v4', '返工轮次 R1'],
      rejections: [], reworkRoundId: null
    };
    DECISIONS['pack-accept-' + id.replace('D', '')] = {
      id: 'pack-accept-' + id.replace('D', ''), taskId: 'task-pay', kind: 'pack-acceptance', title: 'Pack 业务验收 · 交付 ' + id,
      state: 'pending', targetVersion: '交付 ' + id + '（产品 v4）', basis: ['压测报告 v4', '返工轮次 R1 结果'],
      waitingFor: ['yue'], eligible: ['yue'], affectedWorkitems: [], decisionScope: 'Pack 业务验收',
      deliveryId: id, items: [], decidedBy: null, decidedAt: null, outcome: null, reason: null
    };
    append(taskById('task-pay'), { type: 'event', kind: '交付', time: time, text: '返工后重新提交 Pack 业务验收：交付 ' + id + '（产品 v4）', meta: '与被退交付 D1 的关系保留：同一任务、新版本、受影响工作项已返工' });
    append(taskById('task-pay'), { type: 'msg', author: 'lan', time: time, provenance: 'flow',
      text: 'v4 团队验收通过，已重新提交 Pack 业务验收（交付 ' + id + '）。',
      blocks: [{ type: 'decision', id: 'pack-accept-' + id.replace('D', '') }]
    });
    pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '重新提交 Pack 业务验收', object: '交付 ' + id + ' / 产品 v4', result: '待业务验收', tone: 'wait' });
    refresh();
    toast('已提交 v4 交付 ' + id);
  };

  function resolveFlowDecision(record, decision) {
    if (!record) return;
    if (record.kind === 'pack-acceptance') {
      if (record.state !== 'pending') { toast('该交付已处理：' + (record.outcome || '')); return; }
      if (decision === 'approve') acceptDelivery(record);
      else openRejectModal(record);
      return;
    }
    if (record.kind === 'verification') {
      if (record.state !== 'pending') { toast('验证记录已完成，结果可在版本链查看'); return; }
      if (record.id === 'ver-1') { openVerificationModal(record); return; }
      toast('验证记录已经完成，结果可在版本链查看');
      return;
    }
    if (record.kind === 'adjudication') {
      openAdjudicationModal(record);
      return;
    }
    if (record.kind === 'late-result') {
      openLateResultDecision(record, decision);
      return;
    }
    if (record.kind === 'merge') {
      toast('合并确认由合并工作项处理');
      return;
    }
    toast('该决定由对应流程处理');
  }

  /* ---------- route A render ---------- */

  function renderRouteAChain(conv) {
    var a = routeAStatus();
    var ap2 = DECISIONS['ap-2'];
    var delivery = deliveriesOf('task-pay')[0];
    var delivery2 = deliveriesOf('task-pay').filter(function (item) { return item.version === 'v4'; })[0];
    var round = delivery && delivery.reworkRoundId ? REWORK_ROUNDS[delivery.reworkRoundId] : null;
    var report = H.artifactByName('压测报告.md');

    var matrix =
      '<div class="detail-list">' +
        '<div class="detail-row"><span>团队配置快照</span><b>' + esc(conv.config.team) + '</b><span class="hint">任务启动时固定</span></div>' +
        '<div class="detail-row"><span>编排配置快照</span><b>' + esc(conv.config.orchestration) + '</b><span class="hint">阶段与门禁</span></div>' +
        '<div class="detail-row"><span>被测产物版本</span><b>' + esc(report.version) + '</b><span class="hint">报告 v2 只证明 v2</span></div>' +
        '<div class="detail-row"><span>团队验收</span><b>' + esc(DECISIONS['ap-1'].state === 'pending' ? '待处理' : (DECISIONS['ap-1'].state === 'rejected' ? '已驳回' : '已通过')) + '</b><span class="hint">周岚</span></div>' +
        '<div class="detail-row"><span>业务交付</span><b>' + esc(delivery ? delivery.id + ' / ' + delivery.version : '未提交') + '</b><span class="hint">' + esc(delivery ? deliveryStateLabel(delivery) : '') + '</span></div>' +
        '<div class="detail-row"><span>返工轮次</span><b>' + esc(round ? round.id + ' / ' + round.status : '未发生') + '</b><span class="hint">重复驳回不新建轮次</span></div>' +
        '<div class="detail-row"><span>最新报告版本</span><b>' + esc(report.version) + '</b><span class="hint">' + esc(report.state) + '</span></div>' +
      '</div>';

    var steps = [];
    steps.push(chainItem('1', 'v2 测试与 v3 提交', a.lateV2
      ? 'v2 迟到报告已归入 v2，仅证明 v2；v3 已另起验证。'
      : 'v2 测试期间开发提交了 v3。先模拟 v2 报告迟到，观察它归入 v2。',
      a.lateV2 ? '' : actionBtn('模拟 v2 迟到报告', 'e18.lateV2'), a.lateV2 ? 'is-done' : ''));
    steps.push(chainItem('2', '订阅 + @Probe 双触发验证 v3', a.dual
      ? '验证记录 V3-1：触发来源 2 个（订阅 dev-042 完成 + 会话 @Probe），只运行 1 次。'
      : '两个来源要求同一输入版本与验收目的，应合并为一条验证记录。',
      a.dual ? '' : actionBtn('模拟双触发并运行一次', 'e18.dualTrigger'), a.dual ? 'is-done' : ''));
    steps.push(chainItem('3', '团队验收（真人批准发布）', a.approval
      ? '已由 周岚 处理：' + esc(DECISIONS['ap-1'].outcome || '')
      : '审批卡等待 周岚。切到 周岚 身份后批准；批准后《压测报告 v3》统一显示「团队已验收」。',
      a.approval ? '' : actionBtn('切换为周岚并定位审批', 'identity.zhou'), a.approval ? 'is-done' : ''));
    steps.push(chainItem('4', '提交 Pack 业务验收 / 两次驳回只建一轮返工',
      !a.delivery ? '团队验收通过后可提交交付 D1（产品 v3 / 报告 v3）。'
        : (delivery.state === 'accepted' ? '交付 ' + delivery.id + ' 已通过业务验收。' :
          '交付 ' + delivery.id + '：' + deliveryStateLabel(delivery) + '；驳回 ' + delivery.rejections.length + ' 次' + (round ? '，返工轮次 ' + round.id : '')),
      !a.delivery && a.approval ? actionBtn('提交 Pack 业务验收 D1', 'e18.submitDelivery')
        : (delivery && delivery.state === 'pending' ? actionBtn('打开 Pack 处理交付', 'pack.open')
          : (delivery && delivery.state === 'rejected' ? actionBtn('再次驳回同一交付', 'e18.rejectAgain') : '')),
      a.accepted ? 'is-done' : (a.delivery ? 'is-blocked' : '')));
    steps.push(chainItem('5', '返工与重新交付', delivery && delivery.state === 'rejected'
      ? (round && round.status !== '已完成'
        ? '返工轮次 ' + round.id + ' 进行中：原因 ' + round.reasons.join('；') + '。责任人 周岚 / Probe；受影响 ' + round.affectedWorkitems.join('、') + '；保留证据：' + round.baselineEvidence.join('、') + '。'
        : (ap2 && ap2.state !== 'approved' ? 'v4 已生成，等待 周岚 团队验收。' : 'v4 团队验收已通过，可提交交付 D2。'))
      : (a.accepted ? '无需返工。' : '业务驳回后才进入返工。'),
      delivery && delivery.state === 'rejected' && round && round.status !== '已完成' ? actionBtn('完成返工并生成 v4', 'e18.rework')
        : (ap2 && ap2.state !== 'approved' ? actionBtn('切换为周岚批准 v4', 'identity.zhou')
          : (ap2 && ap2.state === 'approved' && !delivery2 ? actionBtn('提交交付 D2（v4）', 'e18.submitV4') : '')),
      a.accepted ? 'is-done' : ''));
    if (delivery2 && delivery2.state === 'pending') {
      steps.push(chainItem('6', '业务验收 v4', '交付 ' + delivery2.id + ' 等待 Pack 业务验收。', actionBtn('打开 Pack 验收', 'pack.open'), 'is-blocked'));
    }

    var decisionList = Object.keys(DECISIONS).map(function (id) { return DECISIONS[id]; })
      .filter(function (record) { return record.taskId === 'task-pay' && record.kind !== 'verification'; })
      .map(function (record) {
        var ok = ['approved', 'granted', 'accepted', 'passed'].indexOf(record.state) >= 0;
        return '<div class="detail-row"><span>' + esc(record.id) + ' · ' + esc(record.title) + '</span>' +
          '<span class="hint">' + esc(record.targetVersion || '') + '</span>' +
          '<span class="tag ' + (record.state === 'pending' ? 'tag-wait' : ok ? 'tag-ok' : 'tag-fail') + '">' +
          esc(record.state === 'pending' ? '待处理' : ok ? '通过' : '驳回') + '</span></div>';
      }).join('');

    return '<div class="stack">' +
      '<div class="record-note">' + icon('i-info') + '<span>版本链区分团队配置、编排配置、被验证的产物版本与提交给业务的交付版本；每次决定绑定具体版本与依据。</span></div>' +
      matrix + '<div class="chain">' + steps.join('') + '</div>' +
      '<div class="detail-block"><span class="detail-label">决定记录</span><div class="detail-list">' + (decisionList || '<p class="hint">暂无决定记录。</p>') + '</div></div>' +
    '</div>';
  }

  addInjector(function (view) {
    if (view !== 'chat') return;
    var conv = activeConv();
    if (!conv || conv.id !== 'task-pay') return;
    var slot = $('#flow-acceptance-chain');
    if (slot) slot.innerHTML = renderRouteAChain(conv);
  });

  ACTIONS['identity.zhou'] = function () {
    switchIdentity('zhou');
    C.setView('chat');
    C.selectConversation('task-pay');
    setTimeout(function () {
      if (DECISIONS['ap-2'] && DECISIONS['ap-2'].state === 'pending') locateDecision('ap-2');
      else locateDecision('ap-1');
    }, 200);
  };

  function locateDecision(id) {
    var node = document.getElementById(id);
    if (node) {
      node.scrollIntoView({ block: 'center', behavior: 'smooth' });
      node.classList.add('is-located');
      setTimeout(function () { node.classList.remove('is-located'); }, 1600);
      return;
    }
    toast('该待办已处理完成，可在版本链查看结果');
  }

  // Team module: invitation, version enable
  ACTIONS['team.invite'] = openInviteModal;
  ACTIONS['team.enableVersion'] = function (version) {
    if (!version) return;
    TEAM.version = version;
    TEAM.versions.forEach(function (item) {
      item.state = item.v === version ? '已启用' : item.state === '已启用' ? '已归档' : item.state;
    });
    pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '启用团队配置版本', object: TEAM.name + ' ' + version, result: '成功', tone: 'ok' });
    refresh();
    toast('团队配置 ' + version + ' 已启用：新任务使用该版本，已有任务保持快照');
  };

  function openInviteModal() {
    var current = TEAM.memberIds.slice();
    var rows = INVITE_POOL.map(function (item) {
      var inTeam = current.indexOf(item.id) >= 0;
      var disabled = !item.authorized;
      return '<label class="detail-row" style="cursor:' + (disabled ? 'default' : 'pointer') + '">' +
        '<input type="checkbox" data-invite="' + esc(item.id) + '"' + (inTeam ? ' checked' : '') + (disabled ? ' disabled' : '') + '>' +
        '<span><b>' + memberName(item.id) + '</b><br><span class="hint">' + esc(item.note) + '</span></span>' +
        (disabled ? '<span class="tag tag-fail">不可选</span>' : '<span class="tag ' + (inTeam ? 'tag-ok' : '') + '">' + (inTeam ? '已在团队' : '可邀请') + '</span>') +
      '</label>';
    }).join('');
    var html =
      field('目标（用于建议临时成员）', input('invite-goal', '', '例如：排查订单超时并补测试证据')) +
      '<div class="drawer-actions"><button class="btn-ghost" type="button" data-modal-act="suggest">按目标建议成员</button>' +
        '<span class="hint">只从已授权的 Agent 与真人中选择；不会自动创建 Agent。</span></div>' +
      '<div class="detail-block"><span class="detail-label">候选成员</span><div class="detail-list">' + rows + '</div></div>' +
      '<p class="hint">人工确认后生效，并写入审计。移除成员不影响历史记录，但会停止新任务分配与后续授权。</p>';
    openModal('邀请成员 / 临时组队', 'V1 只能选择 Hub 已有的已授权成员，人工确认后生效', html, [
      { label: '取消', kind: 'ghost', id: 'close' },
      { label: '确认成员变更', kind: 'primary', id: 'apply', handler: function () {
        var next = [];
        INVITE_POOL.forEach(function (item) {
          var box = document.querySelector('[data-invite="' + item.id + '"]');
          if (box && box.checked && item.authorized) next.push(item.id);
        });
        if (next.indexOf('lan') < 0) next.unshift('lan');
        if (next.indexOf('yue') < 0) next.unshift('yue');
        if (next.indexOf('zhou') < 0) next.push('zhou');
        var added = next.filter(function (id) { return TEAM.memberIds.indexOf(id) < 0; });
        var removed = TEAM.memberIds.filter(function (id) { return next.indexOf(id) < 0; });
        TEAM.memberIds = next;
        TEAM.draftMembers = next.slice();
        pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '调整团队成员', object: '新增 ' + (added.map(memberName).join('、') || '无') + '；移除 ' + (removed.map(memberName).join('、') || '无'), result: '人工确认', tone: 'ok' });
        closeModal();
        refresh();
        toast('团队成员人工确认：新增 ' + (added.length || 0) + ' 位，移除 ' + (removed.length || 0) + ' 位');
      } }
    ]);
    dialogHandlers.suggest = function () {
      var goal = modalValue('invite-goal');
      var suggested = ['lan', 'kite'];
      if (/测试|验收|回归|证据/.test(goal)) suggested.push('probe');
      if (/数据|退货|归因|口径/.test(goal)) suggested.push('atlas');
      if (/文档|报告|说明/.test(goal)) suggested.push('ink');
      if (/安全|发布|权限/.test(goal)) suggested.push('sec');
      if (/产品|需求/.test(goal)) suggested.push('pm');
      INVITE_POOL.forEach(function (item) {
        var box = document.querySelector('[data-invite="' + item.id + '"]');
        if (box && !box.disabled) box.checked = suggested.indexOf(item.id) >= 0;
      });
      toast('已按目标建议成员：' + suggested.map(memberName).join('、') + '，请人工增删后确认');
    };
  }

  ACTIONS['team.edit'] = function () {
    openModal('编辑团队', '团队配置版本与项目授权分开管理', field('团队名称', input('team-name', TEAM.name)) +
      field('团队目标', textarea('team-goal', '让交易链路的开发、测试和验收在同一处闭环。')) +
      '<p class="hint">保存会生成新的配置草稿，需在项目内启用后才用于新任务。</p>',
      [{ label: '取消', kind: 'ghost', id: 'close' }, { label: '保存草稿', kind: 'primary', id: 'save', handler: function () {
        TEAM.name = modalValue('team-name') || TEAM.name;
        pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '编辑团队配置', object: TEAM.name + ' 草稿', result: '保存', tone: 'ok' });
        closeModal();
        refresh();
        toast('团队配置草稿已保存；项目内启用后用于新任务');
      } }]);
  };

  addInjector(function (view) {
    if (view !== 'team') return;
    var slot = $('#flow-team-extra');
    if (!slot) return;
    var delegations = PROJECT.delegations.slice().reverse().slice(0, 4);
    slot.innerHTML = '<div class="grid-2">' +
      '<div class="card"><div class="card-head">' + icon('i-package') + '<span class="card-title">Pack 委托记录</span><span class="card-meta">' + PROJECT.delegations.length + ' 条</span></div>' +
        '<div class="card-body">' + (delegations.length ? delegations.map(function (item) {
          var task = taskById(item.taskId);
          return '<div class="detail-row"><span>' + esc(task ? task.title : item.title) + '</span><span class="hint">' + esc(item.teamVersion) + ' / ' + esc(item.orchestrationVersion) + '</span>' +
            '<span class="tag ' + (item.status === '业务已验收' ? 'tag-ok' : 'tag-run') + '">' + esc(item.status) + '</span>' +
            actionBtn('打开', 'taskref.open', item.taskId) + '</div>';
        }).join('') : '<p class="hint">还没有 Pack 委托。</p>') + '</div></div>' +
      '<div class="card"><div class="card-head">' + icon('i-users') + '<span class="card-title">临时组队与成员确认</span><span class="card-meta">人工确认</span></div>' +
        '<div class="card-body"><p class="hint">按目标生成建议成员后，由人增删并确认；确认结果写审计。V1 不允许自动创建 Agent。</p>' +
          '<div class="drawer-actions"><button class="btn-ghost" type="button" data-flow-action="team.invite">打开组队选择器</button>' +
          '<button class="btn-ghost" type="button" data-flow-action="project.enable">项目内启用版本</button></div></div></div>' +
    '</div>';
  });


  /* ==========================================================
     Feature: E16 discussion handoff, quote vs mention, E20 adjudication
     ========================================================== */

  function findMessageIndex(conv, id) {
    return conv.messages.findIndex(function (item) { return item.id === id; });
  }

  function revealSourceMessage(conv, index) {
    window.setTimeout(function () {
      var source = conv.messages[index];
      var node = source && source.id ? document.getElementById(source.id) : null;
      if (!node) return;
      node.scrollIntoView({ block: 'center', behavior: 'smooth' });
      node.classList.add('is-located');
      window.setTimeout(function () { node.classList.remove('is-located'); }, 2000);
    }, 260);
  }

  function messagePreview(conv, index) {
    var item = conv.messages[index];
    if (!item || item.type !== 'msg') return '';
    return (item.author === 'me' ? '我' : memberName(item.author)) + '：' + item.text.slice(0, 40);
  }

  ACTIONS['taskref.open'] = function (taskId) {
    var conv = taskById(taskId);
    closeDrawer();
    if (!conv) { toast('该任务已归档或不存在'); return; }
    if (state.identity === 'observer' && conv.restricted) {
      toast('当前身份没有该任务的访问权限');
      return;
    }
    C.setView('chat');
    C.selectConversation(taskId);
    setTimeout(function () { C.helpers.refreshWorld(); }, 10);
  };

  ACTIONS['task.source'] = function () {
    var conv = activeConv();
    if (!conv) return;
    if (conv.source && conv.source.type === 'pack') { openPack(); return; }
    if (!conv.source || !conv.source.messageId) { toast('这个任务没有关联的来源消息'); return; }
    var discussion = taskById(conv.source.discussionId || 'discussion');
    if (!discussion) { toast('来源讨论不存在'); return; }
    C.setView('chat');
    C.selectConversation(discussion.id);
    setTimeout(function () {
      var node = document.getElementById(conv.source.messageId);
      if (node) {
        node.scrollIntoView({ block: 'center', behavior: 'smooth' });
        node.classList.add('is-located');
        setTimeout(function () { node.classList.remove('is-located'); }, 1800);
      } else {
        toast('来源消息已不在当前会话');
      }
    }, 200);
  };

  ACTIONS['task.fromMessage'] = function (target) {
    openTaskFromMessage(null, target === '关联已有任务' ? 'link' : 'new');
  };

  function openTaskFromMessage(messageIndex, defaultTab) {
    var conv = activeConv();
    if (!conv || conv.kind !== 'discussion') {
      toast('请在公共讨论中选择一条消息交办');
      return;
    }
    var index = (messageIndex == null || messageIndex < 0) ? findMessageIndex(conv, 'msg-8821') : messageIndex;
    if (index < 0) index = conv.messages.length - 1;
    var source = conv.messages[index];
    if (!source || source.type !== 'msg') { toast('这条内容不能作为交办来源'); return; }
    var nearby = conv.messages.map(function (item, i) {
      if (i < Math.max(0, index - 1) || i > Math.min(conv.messages.length - 1, index + 1)) return null;
      if (item.type !== 'msg') return null;
      return { index: i, label: messagePreview(conv, i) };
    }).filter(Boolean);
    var attachments = ['压测报告.md v3', '变更说明.md v3', '索引迁移_20261207.sql v3'];
    var taskOptions = C.conversations.filter(function (item) { return item.kind === 'task'; }).map(function (item) {
      return { id: item.id, label: item.title + '（' + item.status.text + '）' };
    });
    var html =
      '<div class="detail-block"><span class="detail-label">来源消息</span>' +
        '<div class="source-quote">' + esc(messagePreview(conv, index)) + '</div></div>' +
      '<div class="detail-block"><span class="detail-label">① 新建任务</span>' +
        field('任务目标', input('tm-goal', '', '例如：查华东退货原因并给出可核对证据')) +
        '<div class="field-row">' +
          '<div class="field"><label>业务负责人</label><select id="tm-owner">' + memberOptions(['yue', 'zhou'], 'yue') + '</select></div>' +
          '<div class="field"><label>验收人</label><select id="tm-verifier">' + memberOptions(['zhou', 'yue'], 'zhou') + '</select></div>' +
        '</div>' +
        field('带入消息', '<div class="detail-list">' + nearby.map(function (item) {
          return '<label class="detail-row"><input type="checkbox" data-material-msg="' + item.index + '"' + (item.index === index ? ' checked' : '') + '><span>' + esc(item.label) + '</span></label>';
        }).join('') + '</div>') +
        field('带入附件版本', '<div class="detail-list">' + attachments.map(function (name, i) {
          return '<label class="detail-row"><input type="checkbox" data-material-art="' + i + '"><span>' + esc(name) + '</span></label>';
        }).join('') + '</div>') +
        '<p class="hint">资料会按目标任务受众重新校验，只带入选中的引用；两项新任务各自保存目标、材料、负责人和验收人。</p>' +
      '</div>' +
      '<div class="detail-block"><span class="detail-label">② 关联已有任务</span>' +
        field('搜索任务', input('tm-search', '', '输入任务标题关键词')) +
        field('选择任务', select('tm-link', optionList(taskOptions, taskOptions[0] ? taskOptions[0].id : '', 'id', 'label'))) +
        field('关联说明', input('tm-relation', '来自本消息的补充背景')) +
        '<p class="hint">必须具备目标任务的访问与关联权限；原消息下的任务卡按查看人权限展示。</p>' +
      '</div>';
    openModal('从消息交办工作', '同一来源可新建多个任务，也可关联已有任务', html, [
      { label: '取消', kind: 'ghost', id: 'close' },
      { label: '创建新任务', kind: 'primary', id: 'create', handler: createFromSource },
      { label: '关联已有任务', kind: 'ghost', id: 'link', handler: linkExistingTask }
    ], { focus: defaultTab === 'link' ? 'tm-link' : 'tm-goal' });

    function createFromSource() {
      var goal = modalValue('tm-goal');
      if (!goal) { toast('先写一句任务目标'); return; }
      var materials = [];
      nearby.forEach(function (item) {
        var box = document.querySelector('[data-material-msg="' + item.index + '"]');
        if (box && box.checked) materials.push({ type: 'message', label: item.label, messageId: conv.messages[item.index].id || conv.id + ':' + item.index });
      });
      var arts = [];
      attachments.forEach(function (name, i) {
        var box = document.querySelector('[data-material-art="' + i + '"]');
        if (box && box.checked) arts.push({ type: 'artifact', label: name });
      });
      materials = materials.concat(arts);
      var owner = modalValue('tm-owner');
      var verifier = modalValue('tm-verifier');
      var task = createDiscussionTask({ goal: goal, ownerId: owner, verifierId: verifier, materials: materials, sourceIndex: index, restricted: arts.length > 0 });
      closeModal();
      refresh();
      if (state.view === 'chat') C.helpers.renderThread();
      revealSourceMessage(conv, index);
      toast('已从同一条消息新建任务，原消息下已生成任务卡');
    }

    function linkExistingTask() {
      var taskId = modalValue('tm-link');
      var relation = modalValue('tm-relation') || '关联';
      if (!taskId) { toast('没有可关联的任务'); return; }
      if (state.identity === 'observer') { toast('观察者没有关联任务的权限'); return; }
      var task = taskById(taskId);
      if (!task) { toast('目标任务不存在'); return; }
      var refs = source.taskRefs || (source.taskRefs = []);
      if (refs.some(function (ref) { return ref.taskId === taskId; })) { toast('这条消息已经关联过该任务'); closeModal(); return; }
      refs.push({ taskId: taskId, relation: relation, restricted: false });
      if (!task.sourceRefs) task.sourceRefs = [];
      task.sourceRefs.push({ discussionId: conv.id, messageId: source.id || conv.id + ':' + index, relation: relation });
      pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '关联已有任务', object: task.title + ' / 来源 ' + (source.id || 'msg'), result: '成功', tone: 'ok' });
      closeModal();
      refresh();
      if (state.view === 'chat') C.helpers.renderThread();
      revealSourceMessage(conv, index);
      toast('已关联任务「' + task.title + '」，原消息下可回访');
    }
  }

  function createDiscussionTask(opts) {
    var conv = taskById('discussion');
    var time = now();
    var id = 'task-msg-' + Date.now();
    var sourceStages = (C.orchestration.enabledStages || []).map(function (stage, index) {
      return Object.assign({}, stage, { code: 'M' + (index + 1), note: stage.exit });
    });
    var lightweight = !sourceStages.length;
    var task = {
      id: id, kind: 'task',
      title: opts.goal.length > 18 ? opts.goal.slice(0, 18) + '…' : opts.goal,
      avatarText: '办', status: { text: lightweight ? '轻量协作' : '未开始', tone: 'run' },
      preview: '阿蓝：任务已从讨论交办，目标与材料已固定。', time: time, unread: 0, policy: 'leader',
      stageIndex: 0, paused: false, cancelled: false, stages: sourceStages,
      config: { team: TEAM.version, orchestration: C.orchestration.enabledVersion },
      ownerId: opts.ownerId, verifierId: opts.verifierId,
      source: { type: 'discussion', discussionId: 'discussion', messageId: (conv.messages[opts.sourceIndex] && conv.messages[opts.sourceIndex].id) || 'msg-8821' },
      materials: opts.materials, restricted: !!opts.restricted,
      due: '12-12 18:00', priority: 'P2',
      meta: [],
      members: [
        { id: 'lan', stateText: '确认中', tone: 'work', doing: '确认交办目标与材料', wake: '未 @ 时由 Leader 响应' },
        { id: opts.ownerId, stateText: '负责', tone: 'idle', doing: '关注进度', wake: '人工' },
        { id: opts.verifierId, stateText: '待验收', tone: 'idle', doing: '等待产物提交', wake: '被验收请求唤醒' }
      ],
      messages: [
        { type: 'day', text: '今天 12月8日' },
        { type: 'event', kind: '创建', time: time, text: '任务从公共讨论交办，引用 ' + opts.materials.length + ' 项材料，权限按任务重新校验', meta: '来源 ' + ((conv.messages[opts.sourceIndex] && conv.messages[opts.sourceIndex].id) || 'msg-8821') },
        { type: 'msg', author: 'lan', time: time, provenance: 'flow',
          text: '任务已建立。目标与带入材料已固定；我只使用本次授权范围内的事实，不引用讨论里的其他材料。' }
      ],
      inspector: {
        goal: opts.goal,
        success: [
          { text: '目标达成且证据可核对', done: false },
          { text: memberName(opts.verifierId) + ' 验收通过', done: false }
        ],
        stageNotes: sourceStages.map(function (stage) { return stage.exit; }),
        workitems: [], artifacts: [], events: [
          { time: time, text: '从讨论消息创建任务', src: '来源 ' + ((conv.messages[opts.sourceIndex] && conv.messages[opts.sourceIndex].id) || 'msg-8821') },
          { time: time, text: '带入材料 ' + opts.materials.length + ' 项', src: '权限按任务重新校验' }
        ],
        subscriptions: [{ text: '阿蓝 监听验收条件确认事件，确认后拆解工作项。' }],
        runtime: [['并发', '0 / 5'], ['活跃执行', '1'], ['等待成员', '0'], ['本轮消耗', '0.1k tokens']]
      }
    };
    C.conversations.unshift(task);
    var source = conv.messages[opts.sourceIndex];
    if (source) {
      if (!source.taskRefs) source.taskRefs = [];
      source.taskRefs.push({ taskId: id, relation: '新建', restricted: !!opts.restricted });
    }
    pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '从消息创建任务', object: task.title + ' / 材料 ' + opts.materials.length + ' 项', result: '成功', tone: 'ok' });
    return task;
  }

  /* ---------- quote vs active mention demo ---------- */

  function setDiscussionQuote(body, index) {
    var conv = taskById('discussion');
    var messageIndex = index == null ? findMessageIndex(conv, 'msg-verify-quote') : index;
    if (messageIndex < 0) { toast('没有找到可引用的旧消息'); return; }
    H.setQuote(messageIndex);
    var input = $('#input');
    input.value = body || '';
    input.style.height = 'auto';
    $('#send').disabled = !input.value.trim() && !state.quote;
    input.focus();
    H.renderQuoteBar();
    input.dispatchEvent(new Event('input', { bubbles: true }));
    toast(body ? '已载入「引用 + 正文主动 @」场景，按 Enter 发送' : '已载入「仅引用含 @ 的旧消息」场景，按 Enter 发送');
  }

  ACTIONS['quote.demo'] = function () {
    openModal('引用与主动 @ 的区别', '引用内容不触发唤醒；只有本次正文中的主动 @ 才唤醒成员',
      '<div class="detail-list">' +
        '<div class="detail-row"><span><b>仅引用旧消息</b><br><span class="hint">旧消息里有 @Probe，但引用不算本次主动提及。</span></span>' +
          '<button class="btn-ghost" type="button" data-modal-act="q-only">载入场景</button></div>' +
        '<div class="detail-row"><span><b>引用 + 正文再次 @Probe</b><br><span class="hint">正文里的主动 @ 才会唤醒，发送前预览应显示 Probe。</span></span>' +
          '<button class="btn-ghost" type="button" data-modal-act="q-body">载入场景</button></div>' +
        '<div class="detail-row"><span><b>普通消息（不引用）</b><br><span class="hint">正文没有 @ 时，静默策略下 Agent 不插话。</span></span>' +
          '<button class="btn-ghost" type="button" data-modal-act="q-normal">载入场景</button></div>' +
      '</div>' +
      '<div class="record-note">' + icon('i-info') + '<span>发送前唤醒预览、发送回执和实际响应成员三者必须一致。</span></div>',
      [{ label: '关闭', kind: 'ghost', id: 'close' }]);
    dialogHandlers['q-only'] = function () { closeModal(); closeDrawer(); C.setView('chat'); C.selectConversation('discussion'); setTimeout(function () { setDiscussionQuote('', null); }, 120); };
    dialogHandlers['q-body'] = function () { closeModal(); closeDrawer(); C.setView('chat'); C.selectConversation('discussion'); setTimeout(function () { setDiscussionQuote('@Probe 请再核一遍这一版的验收标准。', null); }, 120); };
    dialogHandlers['q-normal'] = function () { closeModal(); closeDrawer(); C.setView('chat'); C.selectConversation('discussion'); setTimeout(function () { setDiscussionQuote('验收标准先按值班手册这一版执行。', null); }, 120); };
  };

  /* ---------- E20: opposing analyses, targeted verification, adjudication ---------- */

  function routeB() {
    var conv = taskById('task-return');
    if (!conv.flowB) conv.flowB = { created: 0, revoked: false, late: false, opinions: false };
    return conv.flowB;
  }

  ACTIONS['e20.opinions'] = function () {
    var conv = taskById('task-return');
    var flow = routeB();
    if (flow.opinions) { toast('两种归因意见已给出'); return; }
    flow.opinions = true;
    var time = now();
    append(conv, { type: 'msg', author: 'atlas', time: time, provenance: 'delegate',
      text: '我的结论：退货率上升主要由「11 月促销退货政策」造成。按 11 月 1 日至 30 日的退货流水，政策生效后退货占比从 21% 升到 34%，与增幅时间点吻合。',
      blocks: [{ type: 'evidence', title: '证据 A · 促销退货政策', meta: 'Atlas / 数据快照 v1', items: [
        { label: '退货占比变化', text: '政策生效前 21%，生效后 34%', source: '售后工单-华东 聚合', version: '数据快照 v1' },
        { label: '时间相关性', text: '退货增幅出现在政策上线 24 小时内', source: '工单事件时序', version: '快照 v1' }
      ] }]
    });
    append(conv, { type: 'msg', author: 'ink', time: time, provenance: 'delegate',
      text: '我的结论不同：主因是「华东物流延迟」而非促销政策。抽样 500 条工单，物流延迟相关的「未按时送达」占 38%，政策相关退货只占 19%；两者存在共同增长但归因方向相反。',
      blocks: [{ type: 'evidence', title: '证据 B · 物流延迟', meta: 'Ink / 工单样本 v2', items: [
        { label: '工单原因分布', text: '物流延迟 38%，政策退货 19%', source: '工单样本 v2', version: '样本 v2' },
        { label: '争议点', text: '两种解释都解释得通，需要能区分二者的验证', source: '交叉复核', version: '口径待定' }
      ] }]
    });
    DECISIONS['ver-1'] = {
      id: 'ver-1', taskId: 'task-return', kind: 'verification', title: '定向验证：退货率主因',
      state: 'pending', targetVersion: '数据快照 v1 / 工单样本 v2',
      basis: ['争议：促销政策 vs 物流延迟', '拟执行者：Probe', '停止条件：能区分两种解释，或证据不足以区分'],
      waitingFor: ['zhou'], eligible: ['zhou'], affectedWorkitems: ['ana-02', 'rep-03'],
      decisionScope: '定向验证', items: [], decidedBy: null, decidedAt: null, outcome: null, reason: null
    };
    append(conv, { type: 'msg', author: 'lan', time: time, provenance: 'flow',
      text: '两位分析成员给出相反解释。按规则先记录争议与各自证据，再指定一项能区分两种解释的验证；如果仍无法区分，交给业务负责人裁决。',
      blocks: [{ type: 'decision', id: 'ver-1' }]
    });
    pushAudit({ time: time, actor: '阿蓝', member: 'lan', action: '记录归因争议', object: '促销政策 vs 物流延迟', result: '待定向验证', tone: 'wait' });
    refresh();
    toast('已记录两种相反解释及各自证据，等待发起定向验证');
  };

  function openVerificationModal(record) {
    var html =
      field('执行验证的成员', select('ver-executor', memberOptions(['probe', 'atlas', 'ink'], 'probe'))) +
      field('验证方式', select('ver-method', optionList([
        '按时间窗口拆分：政策上线前后同一批商户',
        '按地区拆分：物流延迟高发区 vs 低发区',
        '交叉抽样：同一口径下重跑两种归因'
      ], '按时间窗口拆分：政策上线前后同一批商户'))) +
      field('停止条件', input('ver-stop', '当两种解释对同一批数据的预测出现可区分差异时停止；否则标记「证据不足」'));
    openModal('发起定向验证', record.title, html, [
      { label: '取消', kind: 'ghost', id: 'close' },
      { label: '开始验证', kind: 'primary', id: 'start', handler: function () {
        var executor = modalValue('ver-executor');
        var method = modalValue('ver-method');
        var stop = modalValue('ver-stop');
        var conv = taskById('task-return');
        record.state = 'passed';
        record.decidedBy = state.identity;
        record.decidedAt = now();
        record.outcome = '验证完成：两种解释仍无法区分';
        record.reason = method + '；停止条件：' + stop;
        record.basis = ['执行者 ' + memberName(executor), '方式：' + method, '停止条件：' + stop];
        var time = now();
        append(conv, { type: 'msg', author: 'probe', time: time, provenance: 'delegate',
          text: '按「' + method + '」重新核对：两种解释在拆分后仍各自解释得通，无法用现有数据区分。缺失证据是政策前后同地区对照组；建议交给业务负责人裁决。',
          blocks: [{ type: 'evidence', title: '定向验证结果', meta: 'Probe / 仍存在分歧', items: [
            { label: '结果', text: '两种解释无法被同一批数据区分', source: method, version: '验证记录 ver-1' },
            { label: '缺失证据', text: '政策前后同地区对照样本', source: '数据范围限制', version: '证据不足' }
          ] }]
        });
        DECISIONS['adj-1'] = {
          id: 'adj-1', taskId: 'task-return', kind: 'adjudication', title: '负责人裁决：退货率主因',
          state: 'pending', targetVersion: '数据快照 v1 / 工单样本 v2',
          basis: ['选项 A：促销政策', '选项 B：物流延迟', '影响：返工方向与报告结论', '缺失证据：同地区对照组'],
          waitingFor: ['yue'], eligible: ['yue'], affectedWorkitems: ['ana-02', 'rep-03'],
          decisionScope: '争议裁决', items: [], decidedBy: null, decidedAt: null, outcome: null, reason: null
        };
        append(conv, { type: 'msg', author: 'lan', time: time, provenance: 'flow',
          text: '验证后仍有分歧。按规则把选项、业务影响和缺失证据交给业务负责人 林越 裁决；裁决依据会写入 Decision。',
          blocks: [{ type: 'decision', id: 'adj-1' }]
        });
        closeModal();
        pushAudit({ time: time, actor: 'Probe', member: 'probe', action: '完成定向验证', object: '退货率主因 / 仍分歧', result: '转负责人裁决', tone: 'wait' });
        refresh();
        toast('定向验证完成但仍分歧，已生成裁决待办');
      } }
    ]);
  }

  function openAdjudicationModal(record) {
    var html =
      field('裁决结论', select('adj-choice', optionList([
        '选项 A：促销政策是主因，物流延迟是次要放大因素',
        '选项 B：物流延迟是主因，促销政策是次要因素',
        '两者都成立，报告拆成两条并列结论并注明样本限制'
      ], '选项 A：促销政策是主因，物流延迟是次要放大因素'))) +
      field('业务影响', textarea('adj-impact', '影响返工方向：若为物流延迟，需改查履约链路，报告口径也要随之调整。')) +
      field('缺失证据（记录限制）', input('adj-gap', '缺少政策前后同地区对照样本')) +
      field('裁决理由', textarea('adj-reason', '业务目标是先止损，促销政策可在本周内回滚验证；物流链路改造周期更长。'));
    openModal('业务负责人裁决', record.title, html, [
      { label: '取消', kind: 'ghost', id: 'close' },
      { label: '提交裁决', kind: 'primary', id: 'go', handler: function () {
        var choice = modalValue('adj-choice');
        var impact = modalValue('adj-impact');
        var gap = modalValue('adj-gap');
        var reason = modalValue('adj-reason');
        if (!reason) { toast('裁决必须写明理由'); return; }
        var conv = taskById('task-return');
        var time = now();
        record.state = 'approved';
        record.decidedBy = state.identity;
        record.decidedAt = time;
        record.outcome = choice;
        record.reason = reason;
        record.basis = ['业务影响：' + impact, '缺失证据：' + gap, '负责人：' + memberName(state.identity)];
        append(conv, { type: 'msg', author: 'lan', time: time, provenance: 'flow',
          text: '负责人已裁决：' + choice + '。依据：' + reason + '；缺失证据已记录：' + gap + '。此决定可从会话与任务详情回访。',
          blocks: [{ type: 'decision', id: 'adj-1' }]
        });
        append(conv, { type: 'event', kind: '决策', time: time, text: '争议裁决记录已生成：' + choice, meta: '负责人 ' + memberName(state.identity) + '；影响工作项 ana-02、rep-03；缺失证据已记录' });
        var ana = WORKITEMS['ana-02'];
        if (ana) { ana.status = '已完成'; ana.tone = 'ok'; }
        var rep = WORKITEMS['rep-03'];
        if (rep) { rep.status = '进行中'; rep.tone = 'run'; }
        closeModal();
        pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '争议裁决', object: '退货率主因 / ' + choice.slice(0, 16), result: '已裁决', tone: 'ok' });
        refresh();
        toast('裁决记录已生成，可从会话和任务详情回访');
      } }
    ]);
  }

  addInjector(function (view) {
    if (view !== 'chat') return;
    var conv = activeConv();
    if (!conv || conv.id !== 'task-return') return;
    var slot = $('#flow-acceptance-chain');
    if (!slot) return;
    var flow = conv.flowB || {};
    var ver1 = DECISIONS['ver-1'];
    var adj = DECISIONS['adj-1'];
    var steps = [
      chainItem('1', '授权与撤权', flow.revoked ? '资源授权已撤销，相关读取停止；迟到结果等待复核。' : (RESOURCES['售后工单-华东'].state === 'granted' ? '资源已授权；可在团队视图撤权，观察任务影响。' : '等待 周岚 授权。'),
        actionBtn('去团队授权/撤权', 'resource.toggle', '售后工单-华东'), flow.revoked ? 'is-blocked' : ''),
      chainItem('2', '迟到结果复核', flow.late ? '迟到结果已隔离，等待按当前受众复核。' : '撤权前发起的查询可能迟到达；发布前必须按当前受众复核。',
        flow.late ? '' : actionBtn('模拟迟到结果返回', 'revoke.late'), flow.late ? 'is-done' : ''),
      chainItem('3', '两种归因意见', flow.opinions ? 'Atlas 与 Ink 已给出相反解释，证据版本已并列。' : '让两位分析成员基于各自证据给出相反解释。',
        flow.opinions ? '' : actionBtn('生成两种归因意见', 'e20.opinions'), flow.opinions ? 'is-done' : ''),
      chainItem('4', '定向验证', ver1 ? (ver1.state === 'pending' ? '验证记录待 周岚 确认执行者与停止条件。' : '验证完成：两份解释仍无法区分，已转负责人裁决。') : '指定执行者和停止条件，尝试区分两种解释。',
        ver1 && ver1.state === 'pending' ? actionBtn('切换为周岚并处理验证', 'identity.zhouReturn') : '', ver1 ? 'is-done' : ''),
      chainItem('5', '负责人裁决', adj ? (adj.state === 'pending' ? '等待 林越 选择并说明理由。' : '已裁决：' + esc(adj.outcome || '')) : '验证后仍分歧时，由业务负责人裁决并记录理由。',
        adj && adj.state === 'pending' ? actionBtn('切换为林越并裁决', 'identity.yue') : '', adj && adj.state !== 'pending' ? 'is-done' : '')
    ].join('');
    var decisions = ['ver-1', 'adj-1'].map(function (id) {
      var record = DECISIONS[id];
      if (!record) return '';
      var ok = ['approved', 'passed', 'granted', 'accepted'].indexOf(record.state) >= 0;
      return '<div class="detail-row"><span>' + esc(record.title) + '</span><span class="hint">' + esc(record.targetVersion) + '</span>' +
        '<span class="tag ' + (record.state === 'pending' ? 'tag-wait' : ok ? 'tag-ok' : 'tag-fail') + '">' +
        esc(record.state === 'pending' ? '待处理' : ok ? '已处理' : '已退回') + '</span></div>';
    }).join('');
    slot.innerHTML = '<div class="stack">' +
      '<div class="record-note is-warn">' + icon('i-lock') + '<span>华东退货归因使用受限数据集：撤权不受任务快照保护，在途结果发布前必须按当前受众复核。</span></div>' +
      '<div class="chain">' + steps + '</div>' +
      '<div class="detail-block"><span class="detail-label">验证与裁决记录</span><div class="detail-list">' + (decisions || '<p class="hint">尚无争议记录。</p>') + '</div></div>' +
    '</div>';
  });

  ACTIONS['identity.zhouReturn'] = function () {
    switchIdentity('zhou');
    C.setView('chat');
    C.selectConversation('task-return');
    setTimeout(function () { locateDecision('ver-1'); }, 200);
  };

  ACTIONS['identity.yue'] = function () {
    switchIdentity('yue');
    C.setView('chat');
    C.selectConversation('task-return');
    setTimeout(function () { locateDecision('adj-1'); }, 200);
  };



  /* ==========================================================
     Feature: E10/E19 revocation, late result
     ========================================================== */

  function resourceStateLabel(resource) {
    return resource.state === 'granted' ? '已授权' : resource.state === 'revoked' ? '已撤销' : '待授权';
  }

  ACTIONS['resource.toggle'] = function (name) {
    var resource = RESOURCES[name];
    if (!resource) return;
    if (resource.state === 'pending') {
      var pending = Object.keys(DECISIONS).map(function (id) { return DECISIONS[id]; }).find(function (record) {
        return record.kind === 'data-authorization' && record.state === 'pending' && record.targetVersion.indexOf(name) >= 0;
      });
      if (pending) {
        C.setView('chat');
        C.selectConversation(pending.taskId);
        setTimeout(function () { locateDecision(pending.id); }, 200);
        toast('授权待办在会话中，切到 周岚 身份后处理');
      } else {
        toast('该资源当前没有待处理的授权申请');
      }
      return;
    }
    if (resource.state === 'granted') { openRevokeModal(resource); return; }
    createRegrantDecision(resource);
  };

  function openRevokeModal(resource) {
    openModal('撤销资源授权', resource.name + ' · ' + resource.scope,
      '<div class="record-note is-bad">' + icon('i-alert') + '<span>撤权不受任务启动快照保护：正在执行的任务会立即停止使用该资源，在途结果发布前需按当前受众复核。</span></div>' +
      field('撤销原因', select('revoke-reason', optionList([
        '数据权限到期 / 合规要求',
        '成员或服务账号变更',
        '任务范围调整，不再需要该数据',
        '其他（在下方说明）'
      ], '数据权限到期 / 合规要求'))) +
      field('补充说明', input('revoke-note', '原型演示：观察撤权对进行中任务的影响')),
      [
        { label: '取消', kind: 'ghost', id: 'close' },
        { label: '确认撤销', kind: 'primary', id: 'revoke', handler: function () {
          var reason = modalValue('revoke-reason') + '：' + modalValue('revoke-note');
          closeModal();
          revokeResource(resource, reason);
        } }
      ]);
  }

  function revokeResource(resource, reason) {
    var time = now();
    var flow = routeB();
    flow.revoked = true;
    resource.state = 'revoked';
    resource.revokedAt = time;
    resource.revokedBy = state.identity;
    RESOURCE_EVENTS.unshift({ type: 'revoke', resource: resource.name, by: state.identity, at: time, reason: reason, affectedWorkitems: resource.affectedWorkitems.slice() });
    var conv = taskById('task-return');
    resource.affectedWorkitems.forEach(function (id) {
      var item = WORKITEMS[id];
      if (!item) return;
      item.previousStatus = item.status;
      item.status = '阻塞';
      item.tone = 'wait';
      item.blockedReason = '资源授权已撤销（' + time + '）';
    });
    var rep = WORKITEMS['rep-03'];
    if (rep) { rep.status = '进行中'; rep.tone = 'run'; rep.notes = '可继续整理框架与公开口径，不得引用已撤权材料'; }
    H.syncTaskBlocked(conv);
    conv.status = { text: '阻塞', tone: 'fail' };
    append(conv, { type: 'event', kind: '撤权', time: time, text: '售后工单-华东 授权被撤销：受限读取停止，工作项 data-01 / ana-02 阻塞', meta: '撤权人 ' + memberName(state.identity) + '；原因：' + reason + '；资源授权实时校验，不受快照保护' });
    append(conv, { type: 'msg', author: 'lan', time: time, provenance: 'flow',
      text: '已收到撤权：Atlas 停止读取受限数据，data-01 与 ana-02 进入阻塞。Ink 可以继续整理公开口径与报告框架。补授权由 周岚 处理；旧会话中的受限材料不再进入新回复。'
    });
    var existing = Object.keys(DECISIONS).map(function (id) { return DECISIONS[id]; }).find(function (record) {
      return record.kind === 'data-authorization' && record.state === 'pending' && record.targetVersion.indexOf(resource.name) >= 0;
    });
    if (!existing) {
      DECISIONS['regrant-1'] = {
        id: 'regrant-1', taskId: 'task-return', kind: 'data-authorization', title: '补授权：售后工单-华东',
        state: 'pending', targetVersion: resource.name + ' 只读 90 天', basis: ['撤权于 ' + time, '受影响工作项 data-01、ana-02'],
        waitingFor: ['zhou'], eligible: ['zhou'], affectedWorkitems: ['data-01', 'ana-02'],
        decisionScope: '资源授权', items: [], decidedBy: null, decidedAt: null, outcome: null, reason: null
      };
      append(conv, { type: 'msg', author: 'lan', time: time, provenance: 'flow',
        text: '撤权后需要 周岚 补授权。补授权通过与数据范围绑定，恢复后从当前事实继续，不使用撤权前的会话缓存。',
        blocks: [{ type: 'decision', id: 'regrant-1' }]
      });
    }
    TEAM.resources.forEach(function (item) { if (item.name === resource.name) { item.state = '待授权'; item.tone = 'wait'; } });
    pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '撤销资源授权', object: resource.name + ' / 影响 data-01、ana-02', result: '已撤销', tone: 'fail' });
    refresh();
    toast('已撤销 ' + resource.name + '：Atlas 停止读取，相关读取停止；等待周岚补授权');
  }

  function createRegrantDecision(resource) {
    var pending = Object.keys(DECISIONS).map(function (id) { return DECISIONS[id]; }).find(function (record) {
      return record.kind === 'data-authorization' && record.state === 'pending' && record.taskId === 'task-return';
    });
    if (pending) {
      C.setView('chat');
      C.selectConversation(pending.taskId);
      setTimeout(function () { locateDecision(pending.id); }, 200);
      toast('已有待处理的补授权申请，已定位');
      return;
    }
    DECISIONS['regrant-2'] = {
      id: 'regrant-2', taskId: 'task-return', kind: 'data-authorization', title: '重新授权：' + resource.name,
      state: 'pending', targetVersion: resource.name + ' 只读 90 天',
      basis: ['资源当前已撤销（' + (resource.revokedAt || '') + '）', '只有资源持有人可以补授权'],
      waitingFor: ['zhou'], eligible: ['zhou'], affectedWorkitems: ['data-01', 'ana-02'],
      decisionScope: '资源授权', items: [], decidedBy: null, decidedAt: null, outcome: null, reason: null
    };
    append(taskById('task-return'), { type: 'msg', author: 'lan', time: now(), provenance: 'flow',
      text: '补授权申请已发起，等待 周岚 处理；授权恢复前不读取受限数据。',
      blocks: [{ type: 'decision', id: 'regrant-2' }]
    });
    pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '申请补授权', object: resource.name, result: '等待 周岚', tone: 'wait' });
    refresh();
    toast('已发起补授权申请：等待 周岚 处理');
  }

  ACTIONS['revoke.late'] = function () {
    var conv = taskById('task-return');
    var flow = routeB();
    if (flow.late) { toast('迟到结果已隔离，等待复核'); return; }
    if (RESOURCES['售后工单-华东'].state !== 'revoked') { toast('请先在团队视图撤销「售后工单-华东」授权，再模拟迟到结果'); return; }
    flow.late = true;
    var time = now();
    var message = append(conv, {
      type: 'msg', author: 'atlas', time: time, provenance: 'relay',
      text: '撤权前发起的一次查询刚刚返回：原始结果包含受限客户字段。按规则在发布前按当前受众复核，暂不进入报告。',
      blocks: [
        { type: 'evidence', title: '迟到结果 · 已隔离', meta: '查询 Q-05 / 撤权前发起', items: [
          { label: '结果范围', text: '含客户级退货明细与金额', source: '撤权前查询 Q-05', version: '未发布' },
          { label: '当前可见性', text: '资源已撤销，当前受众不可见', source: '实时鉴权', version: '隔离' }
        ] },
        { type: 'decision', id: 'late-1' }
      ]
    });
    DECISIONS['late-1'] = {
      id: 'late-1', taskId: 'task-return', kind: 'late-result', title: '迟到结果复核（查询 Q-05）',
      state: 'pending', targetVersion: '查询 Q-05 / 撤权前发起',
      basis: ['发起于撤权前', '结果含已撤权客户字段', '发布前需按当前受众复核'],
      waitingFor: ['zhou'], eligible: ['zhou'], affectedWorkitems: ['data-01', 'rep-03'],
      decisionScope: '迟到结果复核', items: [], decidedBy: null, decidedAt: null, outcome: null, reason: null
    };
    pushAudit({ time: time, actor: 'Atlas', member: 'atlas', action: '迟到结果返回', object: '查询 Q-05', result: '已隔离待复核', tone: 'wait' });
    refresh();
    toast('迟到结果已隔离，等待 周岚 复核');
  };

  function openLateResultDecision(record) {
    var html =
      '<div class="record-note is-bad">' + icon('i-alert') + '<span>该结果基于已撤权数据集，不能直接进入公共报告或 Pack 交付。</span></div>' +
      field('复核结论', select('late-choice', optionList([
        '丢弃结果，不进入报告（推荐）',
        '保留为内部隔离记录，不对外发布',
        '先补授权，再由 周岚 重新执行查询'
      ], '丢弃结果，不进入报告（推荐）'))) +
      field('理由', input('late-reason', '当前受众不可见受限字段，且资源授权已撤销'));
    openModal('复核迟到结果', record.title, html, [
      { label: '取消', kind: 'ghost', id: 'close' },
      { label: '提交复核', kind: 'primary', id: 'go', handler: function () {
        var choice = modalValue('late-choice');
        var reason = modalValue('late-reason');
        var conv = taskById('task-return');
        var time = now();
        record.state = 'approved';
        record.decidedBy = state.identity;
        record.decidedAt = time;
        record.outcome = choice;
        record.reason = reason;
        conv.flowB = Object.assign({}, conv.flowB, { lateReviewed: true });
        append(conv, { type: 'event', kind: '复核', time: time, text: '迟到结果复核完成：' + choice, meta: '复核人 ' + memberName(state.identity) + '；理由：' + reason });
        pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '复核迟到结果', object: '查询 Q-05', result: '已隔离', tone: 'ok' });
        closeModal();
        refresh();
        toast('迟到结果已按当前受众复核：' + choice);
      } }
    ]);
  }

  ACTIONS['revoke.ask'] = function () {
    var conv = taskById('discussion');
    var target = taskById('task-return');
    if (!target.flowB || !target.flowB.revoked) { toast('请先撤销售后工单-华东 的授权'); return; }
    var time = now();
    append(conv, { type: 'msg', author: 'yue', time: time, text: '华东退货的进度现在怎么样？数据还能用吗？' });
    append(conv, { type: 'event', kind: '隔离', time: time, text: '旧会话包含已撤权材料，已退出公共回复；新会话按当前可见事实重建', meta: '历史披露按审计保留；不把受限内容带入新回复' });
    append(conv, { type: 'msg', author: 'lan', time: time, provenance: 'at',
      text: '按当前可见事实回答：售后工单-华东 授权已撤销，受限读取停止；data-01 与 ana-02 阻塞，报告只能引用公开口径与已授权样本。补授权需 周岚 处理。旧讨论中的受限数据不再用于新回复。'
    });
    pushAudit({ time: time, actor: '阿蓝', member: 'lan', action: '按当前受众重建回复', object: '撤权后的原讨论追问', result: '仅使用当前可见事实', tone: 'ok' });
    C.setView('chat');
    C.selectConversation('discussion');
    setTimeout(function () { C.helpers.renderThread(); }, 10);
    toast('已演示撤权后的原讨论追问：新回复只使用当前可见事实');
  };

  /* ==========================================================
     Feature: E04/E06 workitems, merge work, control
     ========================================================== */

  function workitemModal(id, mode) {
    var item = id ? WORKITEMS[id] : null;
    var taskId = item ? item.taskId : activeConv().id;
    var members = C.TEAM.memberIds;
    var deps = Object.keys(WORKITEMS).map(function (key) { return WORKITEMS[key]; }).filter(function (w) { return w.taskId === taskId && w.id !== id; });
    var html =
      field('工作项标题', input('wi-title', item ? item.title : '', '例如：补充生产日志证据')) +
      '<div class="field-row">' +
        '<div class="field"><label>执行者</label><select id="wi-assignee">' + memberOptions(members, item ? item.assigneeId : state.identity) + '</select></div>' +
        '<div class="field"><label>验收人</label><select id="wi-verifier">' + memberOptions(members, item ? item.verifierId : (taskById(taskId) ? taskById(taskId).verifierId : 'zhou')) + '</select></div>' +
      '</div>' +
      field('依赖（可多选）', '<div class="detail-list">' + deps.map(function (w) {
        return '<label class="detail-row"><input type="checkbox" data-dep="' + w.id + '"' + (item && item.deps.indexOf(w.id) >= 0 ? ' checked' : '') + '>' +
          '<span>' + esc(w.title) + ' · ' + esc(w.status) + '</span></label>';
      }).join('') + (deps.length ? '' : '<p class="hint">当前任务没有其他工作项。</p>') + '</div>') +
      field('说明', input('wi-notes', item ? (item.notes || '') : '演示：任务中途插入的工作'));
    var title = mode === 'edit' ? '编辑工作项' : '新增工作项';
    openModal(title, item ? item.id : '工作项会立即出现在任务侧栏与任务中心', html, [
      { label: '取消', kind: 'ghost', id: 'close' },
      { label: mode === 'edit' ? '保存' : '创建工作项', kind: 'primary', id: 'save', handler: function () {
        var titleValue = modalValue('wi-title');
        if (!titleValue) { toast('工作项需要标题'); return; }
        var assignee = modalValue('wi-assignee');
        var verifier = modalValue('wi-verifier');
        var depList = [];
        deps.forEach(function (w) { var box = document.querySelector('[data-dep="' + w.id + '"]'); if (box && box.checked) depList.push(w.id); });
        if (item) {
          item.title = titleValue;
          item.assigneeId = assignee;
          item.verifierId = verifier;
          item.deps = depList;
          item.notes = modalValue('wi-notes');
          item.blockedReason = depList.some(function (dep) { return WORKITEMS[dep] && WORKITEMS[dep].status !== '已完成'; }) ? '依赖未满足' : '';
        } else {
          var newId = 'wi-' + Date.now().toString().slice(-4);
          WORKITEMS[newId] = {
            id: newId, taskId: taskId, title: titleValue, kind: 'work', assigneeId: assignee, verifierId: verifier,
            status: depList.length ? '阻塞' : '未开始', tone: depList.length ? 'wait' : '', deps: depList,
            blockedReason: depList.length ? '依赖未满足' : '', source: 'manual', createdAt: now(), notes: modalValue('wi-notes')
          };
          pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '新增工作项', object: titleValue + ' / ' + memberName(assignee), result: '成功', tone: 'ok' });
        }
        closeModal();
        refresh();
        toast('工作项已保存，任务侧栏与任务中心同步更新');
      } }
    ]);
  }

  ACTIONS['workitem.add'] = function () { workitemModal(null, 'add'); };
  ACTIONS['workitem.open'] = function (id) { openWorkitem(id); };
  ACTIONS['workitem.claim'] = function (id) {
    var item = WORKITEMS[id];
    if (!item) return;
    item.assigneeId = state.identity;
    if (item.status === '未开始' || item.status === '阻塞') item.status = '进行中';
    item.tone = item.status === '阻塞' ? 'wait' : 'run';
    item.claimedAt = now();
    pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '认领工作项', object: item.title, result: '成功', tone: 'ok' });
    refresh();
    toast('已认领 ' + item.id + '，执行者更新为 ' + memberName(state.identity));
  };
  ACTIONS['workitem.assign'] = function (id) {
    var item = WORKITEMS[id];
    if (!item) return;
    openModal('委派 / 改派工作项', item.title,
      field('新执行者', select('wi-new-assignee', memberOptions(C.TEAM.memberIds, item.assigneeId))) +
      field('原因', input('wi-assign-reason', '调整分工，责任唯一')),
      [{ label: '取消', kind: 'ghost', id: 'close' }, { label: '确认改派', kind: 'primary', id: 'go', handler: function () {
        var next = modalValue('wi-new-assignee');
        var reason = modalValue('wi-assign-reason');
        var previous = item.assigneeId;
        item.assigneeId = next;
        if (item.status === '未开始') item.status = '进行中';
        item.tone = 'run';
        pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '改派工作项', object: item.title + '：' + memberName(previous) + ' → ' + memberName(next), result: '成功', tone: 'ok' });
        closeModal();
        refresh();
        toast('已改派给 ' + memberName(next) + '：' + reason);
      } }]);
  };
  ACTIONS['workitem.deps'] = function (id) {
    var item = WORKITEMS[id];
    if (!item) return;
    var others = Object.keys(WORKITEMS).map(function (key) { return WORKITEMS[key]; }).filter(function (w) { return w.taskId === item.taskId && w.id !== id; });
    openModal('设置依赖', item.title,
      '<div class="detail-list">' + others.map(function (w) {
        return '<label class="detail-row"><input type="checkbox" data-wdep="' + w.id + '"' + (item.deps.indexOf(w.id) >= 0 ? ' checked' : '') + '>' +
          '<span>' + esc(w.title) + ' · ' + esc(w.status) + '</span></label>';
      }).join('') + '</div>' +
      '<p class="hint">依赖未满足时工作项显示阻塞，不会误标可执行；完成上游后自动解除下游阻塞。</p>',
      [{ label: '取消', kind: 'ghost', id: 'close' }, { label: '保存依赖', kind: 'primary', id: 'go', handler: function () {
        var deps = [];
        others.forEach(function (w) { var box = document.querySelector('[data-wdep="' + w.id + '"]'); if (box && box.checked) deps.push(w.id); });
        item.deps = deps;
        var blocked = deps.some(function (dep) { return WORKITEMS[dep] && WORKITEMS[dep].status !== '已完成'; });
        if (blocked && item.status !== '已完成') { item.status = '阻塞'; item.tone = 'wait'; item.blockedReason = '依赖未满足：' + deps.join('、'); }
        else if (!blocked && item.status === '阻塞') { item.status = '进行中'; item.tone = 'run'; item.blockedReason = ''; }
        closeModal();
        pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '设置工作项依赖', object: item.title + ' ← ' + (deps.join('、') || '无'), result: '成功', tone: 'ok' });
        refresh();
        toast('依赖已保存');
      } }]);
  };
  ACTIONS['workitem.start'] = function (id) {
    var item = WORKITEMS[id];
    if (!item) return;
    item.status = '进行中';
    item.tone = 'run';
    item.blockedReason = '';
    item.startedAt = now();
    pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '开始工作项', object: item.title, result: '执行中', tone: 'run' });
    refresh();
    toast('已开始 ' + item.id);
  };
  ACTIONS['workitem.complete'] = function (id) {
    var item = WORKITEMS[id];
    if (!item) return;
    item.status = '已完成';
    item.tone = 'ok';
    item.blockedReason = '';
    item.completedAt = now();
    var unblocked = [];
    Object.keys(WORKITEMS).forEach(function (key) {
      var other = WORKITEMS[key];
      if (other.taskId !== item.taskId) return;
      if (!other.deps || other.deps.indexOf(item.id) < 0) return;
      var stillBlocked = other.deps.some(function (dep) { return WORKITEMS[dep] && WORKITEMS[dep].status !== '已完成'; });
      if (!stillBlocked && other.status === '阻塞') {
        other.status = '进行中';
        other.tone = 'run';
        other.blockedReason = '';
        unblocked.push(other.id);
      }
    });
    append(taskById(item.taskId), { type: 'event', kind: '工作项', time: now(), text: '工作项 ' + item.id + ' 完成' + (unblocked.length ? '，解除下游阻塞：' + unblocked.join('、') : ''), meta: '执行者 ' + memberName(item.assigneeId) });
    pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '完成工作项', object: item.title + (unblocked.length ? '，解除 ' + unblocked.join('、') : ''), result: '成功', tone: 'ok' });
    refresh();
    toast('工作项完成' + (unblocked.length ? '，下游 ' + unblocked.join('、') + ' 已解除阻塞' : ''));
  };

  function openWorkitem(id) {
    var item = WORKITEMS[id];
    if (!item) return;
    var conv = taskById(item.taskId);
    var isMerge = item.kind === 'merge';
    var html =
      '<div class="drawer-section"><h3>工作项</h3><div class="detail-list">' +
        '<div class="detail-row"><span>标题</span><b>' + esc(item.title) + '</b></div>' +
        '<div class="detail-row"><span>任务</span><span>' + esc(conv ? conv.title : '') + '</span>' + actionBtn('打开任务', 'taskref.open', item.taskId) + '</div>' +
        '<div class="detail-row"><span>执行 / 验收</span><span>' + esc(memberName(item.assigneeId)) + ' / ' + esc(memberName(item.verifierId)) + '</span></div>' +
        '<div class="detail-row"><span>状态</span><span class="tag ' + (item.tone || '') + '">' + esc(item.status) + '</span></div>' +
        (item.deps && item.deps.length ? '<div class="detail-row"><span>依赖</span><span>' + esc(item.deps.join('、')) + '</span></div>' : '') +
        (item.blockedReason ? '<div class="detail-row"><span>阻塞原因</span><span class="tag tag-wait">' + esc(item.blockedReason) + '</span></div>' : '') +
      '</div>' +
      (isMerge ? mergeDetail(item) : '<p class="hint">' + esc(item.notes || '由成员动态创建，责任与依赖在任务内可见。') + '</p>') +
      '</div>' +
      '<div class="drawer-section"><h3>操作</h3><div class="drawer-actions">' +
        (item.status !== '已完成' ? actionBtn('完成工作项', 'workitem.complete', item.id, 'btn-ghost') : '') +
        (item.kind !== 'merge' ? actionBtn('改派', 'workitem.assign', item.id, 'btn-ghost') : '') +
        actionBtn('设置依赖', 'workitem.deps', item.id, 'btn-ghost') +
      '</div></div>';
    openDrawer(item.id + ' · 工作项详情', conv ? conv.title : '', html);
  }

  function mergeDetail(item) {
    var artifact = ARTIFACTS.find(function (a) { return a.id === item.sourceArtifact; });
    if (!artifact || !artifact.conflict) return '<p class="hint">合并来源加载中。</p>';
    var conflict = artifact.conflict;
    return '<div class="drawer-section"><h3>来源版本</h3>' +
      '<div class="diff-grid">' +
        '<div class="diff-col"><span class="diff-title">' + esc(conflict.left.label) + '</span>' + conflict.left.lines.map(function (line) { return '<span class="diff-line diff-del">' + esc(line) + '</span>'; }).join('') + '</div>' +
        '<div class="diff-col"><span class="diff-title">' + esc(conflict.right.label) + '</span>' + conflict.right.lines.map(function (line) { return '<span class="diff-line diff-add">' + esc(line) + '</span>'; }).join('') + '</div>' +
      '</div>' +
      '<div class="drawer-actions">' +
        (item.status === '已完成' ? '<span class="tag tag-ok">已完成</span>' + actionBtn('查看新版本', 'artifact.open', artifact.id) : actionBtn('完成合并并生成新版本', 'merge.complete', item.id, 'btn-primary')) +
      '</div></div>';
  }

  ACTIONS['artifact.open'] = function (id) {
    state.artifactSelected = id;
    state.artifactVersion = 0;
    var art = ARTIFACTS.find(function (a) { return a.id === id; });
    if (art) state.artifactVersion = art.versions.length - 1;
    closeDrawer();
    C.setView('artifacts');
    C.helpers.renderArtifactsView();
  };

  ACTIONS['artifact.conflict'] = function (choice) {
    var artifact = ARTIFACTS.find(function (a) { return a.id === state.artifactSelected; });
    if (!artifact || !artifact.conflict) {
      artifact = ARTIFACTS.find(function (a) { return !!a.conflict; });
      if (artifact) {
        state.artifactSelected = artifact.id;
        state.artifactVersion = artifact.versions.length - 1;
      }
    }
    if (!artifact || !artifact.conflict) { toast('当前文件没有并发冲突'); return; }
    C.setView('artifacts');
    C.helpers.renderArtifactsView();
    if (artifact.conflict.resolved) { toast('冲突已解决：' + artifact.conflict.resolution); return; }
    if (choice === 'merge') { createMergeWork(artifact); return; }
    openModal('解决并发冲突', artifact.name,
      '<div class="record-note is-warn">' + icon('i-alert') + '<span>采用一方会生成新版本并记录处理结果；原两个来源版本不会被覆盖。</span></div>' +
      field('处理方式', select('conflict-choice', optionList([
        '采用 ' + artifact.conflict.left.label,
        '采用 ' + artifact.conflict.right.label,
        '保留两个来源，生成合并版本'
      ], '采用 ' + artifact.conflict.left.label))),
      [
        { label: '取消', kind: 'ghost', id: 'close' },
        { label: '确认处理', kind: 'primary', id: 'go', handler: function () {
          var picked = modalValue('conflict-choice');
          closeModal();
          if (picked.indexOf('合并') >= 0) { createMergeWork(artifact); return; }
          artifact.conflict.resolved = true;
          artifact.conflict.resolution = picked + '，来源版本保留，冲突记录写入审计';
          artifact.state = '已解决';
          artifact.tone = 'ok';
          artifact.reviews.forEach(function (review) { if (review.state === '冲突') { review.state = '已解决'; review.text = picked; } });
          pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '解决产物并发冲突', object: artifact.name + ' / ' + picked.slice(0, 16), result: '已解决', tone: 'ok' });
          refresh();
          toast('冲突已解决：' + artifact.conflict.resolution);
        } }
      ]);
  };

  function createMergeWork(artifact) {
    if (artifact.mergeWorkitemId && WORKITEMS[artifact.mergeWorkitemId]) {
      openWorkitem(artifact.mergeWorkitemId);
      toast('合并工作项已存在，已打开同一项');
      return;
    }
    var conv = taskById(artifact.taskId);
    var id = 'merge-1';
    WORKITEMS[id] = {
      id: id, taskId: artifact.taskId, title: '合并 ' + artifact.name + ' 的 v3/v4', kind: 'merge',
      assigneeId: 'zhou', verifierId: 'yue', status: '进行中', tone: 'run', deps: [],
      blockedReason: '', source: 'conflict', sourceArtifact: artifact.id,
      mergeOf: ['v3 · Kite', 'v4 · 周岚'], createdAt: now(),
      notes: '两个成员并发修改同一文件；合并需要指定处理人并保留双方来源版本'
    };
    artifact.mergeWorkitemId = id;
    artifact.state = '合并中';
    artifact.tone = 'wait';
    append(conv, { type: 'event', kind: '合并', time: now(), text: '产物 ' + artifact.name + ' 发生并发修改：已生成合并工作项 merge-1，处理人 周岚', meta: '来源版本 v3 / v4 均保留；重复点击回到同一工作项' });
    pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '创建合并工作项', object: artifact.name + ' / merge-1', result: '进行中', tone: 'wait' });
    refresh();
    openWorkitem(id);
    toast('已创建合并工作项 merge-1，可从文件与任务两侧进入');
  }

  ACTIONS['merge.complete'] = function (id) {
    var item = WORKITEMS[id];
    if (!item || item.status === '已完成') { toast('合并已完成'); return; }
    var artifact = ARTIFACTS.find(function (a) { return a.id === item.sourceArtifact; });
    openModal('完成合并', '保留两个来源版本，生成新的共享版本',
      field('合并策略', select('merge-strategy', optionList([
        '采用 v4 参数，但把 max 收敛到 30 并保留 v3 的 timeout',
        '采用 v3 参数，仅补充 v4 的 idle 说明',
        '逐字段人工合并'
      ], '采用 v4 参数，但把 max 收敛到 30 并保留 v3 的 timeout'))) +
      field('结果说明', input('merge-note', '两方修改均已复核，新版本 v5 由 周岚 提交、林越 确认')) +
      '<div class="record-note">' + icon('i-merge') + '<span>合并结果生成新版本；v3/v4 作为来源版本保留，处理结果进入审计与任务事件。</span></div>',
      [{ label: '取消', kind: 'ghost', id: 'close' }, { label: '生成 v5', kind: 'primary', id: 'go', handler: function () {
        var strategy = modalValue('merge-strategy');
        var note = modalValue('merge-note');
        var time = now();
        var merged = {
          version: 'v5', time: time, note: '合并 v3/v4：' + strategy.slice(0, 18),
          preview: '{\n  "max": 30,\n  "timeout": 800,\n  "idle": 10,\n  "_mergedFrom": ["v3", "v4"]\n}',
          state: '待验收'
        };
        artifact.versions.push(merged);
        artifact.version = 'v5';
        state.artifactSelected = artifact.id;
        state.artifactVersion = artifact.versions.length - 1;
        artifact.conflict.resolved = true;
        artifact.conflict.resolution = '合并完成：' + strategy + '；来源 v3、v4 保留，新版本 v5 生成';
        artifact.state = '待验收';
        artifact.tone = 'wait';
        artifact.reviews.forEach(function (review) { if (review.state === '冲突') { review.state = '已解决'; review.text = '合并完成，生成 v5；来源 v3/v4 保留'; } });
        item.status = '已完成';
        item.tone = 'ok';
        item.completedAt = time;
        append(taskById(item.taskId), { type: 'event', kind: '合并', time: time, text: '合并工作项 merge-1 完成：生成 ' + artifact.name + ' v5，来源 v3/v4 保留', meta: note });
        pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '完成产物合并', object: artifact.name + ' v5', result: '待验收', tone: 'wait' });
        closeModal();
        closeDrawer();
        refresh();
        toast('合并完成：已生成 v5，来源 v3/v4 与处理结果保留');
      } }]);
  };

  /* ---------- task roles / member edit ---------- */

  ACTIONS['task.swapRoles'] = function () {
    var conv = activeConv();
    if (!conv || conv.kind !== 'task') { toast('当前不是任务会话'); return; }
    openModal('调整负责人 / 验收人', conv.title,
      '<div class="field-row">' +
        '<div class="field"><label>业务负责人</label><select id="role-owner">' + memberOptions(['yue', 'zhou'], conv.ownerId) + '</select></div>' +
        '<div class="field"><label>验收人</label><select id="role-verifier">' + memberOptions(['zhou', 'yue'], conv.verifierId) + '</select></div>' +
      '</div>' +
      '<div class="record-note is-warn">' + icon('i-info') + '<span>负责人对业务结果负责，验收人作出验收决定；两者互换后所有页面同步，执行者不变。</span></div>',
      [{ label: '取消', kind: 'ghost', id: 'close' }, { label: '确认调整', kind: 'primary', id: 'go', handler: function () {
        var owner = modalValue('role-owner');
        var verifier = modalValue('role-verifier');
        if (owner === verifier) { toast('业务负责人和验收人应为不同角色'); return; }
        conv.ownerId = owner;
        conv.verifierId = verifier;
        pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '调整任务责任', object: conv.title + '：负责人 ' + memberName(owner) + '，验收人 ' + memberName(verifier), result: '成功', tone: 'ok' });
        closeModal();
        refresh();
        toast('任务责任已更新：负责人 ' + memberName(owner) + '，验收人 ' + memberName(verifier));
      } }]);
  };

  ACTIONS['member.edit'] = function (id) {
    var m = MEMBERS[id];
    if (!m) return;
    openModal('调整成员', m.name,
      field('团队角色', select('member-role', optionList(['业务负责人', '验收人', 'Leader Agent', '开发 Agent', '测试 Agent', '数据 Agent', '文档 Agent', '安全 Agent'], m.role))) +
      '<div class="record-note">' + icon('i-users') + '<span>角色职责与操作权限分开配置；调整需人工确认并写审计，移除成员会停止新任务分配。</span></div>',
      [{ label: '取消', kind: 'ghost', id: 'close' },
        { label: '确认调整', kind: 'primary', id: 'save', handler: function () {
          m.role = modalValue('member-role') || m.role;
          pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '调整成员角色', object: m.name + ' → ' + m.role, result: '成功', tone: 'ok' });
          closeModal();
          refresh();
          toast('成员角色已更新');
        } },
        { label: '移出团队', kind: 'ghost', id: 'remove', handler: function () {
          if (id === 'yue' || id === 'zhou') { toast('核心责任角色不能直接移出团队'); return; }
          TEAM.memberIds = TEAM.memberIds.filter(function (item) { return item !== id; });
          pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '移出团队成员', object: m.name, result: '已移除', tone: 'ok' });
          closeModal();
          refresh();
          toast(m.name + ' 已移出团队；历史记录保留');
        } }]);
  };

  /* ---------- control: failure, cancel, in-flight ---------- */

  ACTIONS['control.open'] = function () {
    var conv = activeConv();
    if (!conv || conv.kind !== 'task') { toast('当前不是任务会话'); return; }
    var items = H.workitemsOf(conv.id);
    var done = items.filter(function (item) { return item.status === '已完成'; });
    var cancellable = items.filter(function (item) { return item.status === '未开始'; });
    var finishing = items.filter(function (item) { return ['进行中', '返工中'].indexOf(item.status) >= 0; });
    var failedItems = items.filter(function (item) { return item.status === '失败'; });
    var waiting = Object.keys(EXTERNAL_OPS).map(function (id) { return EXTERNAL_OPS[id]; }).filter(function (op) { return op.state === 'unknown'; });
    var pendingDecision = H.pendingDecisions(conv)[0];
    var html =
      '<div class="drawer-section"><h3>任务状态</h3>' +
        '<div class="detail-list">' +
          '<div class="detail-row"><span>状态</span><span class="tag ' + (conv.cancelled ? 'tag-fail' : conv.paused ? 'tag-wait' : 'tag-run') + '">' + esc(conv.cancelled ? '已取消' : conv.paused ? '已暂停' : conv.status.text) + '</span></div>' +
          '<div class="detail-row"><span>当前执行</span><span>' + esc(H.currentExecutor(conv)) + '</span></div>' +
          '<div class="detail-row"><span>待处理决定</span><span>' + esc(pendingDecision ? pendingDecision.title + '（' + memberName(H.decisionHandler(pendingDecision)) + '）' : '无') + '</span></div>' +
        '</div>' +
        '<div class="drawer-actions">' +
          '<button class="btn-ghost" type="button" data-flow-action="control.togglePause">' + (conv.paused ? '恢复任务' : '暂停任务') + '</button>' +
          '<button class="btn-ghost" type="button" data-flow-action="control.fail" data-target="probe">模拟成员失败</button>' +
          (failedItems.length ? '<button class="btn-ghost" type="button" data-flow-action="control.recover">从检查点恢复</button>' : '') +
          '<button class="btn-ghost" type="button" data-flow-action="control.cancel">取消任务</button>' +
        '</div>' +
      '</div>' +
      '<div class="drawer-section"><h3>事项分组</h3>' +
        '<div class="control-group"><div class="control-group-head">已完成<span class="tag tag-ok">' + done.length + '</span></div>' +
          '<div class="control-list">' + (done.map(function (item) { return '<div class="control-item">' + icon('i-check') + '<span>' + esc(item.title) + '</span></div>'; }).join('') || '<p class="hint">无</p>') + '</div></div>' +
        '<div class="control-group"><div class="control-group-head">可取消<span class="tag">' + cancellable.length + '</span></div>' +
          '<div class="control-list">' + (cancellable.map(function (item) { return '<div class="control-item">' + icon('i-circle') + '<span>' + esc(item.title) + '</span></div>'; }).join('') || '<p class="hint">无</p>') + '</div></div>' +
        '<div class="control-group"><div class="control-group-head">执行失败待恢复<span class="tag tag-fail">' + failedItems.length + '</span></div>' +
          '<div class="control-list">' + (failedItems.map(function (item) {
            return '<div class="control-item">' + icon('i-alert') + '<span>' + esc(item.title) + '<small>' + esc(item.id + ' · ' + (item.blockedReason || '执行异常')) + '</small></span></div>';
          }).join('') || '<p class="hint">无</p>') + '</div></div>' +
        '<div class="control-group"><div class="control-group-head">正在收尾 / 可暂停<span class="tag tag-wait">' + finishing.length + '</span></div>' +
          '<div class="control-list">' + (finishing.map(function (item) {
            var state = item.status === '失败' ? '失败' : '在途操作，停止时先收尾';
            return '<div class="control-item">' + icon('i-pause') + '<span>' + esc(item.title) + '<small>' + esc(item.id + ' · ' + memberName(item.assigneeId) + ' · ' + state) + '</small></span></div>';
          }).join('') || '<p class="hint">无</p>') + '</div></div>' +
        '<div class="control-group"><div class="control-group-head">等待人工核实<span class="tag tag-fail">' + waiting.length + '</span></div>' +
          '<div class="control-list">' + (waiting.map(function (op) {
            return '<div class="control-item">' + icon('i-alert') + '<span>' + esc(op.title) + '<small>' + esc(op.startedAt + ' 发起 · 结果未知，禁止盲目重试') + '</small></span>' +
              actionBtn('核实结果', 'control.verifyOp', op.id) + '</div>';
          }).join('') || '<p class="hint">无</p>') + '</div></div>' +
      '</div>' +
      '<div class="drawer-section"><h3>门禁检查</h3><p class="hint">生产发布等强制审批动作即使编排只配了自动校验，也会在执行时被平台检查。</p>' +
        '<div class="drawer-actions"><button class="btn-ghost" type="button" data-flow-action="control.deployGate">尝试执行生产发布</button></div></div>';
    openDrawer('执行控制 · ' + conv.title, '暂停、取消、故障恢复与在途外部操作', html);
  };

  ACTIONS['control.togglePause'] = function () {
    C.togglePause();
    closeDrawer();
    setTimeout(function () { ACTIONS['control.open'](); }, 120);
  };

  ACTIONS['control.fail'] = function (memberId) {
    var conv = activeConv();
    var target = H.workitemsOf(conv.id).find(function (item) { return item.assigneeId === memberId && item.status !== '已完成'; }) || WORKITEMS['qa-051'];
    if (!target) { toast('没有可模拟失败的进行中工作项'); return; }
    target.status = '失败';
    target.tone = 'wait';
    target.blockedReason = '执行异常：Runtime 实例故障（可恢复）';
    conv.status = { text: '阻塞', tone: 'fail' };
    conv.blocked = '阻塞：' + target.title + ' 执行失败，等待从检查点恢复';
    append(conv, { type: 'event', kind: '故障', time: now(), text: '成员执行异常：' + target.title + ' 失败', meta: '已完成结果保留；外部写入状态未知时不盲目重试' });
    pushAudit({ time: now(), actor: memberName(memberId), member: memberId, action: '成员执行失败', object: target.title, result: '待恢复', tone: 'fail' });
    closeDrawer();
    refresh();
    toast('已模拟成员失败：任务阻塞，可从检查点恢复');
  };

  ACTIONS['control.recover'] = function () {
    var conv = activeConv();
    var failed = H.workitemsOf(conv.id).filter(function (item) { return item.status === '失败'; });
    if (!failed.length) { toast('没有失败的工作项需要恢复'); return; }
    var revoked = Object.keys(RESOURCES).map(function (key) { return RESOURCES[key]; }).filter(function (resource) { return resource.state === 'revoked'; });
    if (revoked.length) { toast('恢复前需要重新授权：' + revoked.map(function (r) { return r.name; }).join('、')); return; }
    if (state.budget.tokensUsed >= state.budget.tokensLimit) {
      toast('恢复前需要追加预算：当前已到 Token 上限');
      return;
    }
    var depsBlocked = failed.filter(function (item) {
      return (item.deps || []).some(function (dep) { return WORKITEMS[dep] && WORKITEMS[dep].status !== '已完成'; });
    });
    if (depsBlocked.length) {
      toast('恢复前需要先满足依赖：' + depsBlocked.map(function (item) { return item.id; }).join('、'));
      return;
    }
    failed.forEach(function (item) {
      item.status = '进行中';
      item.tone = 'run';
      item.blockedReason = '从最后一次确认的检查点恢复';
      item.recoveredAt = now();
    });
    conv.status = { text: '进行中', tone: 'run' };
    conv.blocked = '';
    append(conv, { type: 'event', kind: '恢复', time: now(), text: '从检查点恢复：保留已完成结果，仅重新调度失败工作项', meta: '重新校验权限、依赖与预算后继续' });
    pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '从检查点恢复', object: failed.map(function (item) { return item.id; }).join('、') + '；未重复已完成工作', result: '成功', tone: 'ok' });
    closeDrawer();
    refresh();
    toast('已从检查点恢复，已完成结果未重做');
  };

  ACTIONS['control.cancel'] = function () {
    var conv = activeConv();
    if (conv.cancelled) { toast('任务已取消'); return; }
    openModal('取消任务', conv.title,
      '<div class="record-note is-bad">' + icon('i-alert') + '<span>取消会停止新调度，但不会回滚已完成的外部操作。在途外部写入若结果未知，需人工核实，不可自动重试。</span></div>' +
      field('取消原因', input('cancel-reason', '业务目标变更，停止后续工作')),
      [{ label: '返回', kind: 'ghost', id: 'close' }, { label: '确认取消', kind: 'primary', id: 'go', handler: function () {
        var reason = modalValue('cancel-reason');
        var time = now();
        conv.cancelled = true;
        conv.paused = false;
        conv.status = { text: '已取消', tone: 'fail' };
        conv.blocked = '';
        H.workitemsOf(conv.id).forEach(function (item) {
          if (item.status === '未开始') { item.status = '已取消'; item.tone = ''; }
        });
        EXTERNAL_OPS['ext-publish'] = {
          id: 'ext-publish', taskId: conv.id, title: '生产灰度发布请求（外部写入）', state: 'unknown',
          startedAt: time, attempts: 1, note: '取消发生在请求发出后；平台无法确认是否已生效，需人工核实，禁止重试'
        };
        append(conv, { type: 'event', kind: '取消', time: time, text: '任务已取消：停止派发新工作；1 个外部写入结果未知，等待人工核实', meta: '原因：' + reason + '；已完成结果与历史保留' });
        pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '取消任务', object: conv.title + '；在途外部操作 ext-publish 结果未知', result: '已取消', tone: 'fail' });
        closeModal();
        closeDrawer();
        refresh();
        toast('任务已取消：在途外部操作等待人工核实');
      } }]);
  };

  ACTIONS['control.verifyOp'] = function (opId) {
    var op = EXTERNAL_OPS[opId];
    if (!op) return;
    openModal('核实外部操作结果', op.title,
      '<div class="record-note is-warn">' + icon('i-alert') + '<span>结果未知时不要直接重试；先查询外部系统或人工确认，避免重复副作用。</span></div>' +
      field('核实结果', select('op-result', optionList([
        '已生效，记录为成功，不再重试',
        '未生效，可重新排队（需重新授权）',
        '仍无法确认，保持人工核实状态'
      ], '已生效，记录为成功，不再重试'))) +
      field('核实依据', input('op-proof', '生产发布记录 / 灰度实例日志')),
      [{ label: '取消', kind: 'ghost', id: 'close' }, { label: '提交核实', kind: 'primary', id: 'go', handler: function () {
        var choice = modalValue('op-result');
        var proof = modalValue('op-proof');
        op.state = choice.indexOf('已生效') === 0 ? 'succeeded' : choice.indexOf('未生效') === 0 ? 'failed' : 'unknown';
        op.verifiedAt = now();
        op.verifiedBy = state.identity;
        op.proof = proof;
        pushAudit({ time: now(), actor: memberName(state.identity), member: state.identity, action: '核实外部操作', object: op.title + ' → ' + choice, result: op.state, tone: op.state === 'succeeded' ? 'ok' : 'wait' });
        append(taskById(op.taskId), { type: 'event', kind: '核实', time: now(), text: '外部操作核实：' + choice, meta: '依据：' + proof + '；不会重复执行已确认成功的操作' });
        closeModal();
        closeDrawer();
        refresh();
        toast('外部操作结果已核实：' + choice);
      } }]);
  };

  ACTIONS['control.deployGate'] = function () {
    var conv = activeConv();
    var approved = Object.keys(DECISIONS).map(function (id) { return DECISIONS[id]; }).find(function (record) {
      return record.taskId === conv.id && record.kind === 'release-approval' && record.state === 'approved';
    });
    if (!approved) {
      pushAudit({ time: now(), actor: '平台门禁', member: '', action: '拦截生产发布', object: conv.title + ' 未取得人工审批', result: '拒绝', tone: 'fail' });
      toast('已被门禁拦截：生产发布需要人工审批；即使编排只配自动校验也不会放行');
      return;
    }
    append(conv, { type: 'event', kind: '门禁', time: now(), text: '生产发布门禁检查通过：' + approved.id + ' 审批记录有效', meta: '审批与具体版本、范围绑定' });
    toast('门禁检查通过：已有有效的团队验收 / 生产发布审批记录');
  };

  ACTIONS['workitem.demoInsert'] = function () {
    var conv = taskById('task-pay');
    if (WORKITEMS['dev-045']) { toast('演示工作项已存在，可在工作项列表操作'); return; }
    var time = now();
    WORKITEMS['dev-045'] = {
      id: 'dev-045', taskId: 'task-pay', title: '补充生产日志证据（中途插入）', kind: 'work',
      assigneeId: 'yue', verifierId: 'zhou', status: '进行中', tone: 'run', deps: [],
      blockedReason: '', source: 'manual-insert', createdAt: time, notes: '任务进行到一半时插入，交给另一名成员'
    };
    WORKITEMS['qa-052'] = {
      id: 'qa-052', taskId: 'task-pay', title: '二次回归（依赖 dev-045）', kind: 'work',
      assigneeId: 'probe', verifierId: 'zhou', status: '阻塞', tone: 'wait', deps: ['dev-045'],
      blockedReason: '依赖 dev-045 未完成', source: 'manual-insert', createdAt: time, notes: '下游工作项，等待上游完成后解除阻塞'
    };
    append(conv, { type: 'event', kind: '工作项', time: time, text: '任务中途插入 dev-045，并新增依赖它的 qa-052（阻塞）', meta: '责任唯一：dev-045 执行者 林越；完成后自动解除下游阻塞' });
    pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '插入工作项', object: 'dev-045 / qa-052（依赖）', result: '成功', tone: 'ok' });
    refresh();
    toast('已插入 dev-045 与下游 qa-052；在任务侧栏完成 dev-045 可解除阻塞');
  };

  /* Add recovery and demo actions to control drawer for route navigation */
  addInjector(function (view) {
    if (view !== 'chat') return;
    var conv = activeConv();
    if (!conv || conv.kind !== 'task') return;
    var slot = $('#flow-control-panel');
    if (!slot) return;
    var failed = H.workitemsOf(conv.id).filter(function (item) { return item.status === '失败'; });
    var unknown = Object.keys(EXTERNAL_OPS).map(function (id) { return EXTERNAL_OPS[id]; }).filter(function (op) { return op.state === 'unknown'; });
    slot.innerHTML = '<div class="detail-list">' +
      '<div class="detail-row"><span>状态</span><span class="tag ' + (conv.cancelled ? 'tag-fail' : conv.paused ? 'tag-wait' : conv.status.tone ? 'tag-' + conv.status.tone : '') + '">' + esc(conv.cancelled ? '已取消' : conv.paused ? '已暂停' : conv.status.text) + '</span></div>' +
      '<div class="detail-row"><span>在途 / 未知</span><span class="hint">' + (unknown.length ? unknown.length + ' 个外部操作等待核实' : '无') + '</span></div>' +
      '</div>' +
      '<div class="workitem-actions">' +
        '<button type="button" data-flow-action="control.open">执行控制</button>' +
        (failed.length ? '<button type="button" data-flow-action="control.recover">从检查点恢复</button>' : '') +
        (conv.id === 'task-pay' && !WORKITEMS['dev-045'] ? '<button type="button" data-flow-action="workitem.demoInsert">插入中途工作项</button>' : '') +
      '</div>';
  });

  addInjector(function (view) {
    if (view !== 'chat') return;
    var conv = activeConv();
    if (!conv || conv.id !== 'task-return') return;
    var slot = $('#flow-acceptance-chain');
    if (!slot) return;
    if (conv.flowB && conv.flowB.revoked) {
      slot.insertAdjacentHTML('beforeend', '<div class="drawer-actions">' +
        actionBtn('演示：撤权后在原讨论追问', 'revoke.ask', '', 'btn-ghost') +
        actionBtn('模拟迟到结果返回', 'revoke.late', '', 'btn-ghost') +
        '</div>');
    }
  });

  /* Feature: team.invite etc are already registered above. */

  window.setTimeout(function () { inject(state.view); }, 0);
  window.setTimeout(function () { inject(state.view); }, 250);

  /* Close the flows IIFE. */
})();
