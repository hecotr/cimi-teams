import type { ExecutionDriver, TurnInput } from "./driver.js";
import { TurnError } from "./driver.js";

// The same illustrative ledger as the V5 offline review (conversation.js and workData.js).
const ledger = {
  上月: { orders: 40000, returns: 1600, breakdown: "" },
  上周: { orders: 10000, returns: 420, breakdown: "服饰 231 单，家居 105 单，其他 84 单。" },
  本周: { orders: 10000, returns: 480, breakdown: "服饰 264 单，家居 120 单，其他 96 单。" },
};
const rate = (row: { orders: number; returns: number }) => (row.returns * 100) / row.orders;

function returnsAnalysis(question: string, report: boolean) {
  if (
    !/华东/.test(question) ||
    /直营|加盟|指定|某店|华南|华北|本月|去年|第\s*\d+\s*周|昨天|今天|只用|仅使用/.test(question)
  ) {
    return "请补充获准使用的本期与对照期数据，包括门店范围、有效订单数和退货单数。样例只有华东全门店汇总，无法推断其他范围的退货率。";
  }
  const period = /上月/.test(question)
    ? "上月"
    : /上周/.test(question) && !/本周/.test(question)
      ? "上周"
      : "本周";
  const row = ledger[period];
  const change =
    period === "本周"
      ? `，较上周的 4.2% 上升 ${(rate(row) - rate(ledger.上周)).toFixed(1)} 个百分点`
      : "";
  const lines = [
    `${period}华东全部门店有 ${row.returns.toLocaleString("en-US")} 单退货，${row.orders.toLocaleString("en-US")} 单有效订单，退货率为 ${rate(row).toFixed(1)}%${change}。`,
  ];
  if (row.breakdown) {
    if (report || /按品类|拆分/.test(question)) lines.push(`按品类拆分\n${row.breakdown}`);
    lines.push(
      "服饰占退货量的 55%。建议先核对尺码表和商品描述，再按渠道比较两期退货原因。份额本身不能证明上涨原因。",
    );
  } else {
    lines.push("月度样例没有品类明细。请补充明细和上期同口径数据，再判断原因。");
  }
  if (report)
    lines.push(
      "统计口径\n本地样例经营台账，退货率按当期退货单数除以有效订单数计算，尚未核对实际业务记录。",
    );
  return lines.join("\n\n");
}

function suppliedLedger(text: string) {
  const rows = text
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter(Boolean);
  const start = rows.findIndex((line) =>
    /^(?:门店|渠道|品类|区域)[,，\t]有效订单数?[,，\t]退货单数?$/.test(line),
  );
  if (start < 0) return;
  const totals = { orders: 0, returns: 0 };
  const groups = new Map<string, typeof totals>();
  for (const [index, line] of rows.slice(start + 1).entries()) {
    const fields = line.split(/[,，\t]/).map((v) => v.trim());
    const name = fields[0];
    const orders = Number(fields[1]);
    const returned = Number(fields[2]);
    if (
      fields.length !== 3 ||
      !name ||
      !fields.slice(1).every((v) => /^\d{1,12}$/.test(v)) ||
      returned > orders ||
      !Number.isSafeInteger(totals.orders + orders)
    ) {
      return `第 ${index + 1} 条数据无效。请检查三列是否完整、数量是否为非负整数、退货单是否超过有效订单。未生成汇总。`;
    }
    totals.orders += orders;
    totals.returns += returned;
    const row = groups.get(name) ?? { orders: 0, returns: 0 };
    row.orders += orders;
    row.returns += returned;
    groups.set(name, row);
  }
  if (!totals.orders) return "没有可计算的有效订单，请核对本次提供的台账。";
  const format = (row: typeof totals) =>
    `${row.returns} / ${row.orders}，退货率 ${row.orders ? `${rate(row).toFixed(2)}%` : "不适用"}`;
  return [
    `合计 ${format(totals)}。`,
    ...Array.from(groups, ([name, row]) => `${name} ${format(row)}`),
    "按本次消息中的退货单数合计除以有效订单数合计计算。",
  ].join("\n");
}

// Replayed notifications are one payment. Distinct successful payments on one order need human review.
function paymentReview(text: string) {
  const rows = text
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter(Boolean);
  const header = rows.findIndex((row) => /^订单号[,，\t]支付流水号[,，\t]支付状态$/.test(row));
  if (header < 0) return;
  const payments = new Map<string, { order: string; status: string }>();
  const orders = new Map<string, string[]>();
  for (const [i, row] of rows.slice(header + 1).entries()) {
    const fields = row.split(/[,，\t]/).map((value) => value.trim());
    const [order, payment, status] = fields;
    if (
      fields.length !== 3 ||
      !order ||
      !payment ||
      !status ||
      ![order, payment].every((id) => /^[a-zA-Z0-9_-]{1,64}$/.test(id)) ||
      !["成功", "失败", "已撤销"].includes(status)
    )
      return `第 ${i + 1} 条流水无效。请核对订单号、支付流水号与支付状态（成功、失败或已撤销）。未生成清单。`;
    const prior = payments.get(payment);
    if (prior) {
      if (prior.order !== order || prior.status !== status)
        return `流水 ${payment} 的订单或状态不一致。请先确认最终记录，未生成清单。`;
      continue;
    }
    payments.set(payment, { order, status });
    if (status !== "成功") continue;
    const ids = orders.get(order) ?? [];
    ids.push(payment);
    orders.set(order, ids);
  }
  if (!payments.size) return "未提供支付流水，请补充记录。";
  const review = [...orders].filter(([, ids]) => ids.length > 1);
  return [
    `去重后 ${payments.size} 条流水，${review.length} 笔订单有多条成功支付记录。`,
    ...review.map(([order, ids]) => `待复核订单 ${order} · 成功流水 ${ids.join("、")}`),
    "已合并同一流水的重复通知，排除失败和已撤销记录。请核对拆分支付与实际扣款，未执行退款。",
  ].join("\n");
}

type Question = Pick<TurnInput, "activationId" | "session" | "context">;

function advice(question: string, { context, session }: Question, report: boolean) {
  const { task, memberRole } = context;
  if (task && /进度|进展|状态/.test(question)) {
    return `「${task.title}」当前状态为 ${task.status}。${task.handoffProgress || task.completionCriteria || "请补充验收条件。"}`;
  }
  if (/退货|退款|退单/.test(question)) return returnsAnalysis(question, report);
  if (/键盘|无障碍/.test(question))
    return "用 Tab 定位星标，再用 Enter 和空格分别切换。取消后核对焦点、读屏提示和刷新结果。";
  if (/收藏|星标|偏好服务/.test(question)) {
    if (/接口|偏好服务/.test(question))
      return "需先核对偏好接口是否保存排序。建议按用户和工作空间保存有序的 Bot ID，验证取消收藏后刷新不会恢复。";
    if (/跨.*空间|共享/.test(question))
      return "建议收藏仅在当前工作空间生效。跨空间同步可能暴露受限 Bot 名称，切换空间时应重新按权限加载。";
    return "在 Bot 名称旁加星标，支持收藏、取消和拖拽排序。请覆盖重复点击、刷新后保留和不同账号隔离。";
  }
  if (/数据库|索引/.test(question))
    return "先确认事务、峰值写入和典型查询，再用 PostgreSQL 验证索引和查询计划。请提供数据量、读写比例和延迟目标。";
  if (/本地设备|Cimi Code|本地开发/i.test(question))
    return "请核对设备、项目目录和允许的操作。设备离线时暂停依赖该设备的步骤。未访问本地文件。";
  if (/你好|在吗|擅长|介绍|可以做什么/.test(question))
    return `你好，我是${session.memberDisplayName}。${memberRole?.responsibility || "请告诉我希望分析的问题。"}`;
  if (/评审|方案|设计/.test(question))
    return "先明确使用者、目标和权限边界，再对照用户完成步骤与实现成本评审方案。分歧需留给负责人确认。";
  if (/日报|周报|月报|报表/.test(question))
    return "按统计期列出结论、环比变化和异常，附核对过的来源与待确认事项。";
  if (task)
    return `任务为「${task.title}」。${task.completionCriteria ? `验收条件为${task.completionCriteria.replace(/[。.!！]+$/u, "")}。` : "请补充验收条件。"}当前尚无可核验的交付记录。`;
  return `关于「${question.slice(0, 60)}」，请说明要核对的范围和可用材料。`;
}

// Draft trials take only the supplied rows, with no session, task or illustrative ledger.
export function calculateLedger(text: string) {
  return paymentReview(text) ?? suppliedLedger(text);
}

function readQuestion(input: Question) {
  const { context, session, activationId } = input;
  const refs = new Set(context.triggers.filter((t) => t.refType === "MESSAGE").map((t) => t.refId));
  const messages = context.deltaMessages.filter((m) => refs.has(m.messageId));
  const task = context.task;
  const taskScope = task && [task.title, task.description].join(" ").trim();
  const steering = context.triggers.find((t) => t.triggerType === "STEER")?.summary;
  const current =
    steering ||
    messages
      .map((m) => m.text)
      .join("\n")
      .trim() ||
    (!refs.size &&
      (taskScope || context.deltaMessages.findLast((m) => m.senderType === "HUMAN")?.text));
  if (!current) throw new TurnError("MISSING_INPUT", "未找到可读取的触发消息或任务目标。");
  const calculated = calculateLedger(current);
  if (calculated)
    return `${calculated}\n\n消息内台账 · ${session.memberDisplayName} · 执行 ${activationId.slice(0, 8)}`;
  return { current, task, session, activationId, refs, taskScope, messages, context };
}

export function teamsAnswer(input: Question) {
  const query = readQuestion(input);
  if (typeof query === "string") return query;
  const { task, current, activationId, session } = query;
  const modes: Record<string, string> = {
    LEADER: "Leader 协调",
    SELF_ORGANIZED: "成员自主分工",
    ROUNDTABLE: "专家圆桌",
    SWARM: "Swarm 自主协作",
    AUTO: "自动选择",
  };
  const mode = task && modes[task.coordination];
  const details = task
    ? `任务「${task.title}」当前状态为 ${task.status}。${mode ? `本阶段协作方式为${mode}。` : ""}${task.handoffProgress || task.completionCriteria || ""}`
    : /退货|退单/.test(current)
      ? "请粘贴带表头的台账。首行为「门店,有效订单,退货单」，下一行开始填写数据。"
      : /支付|对账/.test(current)
        ? "请粘贴带表头的流水。首行为「订单号,支付流水号,支付状态」，下一行开始填写数据。"
        : "当前只启用了 Teams 内置的数据核对与任务查询。可提交退货台账或支付流水，其他请求需要团队成员处理。";
  return `${details}\n\n${session.memberDisplayName} · Teams 服务 · 执行 ${activationId.slice(0, 8)}`;
}

export function localAnswer(input: Question) {
  const query = readQuestion(input);
  if (typeof query === "string") return query;
  const { current, task, session, activationId, refs, taskScope, messages, context } = query;
  const report =
    /报告|一页|原因分析|归因分析/.test(current) ||
    Boolean(!messages.length && task && /报告/.test(task.completionCriteria));
  const prior = context.deltaMessages.findLast(
    (m) => !refs.has(m.messageId) && m.senderType === "AGENT",
  )?.text;
  const topic = taskScope || prior || context.latestSummary?.summaryText;
  const question =
    topic && /报告|一页|按品类|拆分|继续/.test(current) && !/退货|收藏|数据库/.test(current)
      ? `${current} ${topic}`
      : current;
  const lines = [];
  if (report) lines.push(`## ${(task?.title || current).slice(0, 60)} · 分析报告`);
  lines.push(advice(question, input, report));
  if (/发送|发给|推送|每周一/.test(current)) lines.push("未发送外部消息，也未启用自动化。");
  lines.push(`本地样例 · ${session.memberDisplayName} · 执行 ${activationId.slice(0, 8)}`);
  return lines.join("\n\n");
}

function builtin(kind: "local" | "teams", answer: (input: Question) => string): ExecutionDriver {
  return {
    kind,
    async execute(input) {
      await input.ready(`${kind}-${input.session.memberSessionId}`);
      const text = answer(input);
      for (const chunk of text.match(/.{1,48}/gsu) ?? []) {
        input.emit({ $case: "textDelta", value: { text: chunk } });
      }
      return {
        model: kind === "teams" ? "teams-calculator" : "cimi-local-v5",
        inputTokens: 0n,
        outputTokens: 0n,
        cachedTokens: 0n,
      };
    },
  };
}

export const localDriver = builtin("local", localAnswer);
export const teamsDriver = builtin("teams", teamsAnswer);
