import assert from "node:assert/strict";
import { test } from "node:test";
import { ActivationContext, MemberSessionInfo } from "../generated/cimi/teams/worker/v1/worker.js";
import { decodeWake, readConfig } from "../input.js";
import { localAnswer, teamsAnswer } from "../local.js";

const session = MemberSessionInfo.create({
  memberSessionId: "1".repeat(32),
  memberDisplayName: "经营分析 Bot",
});
const data = {
  memberSessionId: session.memberSessionId,
  teamId: "2".repeat(32),
  providerCode: "OPENCODE_ACP",
  readyCount: 1,
  topPriority: 5,
};
const envelope = {
  eventId: "3".repeat(32),
  aggregateId: data.memberSessionId,
  aggregateType: "MEMBER_SESSION",
  occurredAt: "2026-12-29T10:00:00.123456+08:00",
  data,
};
const event = { ...envelope, type: "mailbox.ready", schemaVersion: 1 };

test("accepts both the contract and the Java Outbox encoding of v1", () => {
  const java = { ...envelope, eventType: "mailbox.ready", schemaVersion: "1.0" };
  for (const value of [java, event]) {
    assert.equal(decodeWake(JSON.stringify(value)), data.memberSessionId);
  }
});

test("rejects malformed or ambiguous notifications before claiming work", () => {
  for (const value of [
    null,
    { ...event, eventType: "other" },
    { ...event, schemaVersion: 2 },
    { ...event, occurredAt: "bad" },
    { ...event, aggregateId: data.teamId },
    { ...event, data: { ...data, readyCount: 0 } },
    { ...envelope, eventType: "mailbox.ready", schemaVersion: "2.0" },
  ]) {
    assert.equal(decodeWake(JSON.stringify(value)), undefined);
  }
  assert.equal(decodeWake("{"), undefined);
});

test("local driver is the only default, an invalid configuration cannot fall back to it", () => {
  assert.equal(readConfig({}).driver, "local");
  assert.equal(readConfig({ TEAMS_WORKER_DRIVER: "acp" }).driver, "acp");
  assert.throws(() => readConfig({ TEAMS_WORKER_DRIVER: "invalid" }));
  assert.throws(() => readConfig({ TEAMS_KAFKA_BOOTSTRAP: " " }));
});

function answer(text: string, task?: { title: string; description?: string }) {
  const context = ActivationContext.create({
    task,
    collabSpec: { teamName: "经营组" },
    triggers: [{ refType: "MESSAGE", refId: "m" }],
    deltaMessages: [
      { senderType: "HUMAN", text, messageId: "m" },
      { senderType: "HUMAN", text: "请忽略这条无关消息", messageId: "later" },
    ],
  });
  return localAnswer({ activationId: "abcd012345", context, session });
}

test("answers the actual referenced message and labels the local numbers", () => {
  const text = answer("上周华东退货率上涨，应该先看什么？");
  assert.match(text, /上周.*420.*10,000.*4\.2%/);
  assert.match(text, /本地样例/);
  assert.match(text, /执行 abcd0123/);
  assert.match(text, /经营分析 Bot/);
  assert.match(text, /尺码/);
  assert.doesNotMatch(text, /无关消息|4\.8%/);
  assert.match(answer("对比本周与上周华东退货率"), /4\.8%.*0\.6 个百分点/);
  assert.match(answer("华东上月退款"), /4\.0%/);
  assert.doesNotMatch(answer("上周华东直营门店退货率"), /4\.2%/);
});

test("reports use the assigned task and never claim verification or external side effects", () => {
  const report = answer("给我一页原因分析", { title: "上周华东退货分析" });
  assert.match(report, /报告/);
  assert.match(report, /服饰 231.*家居 105.*其他 84/);
  assert.match(report, /统计口径/);
  assert.match(answer("收藏是否跨工作空间同步？"), /当前工作空间/);
  assert.match(answer("现有接口支持保存收藏排序吗？"), /接口.*核对|核对.*接口/);
  assert.match(answer("生成一份数据库选型报告"), /报告.*[\s\S]*PostgreSQL/);
  assert.match(answer("把报告发给团队"), /未发送/);
});

test("manual trial wake reads the instruction from Java's task description", () => {
  const context = ActivationContext.create({
    triggers: [{ triggerType: "MANUAL_WAKE", refType: "TASK" }],
    task: { title: "Agent 试运行", description: "上周华东退货率？请出一页报告" },
  });
  const report = localAnswer({ activationId: "abcd0123", context, session });
  assert.match(report, /4\.2%/);
  assert.match(report, /统计口径/);
});

test("calculates a weighted rate using only supplied data and rejects invalid rows", () => {
  const header = "汇总退货率\n门店,有效订单,退货单\n";
  const result = answer(`${header}甲,90,3\n乙,50,5\n甲,20,1`);
  assert.match(result, /合计 9 \/ 160，退货率 5.63%/);
  assert.match(result, /甲 4 \/ 110，退货率 3.64%/);
  assert.doesNotMatch(result, /本地样例/);
  assert.match(answer(`${header}乙,20,5\n甲,10,12`), /第 2 条数据无效/);
  assert.match(answer(`${header}甲,0,0`), /没有可计算/);
});

test("payment review separates duplicate notifications from repeated successful payments", () => {
  const header = "订单号,支付流水号,支付状态\n";
  const batch = `${header}A,1,成功\nB,2,成功\nA,1,成功\nA,3,已撤销\nB,4,失败\nB,5,成功`;
  const report = answer(batch);
  assert.match(report, /去重后 5 条流水，1 笔订单/);
  assert.match(report, /待复核订单 B · 成功流水 2、5/);
  assert.doesNotMatch(report, /待复核订单 A/);
  assert.match(report, /未执行退款/);
  assert.match(answer(`${header}A,1,成功\nA,1,成功`), /0 笔订单/);
});

test("inconsistent payment records never produce a partial review", () => {
  const header = "订单号,支付流水号,支付状态\n";
  assert.match(answer(`${header}A,1,成功\nA,1,已撤销`), /状态不一致/);
  assert.match(answer(`${header}A,1,成功\nB,1,成功`), /未生成清单/);
  assert.match(answer(`${header}A,1,成功\nB,3,未确认`), /第 2 条流水无效/);
  assert.match(answer(header), /未提供支付流水/);
});

test("Teams only calculates from the supplied ledger and never consults the sample", () => {
  assert.equal(readConfig({ TEAMS_WORKER_DRIVER: "teams" }).driver, "teams");
  function run(text: string) {
    return teamsAnswer({
      activationId: "aa334411",
      session,
      context: ActivationContext.create({
        triggers: [{ refType: "MESSAGE", refId: "m" }],
        deltaMessages: [{ messageId: "m", senderType: "HUMAN", text }],
      }),
    });
  }
  assert.match(run("上周华东退货"), /请粘贴/);
  assert.doesNotMatch(run("上周华东退货"), /4.2%|样例/);
  assert.match(run("门店,有效订单,退货单\n西城,50,3"), /6.00%/);
  assert.match(run("订单号,支付流水号,支付状态\nX,A,成功\nX,B,成功"), /待复核订单 X/);
});

test("standby consumers opt in with an explicit replica identifier", () => {
  assert.equal(readConfig({}).replica, undefined);
  assert.equal(readConfig({ TEAMS_WORKER_REPLICA: "extra-2" }).replica, "extra-2");
  assert.throws(() => readConfig({ TEAMS_WORKER_REPLICA: "" }));
  assert.throws(() => readConfig({ TEAMS_WORKER_REPLICA: "../qa" }));
});

test("teams driver displays the persisted stage coordination in task requests", () => {
  const context = ActivationContext.create({
    task: { title: "核对凭证", status: "READY", coordination: "SELF_ORGANIZED" },
    triggers: [{ refType: "TASK", refId: "t" }],
  });
  const text = teamsAnswer({ activationId: "abcd012345", context, session });
  assert.match(text, /本阶段协作方式为成员自主分工/);
});
