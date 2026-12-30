import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { execFileSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import {
  readFile,
  writeFile,
  rename,
  appendFile,
  mkdir,
  readdir,
} from "node:fs/promises";
import { setTimeout as sleep } from "node:timers/promises";
import { launch } from "../browser.mjs";
import { origin, results, api, fixture, serviceFetch } from "./session.mjs";
import { observe } from "./observe.mjs";
import { verifySubmission } from "./submission.mjs";

assert.equal(origin, "https://127.0.0.1:5444");
assert.equal(process.env.CIMI_URL, origin);
assert.equal(process.env.CIMI_TRACE, "1");
const batch = Date.now().toString(36);
const trace = results + "observations/channel-ui.jsonl";
await mkdir(results + "archive", { recursive: true });
for (const old of [
  trace,
  ...(await readdir(results))
    .filter((x) => /^channel-ui[.-]/.test(x))
    .map((x) => results + x),
])
  await rename(
    old,
    results + "archive/" + batch + "-" + old.split("/").at(-1),
  ).catch((e) => {
    if (e.code !== "ENOENT") throw e;
  });
const browser = await launch();
const output = results + "channel-ui";
const report = {
  pass: false,
  batch,
  origin,
  at: new Date().toISOString(),
  checks: [],
  errors: [],
  requests: [],
};
async function log(...args) {
  console.log(...args);
  await appendFile(
    output + ".log",
    new Date().toISOString() + " " + args.join(" ") + "\n",
  );
}
const persist = () =>
  writeFile(output + ".json", JSON.stringify(report, null, 2) + "\n");
const btn = (p, name) => p.getByRole("button", { name, exact: true });
const modal = (p) => p.locator("dialog[open]").last();
const summary = (p) => p.locator(".team-switch summary");
const projects = (p) => api(p, "/projects");
const build = async (p) =>
  createHash("sha256")
    .update(await (await p.request.get(origin + "/")).body())
    .digest("hex");
async function confirmRead(read, label) {
  for (let i = 0; i < 48; i++) {
    const result = await read();
    if (result) return result;
    await sleep(145);
  }
  throw Error("未读到 " + label);
}
async function action(p, method, pattern, click) {
  const [r] = await Promise.all([
    p.waitForResponse(
      (r) =>
        r.request().method() === method &&
        pattern.test(new URL(r.url()).pathname),
    ),
    click(),
  ]);
  const j = await r.json();
  assert.equal(j.code, "OK", method + " " + r.status() + " " + j.message);
  return j.data;
}
async function check(page, name, fn) {
  const row = { name, started: new Date().toISOString() };
  report.checks.push(row);
  await log("CHECK", name);
  try {
    row.evidence = await fn();
    row.pass = true;
    await log("PASS", name);
  } catch (e) {
    row.error = e.message.slice(0, 460);
    row.pass = false;
    await page
      .screenshot({ path: output + "-failed-" + report.checks.length + ".png" })
      .catch(() => {});
    throw e;
  } finally {
    row.finished = new Date().toISOString();
    await persist();
  }
}
async function login(role) {
  assert.ok(["channelqa" + batch].includes(role));
  const script = fileURLToPath(
    new URL("../../../../scripts/production/account.sh", import.meta.url),
  );
  execFileSync(
    "bash",
    [script, "acceptance", "add", role, "发布经理 " + batch],
    { stdio: "ignore" },
  );
  const p = await browser.newPage({
    viewport: { width: 1440, height: 940 },
    ignoreHTTPSErrors: true,
  });
  await observe(p, role, results);
  p.setDefaultTimeout(4000);
  p.on("pageerror", (e) => report.errors.push(e.message.slice(0, 140)));
  p.on("response", (r) => {
    const path = new URL(r.url()).pathname,
      method = r.request().method();
    if (path.startsWith("/api/v1/") && method !== "GET")
      report.requests.push({ role, path, method, status: r.status() });
  });
  await p.goto(origin + "/");
  await p.getByLabel("账号", { exact: true }).fill(role);
  const password = await readFile(
    new URL(
      "../../../../.trellis/.runtime/teams-acceptance/initial/" + role + ".txt",
      import.meta.url,
    ),
    "utf8",
  );
  await p.getByLabel("密码", { exact: true }).fill(password.trim());
  const [logged, me] = await Promise.all([
    p.waitForResponse((r) => r.url() === origin + "/auth/login"),
    p.waitForResponse((r) => r.url() === origin + "/api/v1/me"),
    btn(p, "登录").click(),
  ]);
  assert.equal(logged.status(), 303);
  const { data } = await me.json();
  assert.equal(data.username, role);
  assert.deepEqual(data.roles, ["USER"]);
  await p.locator(".main-area,.start-workbench").waitFor();
  return { p, id: data.id, name: data.displayName };
}
async function create(p, name) {
  const [res] = await Promise.all([
    p.waitForResponse(
      (r) =>
        r.request().method() === "POST" && r.url().endsWith("/api/v1/projects"),
    ),
    btn(p, "创建工作空间").click(),
  ]);
  assert.equal(res.status(), 200);
  const project = await confirmRead(
    async () => (await projects(p)).find((x) => x.name === name),
    "首个工作空间",
  );
  assert.equal(project.name, name);
  await summary(p).filter({ hasText: name }).waitFor();
  return project;
}

async function bootstrap(role, projectName) {
  const actor = await login(role);
  const { p } = actor;
  assert.deepEqual(await projects(p), []);
  await p.getByText("创建第一个工作空间").waitFor();
  const field = p.getByLabel("工作空间名称");
  await field.fill(" ");
  assert.ok(await btn(p, "创建工作空间").isDisabled());
  await field.fill(projectName);
  actor.first = await create(p, projectName);
  assert.equal(actor.first.ownerUserId, actor.id);
  return actor;
}
let p, team, channel, task, botName;
const role = "channelqa" + batch;
const title = "移动端发布小组 " + batch;
const taskTitle = "核验发版清单 " + batch;
const purpose = "逐项核对移动端发版前的签字与回滚说明";
const shot = async (name) => {
  const file = "channel-ui-" + name + ".png";
  await p.screenshot({ path: results + file, animations: "disabled" });
  (report.screenshots ??= []).push(file);
};
try {
  const actor = await bootstrap(role, "移动端发布 " + batch);
  p = actor.p;
  report.account = role;
  report.project = actor.first.id;
  report.build = await build(p);
  const project = actor.first;
  const base = "/projects/" + project.id;
  const post = (path, body) => api(p, path, "POST", body, { Origin: origin });
  const admin = fixture().users.owner;
  await post(base + "/members", {
    members: [{ userId: admin, role: "ADMIN" }],
  });
  let bot;
  try {
    const res = await serviceFetch("/api/v1/agents", "me", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        projectId: project.id,
        clientKey: "channelcalc",
        name: "发布核算员",
        personal: false,
        providerCode: "OPENCODE_ACP",
        model: "teams-calculator",
        instructions: "仅核算收到的明细",
        autoPostOutput: true,
      }),
    });
    const b = await res.json();
    assert.equal(b.code, "OK", b.message);
    bot = b.data;
  } finally {
    await api(p, base + "/members/" + admin, "DELETE", undefined, {
      Origin: origin,
    });
  }
  assert.ok(
    !(await api(p, base + "/members")).some(
      (m) => m.userId === admin && m.status === "ACTIVE",
    ),
  );
  report.preparation = {
    administrator: "仅以 API 创建本机核算 Bot 后移除",
    agent: bot.id,
  };
  await p.reload();
  const text = (value, r = p) => r.getByText(value, { exact: true });
  const input = p.getByLabel("输入消息", { exact: true });
  const drawer = p.locator(".chat-inspector");
  const pub = btn(p.locator(".team-threads"), "公共讨论");
  const msg = (id) => p.locator('[data-message="' + id + '"]');
  const history = async (id) =>
    (await api(p, "/conversations/" + id + "/messages")).items;
  const send = async (value) => {
    await input.fill(value);
    const row = await action(p, "POST", /\/messages$/, () =>
      btn(p, "发送消息").click(),
    );
    assert.equal(row.content.text, value);
    await msg(row.id).waitFor();
    return row;
  };
  await check(
    p,
    "新账号从空白建空间，收起、展开及进入 Teams 目录",
    async () => {
      await btn(p, "收起Teams").click();
      await btn(p, "展开Teams").click();
      await btn(p, "全部 Teams").click();
      await btn(p, "创建团队").waitFor();
      return { owner: actor.id, project: actor.first.id };
    },
  );
  await check(p, "空白配置拦截与成员检索，确认团队及公共频道归属", async () => {
    await btn(p, "创建团队").click();
    await btn(p, "预览配置").click();
    await p.getByRole("alert").filter({ hasText: "请填写名称" }).waitFor();
    await p.getByLabel("团队名称", { exact: true }).fill(title);
    await p.getByLabel("团队用途", { exact: true }).fill(purpose);
    const catalog = p.locator(".member-search");
    await btn(catalog, "Bot").click();
    const options = catalog.locator(".catalog-scroll button");
    botName = bot.name;
    await catalog
      .getByPlaceholder("搜索真人、Bot、Agent Hub 或本地能力")
      .fill(botName);
    await options.filter({ hasText: botName }).click();
    await catalog
      .locator(".selected-people")
      .getByText(botName)
      .first()
      .waitFor();
    await btn(p, "预览配置").click();
    await btn(p.locator("footer"), "返回修改").click();
    assert.equal(
      await p.getByLabel("团队用途", { exact: true }).inputValue(),
      purpose,
    );
    await btn(p, "预览配置").click();
    team = await action(p, "POST", /\/teams$/, () =>
      btn(p, "确认创建").click(),
    );
    report.setup = "UI";
    await pub.waitFor();
    assert.equal(team.name, title);
    assert.equal(team.projectId, actor.first.id);
    const roster = await api(p, "/teams/" + team.id + "/members");
    assert.ok(roster.some((x) => x.userId === actor.id));
    if (botName) assert.ok(roster.some((x) => x.memberType === "AGENT"));
    channel = (await api(p, "/conversations?type=TEAM_CHANNEL")).find(
      (x) => x.teamId === team.id && x.defaultChannel,
    ).id;
    await shot("created");
    return { team: team.id, channel, botName, members: roster.length };
  });
  await check(
    p,
    "公共讨论与空任务选择器，查看成员、添加成员后取消",
    async () => {
      assert.equal(await pub.getAttribute("aria-current"), "page");
      const picker = p.locator(".team-picker summary");
      await picker.click();
      await p.getByText(/还没有任务，先在公共讨论/).waitFor();
      await picker.press("Escape");
      await btn(p, "查看成员").click();
      await drawer.getByText(/固定成员/).waitFor();
      await btn(drawer, "添加成员").click();
      await drawer
        .getByPlaceholder("搜索成员或专业能力")
        .fill("不存在" + batch);
      await drawer.getByText(/没有匹配成员/).waitFor();
      await btn(drawer, "取消").click();
      await btn(drawer, "添加成员").waitFor();
      await shot("members");
      await btn(drawer, "关闭详情").click();
      await drawer.waitFor({ state: "hidden" });
      return {
        members: (await api(p, "/teams/" + team.id + "/members")).length,
      };
    },
  );
  await check(
    p,
    "协作详情的任务、已结束、进行中、资源、上下文、成果、动态",
    async () => {
      await btn(p, "协作详情").click();
      await btn(drawer, "查看已结束").click();
      await text("暂无已结束任务", drawer).waitFor();
      await btn(drawer, "查看进行中").click();
      await text("当前没有进行中的任务", drawer).waitFor();
      await btn(drawer, "资源").click();
      await text("团队资源", drawer).waitFor();
      await btn(drawer, "选择资料与工作对象").click();
      await btn(modal(p), "应用引用").click();
      await btn(drawer, "成果").click();
      await text("暂无成果", drawer).waitFor();
      await btn(drawer, "动态").click();
      await drawer.getByText(/只显示当前讨论/).waitFor();
      await btn(drawer, "任务").click();
      await shot("inspector");
      await btn(drawer, "关闭详情").click();
      return { tabs: ["任务", "资源", "成果", "动态"] };
    },
  );
  let first, reply;
  await check(
    p,
    "提及入口、清空内容、发送公共讨论并按消息编号回读",
    async () => {
      await btn(p, "提及成员").click();
      assert.equal(await input.inputValue(), "@");
      await input.fill("");
      first = await send("发布包已上传，请核对清单 " + batch);
      assert.equal(first.conversationId, channel);
      assert.equal(
        (await history(channel)).filter((x) => x.id === first.id).length,
        1,
      );
      return { channel, id: first.id };
    },
  );
  await check(p, "悬停消息工具并引用回复，刷新后保留引用原文", async () => {
    await msg(first.id).hover();
    await btn(msg(first.id), "引用").click();
    reply = await send("清单无误，发布前需要补齐回滚签字 " + batch);
    assert.equal(reply.content.quote, first.content.text);
    await p.reload();
    await msg(reply.id)
      .locator("blockquote")
      .filter({ hasText: first.content.text })
      .waitFor();
    assert.equal(
      (await history(channel)).find((x) => x.id === reply.id).content.quote,
      first.content.text,
    );
    await shot("quote");
    return { reply: reply.id, quote: first.id };
  });
  await check(
    p,
    "从公共讨论双击创建，回读唯一的待讨论任务、目标、条件与归属团队",
    async () => {
      await btn(p.locator(".chat-actions"), "创建任务").click();
      const sheet = p.locator(".wk-sheet");
      await btn(sheet, "先讨论").click();
      await sheet.getByLabel("任务目标", { exact: true }).fill(taskTitle);
      const criterion = "发版记录须包含测试及值班人员签字";
      await sheet.getByLabel("成功条件").fill(criterion);
      task = await action(p, "POST", /\/(tasks|messages:toTask)$/, () =>
        btn(sheet, "创建任务").dblclick({ delay: 35 }),
      );
      assert.equal(task.title, taskTitle);
      assert.equal(task.teamId, team.id);
      assert.equal(task.completionCriteria, criterion);
      assert.ok(task.conversationId);
      assert.notEqual(task.conversationId, channel);
      assert.equal((await api(p, "/tasks/" + task.id)).title, taskTitle);
      await p.locator(".task-intro").getByText(taskTitle).waitFor();
      const created = (await api(p, "/tasks?teamId=" + team.id)).filter(
        (row) => row.title === taskTitle,
      );
      assert.deepEqual(
        created.map((row) => row.id),
        [task.id],
      );
      return {
        task: task.id,
        tasksAfterDoubleClick: created.length,
        status: task.status,
        conversation: task.conversationId,
      };
    },
  );
  const side = p.locator(".side-threads");
  const taskMessage = "请把值班单放入签字归档目录 " + batch;
  await check(
    p,
    "任务会话发言，切换侧栏公共讨论后验证消息彼此隔离",
    async () => {
      const row = await send(taskMessage);
      assert.equal(row.conversationId, task.conversationId);
      assert.ok(
        (await history(task.conversationId)).some((x) => x.id === row.id),
      );
      assert.ok(
        !(await history(channel)).some(
          (x) => x.id === row.id || x.content.text === taskMessage,
        ),
      );
      await shot("task");
      await btn(side, "公共讨论").click();
      await msg(first.id).waitFor();
      assert.equal(await msg(row.id).count(), 0);
      return { taskMessage: row.id, channel };
    },
  );
  await check(
    p,
    "顶部任务切换、任务管理、收起再展开任务详情与公共讨论往返",
    async () => {
      await p.locator(".team-picker summary").click();
      await p
        .locator(".team-picker button")
        .filter({ hasText: taskTitle })
        .click();
      await text(taskMessage, p.locator(".thread")).waitFor();
      await btn(p, "任务管理").click();
      await btn(p, "收起任务详情").click();
      await btn(p, "显示任务详情").click();
      await btn(p, "收起任务详情").waitFor();
      await pub.click();
      await msg(reply.id).waitFor();
      await side.locator("button").filter({ hasText: taskTitle }).click();
      await text(taskMessage, p.locator(".thread")).waitFor();
      await p.reload();
      await text(taskMessage, p.locator(".thread")).waitFor();
      await pub.click();
      await msg(first.id).waitFor();
      return { task: task.id, reloaded: true };
    },
  );
  await check(
    p,
    "从团队详情进入任务再返回，成员行提及并进入 Bot 私聊",
    async () => {
      if (!(await drawer.isVisible())) await btn(p, "协作详情").click();
      await btn(drawer, "任务").click();
      await drawer
        .locator(".v5-work-row")
        .filter({ hasText: taskTitle })
        .click();
      await text(taskMessage, p.locator(".thread")).waitFor();
      await pub.click();
      await btn(p, "查看成员").click();
      await btn(drawer, "@").click();
      assert.equal((await input.inputValue()).trim(), "@" + botName);
      await input.fill("");
      await btn(drawer, "与" + botName + "私聊").click();
      await p.locator(".thread-title").waitFor();
      await p.locator(".chat-foot").filter({ hasText: "私有对话" }).waitFor();
      return { bot: bot.id, task: task.id };
    },
  );
  const secret = "发版预先核算 " + batch + "\n门店,有效订单,退货单\n北区,100,6";
  let privateMsg;
  await check(
    p,
    "私聊消息分享预览、取消及空摘要拦截，不产生频道消息",
    async () => {
      privateMsg = await send(secret);
      assert.notEqual(privateMsg.conversationId, channel);
      await msg(privateMsg.id).hover();
      await btn(msg(privateMsg.id), "分享到 Team").click();
      const d = modal(p);
      assert.equal(await d.locator("textarea").inputValue(), secret);
      await d.locator("textarea").fill(" ");
      assert.equal(await btn(d, "分享并开始讨论").isDisabled(), true);
      await btn(d, "取消").click();
      assert.ok(
        !(await history(channel)).some((x) => x.content.text === secret),
      );
      return {
        source: privateMsg.conversationId,
        privateMessage: privateMsg.id,
      };
    },
  );
  await check(
    p,
    "编辑分享摘要，核对发送目标，确认公共频道只收到一次摘要",
    async () => {
      const summaryText = "北区退货率 6%，请复核并签字 " + batch;
      await msg(privateMsg.id).hover();
      await btn(msg(privateMsg.id), "分享到 Team").click();
      const d = modal(p);
      assert.ok(
        (await d.locator("option:checked").innerText()).includes(title),
      );
      await d.locator("textarea").fill(summaryText);
      await shot("share");
      const sent = await action(p, "POST", /\/messages$/, () =>
        btn(d, "分享并开始讨论").click(),
      );
      assert.equal(sent.conversationId, channel);
      await msg(sent.id).waitFor();
      const rows = await history(channel);
      assert.equal(
        rows.filter((x) => x.content.text === summaryText).length,
        1,
      );
      assert.ok(!JSON.stringify(rows).includes("发版预先核算"));
      await shot("confirmed");
      return { channel, sent: sent.id, count: 1 };
    },
  );
  await check(
    p,
    "表单与消息转任务分别并发四次，唯一建单，核对回链和补充关联",
    () =>
      verifySubmission(p, {
        team,
        channel,
        actor,
        batch,
        first,
        reply,
        history,
      }),
  );
  assert.deepEqual(report.errors, []);
  assert.equal(report.build, await build(p));
  report.pass = true;
} catch (e) {
  report.error = e.message.slice(0, 550);
  await log("FAIL", report.error);
  if (p) await log("VIEW", (await p.locator("body").innerText()).slice(-750));
  process.exitCode = 1;
} finally {
  report.finished = new Date().toISOString();
  await persist();
  await log(
    "RESULT",
    report.pass,
    report.checks.length,
    report.at,
    report.finished,
  );
  await browser.close();
}
