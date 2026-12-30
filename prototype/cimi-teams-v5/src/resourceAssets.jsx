import { live, standalone } from './live/api'
import React, { useRef, useState } from 'react'
import {
  BookOpen,
  Braces,
  Check,
  ChevronRight,
  ArrowUpRight,
  FileText,
  Files,
  FolderClosed,
  FolderOpen,
  HardDrive,
  GitBranch,
  History,
  Link2,
  Lock,
  NotebookText,
  PenLine,
  Plug,
  Plus,
  ShieldCheck,
  Upload,
  Download,
  Unplug,
  FileCheck2,
  Workflow,
  Layers3,
  Trash2,
} from 'lucide-react'
import { useApp, getApp, commit, uid, now, go, ask, toast, canSeeTask, person } from './store.js'
import { Btn, Status, Page, Tabs, Empty, Search, Field } from './ui.jsx'
import { submitFile } from './work.jsx'
import { Text, Pick, Fold, ErrorText, Meta, useDraft, useGuard, searchable } from './resourceCommon.jsx'
import { revision, bump } from './resourceData.js'

import { today } from './workData.js'
import { TeamMemory, UseInTask, ResourcePane, sourceKinds, kindOf } from './assetsV5.jsx'

const typeIcons = { 知识: BookOpen, 经验: NotebookText, 指令: Braces, 技能: Layers3, 工具: Plug }
const types = [...sourceKinds, '经验', '指令', '技能']
const members = (t) =>
  [...t.rooms, ...t.bots].filter(
    (x) => x.status === '已启用' && (x.scope !== 'private' || x.createdBy === getApp().user.id),
  )
const scopeLabel = (t, x) => (x.roomId ? person(t, x.roomId).name : x.scope)
const grantOf = (t, x, user) =>
  t.grants?.find(
    (g) =>
      !g.taskId &&
      (g.assetId ? g.assetId === x.id && g.version === x.version : g.resource === x.title) &&
      g.subject === user.id,
  )
const localDown = (t, x) => kindOf(x) === '本地目录' && !t.localOnline
function formatVersion(v) {
  return 'v' + v.version + (v.updated ? ' · ' + v.updated : '')
}
const canRead = (t, x, u) =>
  x.taskId
    ? canSeeTask(t.tasks.find((y) => y.id === x.taskId))
    : x.roomId
      ? t.rooms.some((r) => r.id === x.roomId && r.members.includes(u.id))
      : x.scope === '私有'
        ? x.owner === u.id
        : x.scope === '工作空间'
function fileLink(name, href) {
  const a = document.createElement('a')
  a.href = href
  a.download = name
  a.click()
}
function download(x) {
  if (x.binary) return fileLink(x.title, x.binary)
  const url = URL.createObjectURL(new Blob([x.content], { type: 'text/plain;charset=utf-8' }))
  fileLink(x.title, url)
  setTimeout(() => URL.revokeObjectURL(url), 2000)
}

function FileEditor({ file, taskId, roomId, folder, scope, close, saved }) {
  const { t, user, admin, viewer } = useApp()
  const { write } = useGuard(t, admin, viewer)
  const [d, patch] = useDraft(
    file || {
      title: '',
      folder: folder || (taskId ? '任务文件' : roomId ? '小队资料' : '工作空间资料'),
      scope: taskId ? '任务' : roomId ? '小队' : scope || '工作空间',
      roomId: roomId || '',
      content: '',
      owner: user.id,
      taskId: taskId || '',
    },
  )
  const [error, err] = useState(''),
    [busy, setBusy] = useState(false),
    [merge, setMerge] = useState('')
  const rooms = t.rooms.filter((r) => r.members.includes(user.id) && r.status === '已启用')
  const target = d.roomId || d.scope
  const collision = t.files.find(
    (x) =>
      x.id !== d.id &&
      canRead(t, x, user) &&
      x.title === d.title.trim() &&
      x.folder === d.folder.trim() &&
      (x.taskId || '') === (taskId || '') &&
      (x.roomId || x.scope) === target,
  )
  const conflict = collision || (file && t.files.find((x) => x.id === file.id && x.version !== file.version))
  const read = async (f) => {
    if (!f) return
    if (f.size > 256 * 1024) {
      err('仅保存 256 KB 以内的文本、图片和 PDF 文件。')
      return
    }
    err('')
    setBusy(true)
    try {
      const binary = /^(image\/(png|jpeg|webp)|application\/pdf)$/.test(f.type)
      if (
        !binary &&
        !/^text\//.test(f.type) &&
        !/\.(md|txt|json|csv|log|js|ts|css|jsx|tsx|xml|yaml)$/i.test(f.name)
      )
        throw Error('该文件类型暂不能预览，请选择文本、PNG、JPEG、WebP 或 PDF。')
      const content = binary ? '' : await f.text()
      const data = binary
        ? await new Promise((res, rej) => {
            const reader = new FileReader()
            reader.onload = () => res(reader.result)
            reader.onerror = () => rej(Error('读取失败，请重新选择。'))
            reader.readAsDataURL(f)
          })
        : ''
      patch({ title: f.name, content, binary: data, mime: f.type })
      setMerge('')
    } catch (e) {
      err(e.message)
    } finally {
      setBusy(false)
    }
  }
  const save = () => {
    if (!write || busy) return
    if (!d.title.trim() || !d.folder.trim() || (!d.content.trim() && !d.binary))
      return err('文件名、目录和内容不能为空。')
    if (d.content.length > 262144) return err('内容超过存储上限。请缩减至 256 KB 以内。')
    if (conflict && !merge) return err('同名文件已有其他版本，请先确认如何处理。')
    const base = conflict || file
    if (base && !admin && base.owner !== user.id) return err('只有文件创建者或管理员可以保存新版本。')
    if (getApp().t.id !== t.id || getApp().user.id !== user.id)
      return err('工作空间或身份已变化，请重新打开文件。')
    const changed = {
      ...d,
      title: d.title.trim(),
      folder: d.folder.trim(),
      modifier: user.id,
      owner: base?.owner || user.id,
      updated: now(),
      id: base?.id || uid(),
    }
    const next = base ? revision(base, changed, now()) : { ...changed, history: [], version: '1.0' }
    const update = () => {
      commit(
        (t) => {
          if (base) t.files[t.files.findIndex((x) => x.id === base.id)] = next
          else t.files.unshift(next)
        },
        next.scope === '私有' ? '保存个人文件' : '保存文件版本 · ' + next.version,
      )
      saved(next)
    }
    if (!file && d.scope !== '私有')
      ask(
        '确认文件可见范围？',
        '保存后，' +
          (d.scope === '工作空间'
            ? '所有获准工作空间成员'
            : d.scope === '任务'
              ? '本任务的授权成员'
              : scopeLabel(t, d) + '成员') +
          '可查看并下载该文件。外部服务不会收到文件。',
        update,
        '确认保存',
      )
    else update()
  }
  return (
    <ResourcePane
      title={file ? '编辑文件' : '上传或新建文件'}
      onClose={close}
      footer={
        <>
          <Btn variant="ghost" onClick={close}>
            取消
          </Btn>
          <Btn variant="primary" disabled={!write || busy} onClick={save}>
            {busy ? '读取中' : file || merge ? '保存新版本' : '保存文件'}
          </Btn>
        </>
      }
    >
      <div className="stack">
        <Field label="从设备选择" hint={live ? "文本、图片或 PDF，上限 256 KB。保存后按所选范围共享。" : "文本、图片或 PDF，上限 256 KB。文件保存在本机浏览器。"}>
          <input type="file" onChange={(e) => read(e.target.files?.[0])} />
        </Field>
        <Text
          d={d}
          patch={(f) => {
            patch(f)
            setMerge('')
          }}
          k="title"
          label="文件名"
          placeholder="方案摘要.md"
        />
        <div className="grid2">
          <Text
            d={d}
            patch={(f) => {
              patch(f)
              setMerge('')
            }}
            k="folder"
            label="目录"
            maxLength={40}
          />
          {taskId || file || roomId ? (
            <Field label="可见范围">
              <input value={scopeLabel(t, d)} readOnly />
            </Field>
          ) : (
            <Pick
              d={{ target }}
              patch={({ target }) => {
                setMerge('')
                patch(
                  rooms.some((x) => x.id === target)
                    ? { roomId: target, scope: '小队' }
                    : { roomId: '', scope: target },
                )
              }}
              k="target"
              label="可见范围"
              items={['工作空间', '私有', ...rooms]}
            />
          )}
        </div>
        {!d.binary && (
          <Text
            d={d}
            patch={patch}
            k="content"
            label="文件内容"
            lines={6}
            placeholder="也可以直接在这里写入内容"
          />
        )}
        {conflict && (
          <div className="notice stack">
            <strong>同名冲突 · 当前版本 v{conflict.version}</strong>
            <div className="row wrap">
              <Btn size="sm" onClick={() => setMerge('replace')}>
                {merge === 'replace' ? '已选择保留上传内容' : '使用上传内容'}
              </Btn>
              {!d.binary && !conflict.binary && (
                <Btn
                  size="sm"
                  onClick={() => {
                    if (merge !== 'merge') patch({ content: conflict.content + '\n\n' + d.content })
                    setMerge('merge')
                  }}
                >
                  手工合并
                </Btn>
              )}
            </div>
            <p className="subtle">
              {merge === 'merge'
                ? '现有内容和上传内容均在编辑区，请整理后保存。'
                : '保存为新版本，原内容保留在历史中。'}
            </p>
          </div>
        )}
        <ErrorText value={error} />
      </div>
    </ResourcePane>
  )
}

function FileDetails({ file, close, edit }) {
  const { t, user, admin, viewer } = useApp()
  const { write } = useGuard(t, admin, viewer)
  const [version, select] = useState(file.version),
    [choice, choose] = useState(''),
    [error, err] = useState('')
  const all = [file, ...file.history],
    item = all.find((x) => x.version === version) || file
  const tasks = t.tasks.filter(
    (q) =>
      q.status === '执行中' &&
      canSeeTask(q) &&
      (!file.taskId || q.id === file.taskId) &&
      (q.owner === user.id || admin || (q.remoteId && person(t, q.executor).members?.includes(user.id))),
  )
  const dest = tasks.find((x) => x.id === choice)
  const upload = () => {
    if (!write || !dest || !canRead(t, item, user)) return
    ask(
      '提交候选成果？',
      '将「' +
        item.title +
        '」v' +
        item.version +
        ' 交给「' +
        dest.title +
        '」的任务成员。' + submissionNotice(dest),
      () => {
        let art
        commit((t) => {
          art = submitFile(t, dest.id, {
            title: item.title,
            content: item.content || (dest.remoteId ? '' : '附件引用 · ' + item.title + ' v' + item.version),
            binary: item.binary,
            mime: item.mime,
            type: item.binary ? '文件' : '文档',
            sourceFile: item.title + ' v' + item.version,
          })
        }, '提交文件复核')
        if (art) go('task', dest.id, 'verify')
        else err('未能提交，请核对任务状态、预算及权限。')
      },
      '提交复核',
    )
  }
  const saveRef = () => {
    ask(
      '将文件内容引用到工作空间知识？',
      '以当前版本内容建立一条知识引用，所有获准工作空间成员都可以查看。',
      () => {
        const id = uid()
        commit(
          (t) =>
            t.assets.unshift({
              id,
              title: item.title + ' · v' + item.version,
              type: '知识',
              scope: '工作空间',
              content: item.content,
              source: '工作区 · ' + item.folder,
              version: '1.0',
              updated: now(),
              status: '已发布',
              owner: user.id,
              bindings: [],
              history: [],
            }),
          '添加文件引用',
        )
        go('assets', id)
      },
      '创建引用',
    )
  }
  return (
    <ResourcePane
      title={file.title}
      onClose={close}
      footer={
        <>
          {write && (admin || file.owner === user.id) && (
            <Btn
              icon={PenLine}
              onClick={() => edit({ ...file, content: item.content, binary: item.binary, mime: item.mime })}
            >
              {item === file ? '编辑' : '从此版本编辑'}
            </Btn>
          )}
          <Btn icon={Download} onClick={() => download(item)}>
            下载
          </Btn>
          {write && tasks.length > 0 && (
            <Btn variant="primary" disabled={!dest} icon={FileCheck2} onClick={upload}>
              提交复核
            </Btn>
          )}
        </>
      }
    >
      <div className="stack">
        <div className="between wrap">
          <p className="subtle">
            {scopeLabel(t, file)} / {item.folder} · {person(t, item.modifier || item.owner).name} 修改
          </p>
          <select
            aria-label="文件版本"
            className="rs-compact"
            value={item.version}
            onChange={(e) => select(e.target.value)}
          >
            {all.map((x) => (
              <option key={x.version} value={x.version}>
                {formatVersion(x)}
              </option>
            ))}
          </select>
        </div>
        {item.binary ? (
          item.mime?.startsWith('image/') ? (
            <img className="rs-image" alt={item.title} src={item.binary} />
          ) : (
            <div className="notice">PDF 可下载到本机查看。</div>
          )
        ) : (
          <pre className="rs-preview">{item.content}</pre>
        )}
        {write && file.scope === '工作空间' && !item.binary && admin && (
          <div className="row">
            <Btn icon={Link2} variant="link" onClick={saveRef}>
              加入工作空间知识引用
            </Btn>
          </div>
        )}
        {write && (
          <Field
            label="发布成果"
            hint={
              tasks.length
                ? '只提交所选版本。任务成员可以查看提交内容，原目录权限不变。'
                : '仅可向有管理权限且执行中的任务提交。'
            }
          >
            <select value={choice} disabled={!tasks.length} onChange={(e) => choose(e.target.value)}>
              <option value="">{tasks.length ? '选择来源任务' : '暂无可用任务'}</option>
              {tasks.map((q) => (
                <option key={q.id} value={q.id}>
                  {q.title}
                </option>
              ))}
            </select>
          </Field>
        )}
        <ErrorText value={error} />
      </div>
    </ResourcePane>
  )
}

export function FilePanel({ taskId = '', roomId = '' }) {
  const { t, user, admin, viewer } = useApp(),
    { write } = useGuard(t, admin, viewer)
  const [folder, setFolder] = useState(''),
    [q, search] = useState(''),
    [adding, add] = useState(null),
    [selected, show] = useState('')
  if (
    (taskId && !canSeeTask(t.tasks.find((x) => x.id === taskId))) ||
    (roomId && !t.rooms.some((r) => r.id === roomId && r.members.includes(user.id)))
  )
    return <Empty title="无权查看该空间的文件" />
  const files = t.files.filter(
    (x) => (x.taskId || '') === taskId && (!roomId || x.roomId === roomId) && canRead(t, x, user),
  )
  const current = files.find((f) => f.id === selected)
  const folders = Array.from(new Set(files.map((x) => x.folder)))
  const rows = searchable(
    files.filter((x) => !folder || x.folder === folder),
    q,
    'title',
    'folder',
  )
  if (adding)
    return (
      <FileEditor
        file={adding.id ? adding : null}
        taskId={taskId}
        roomId={roomId}
        folder={folder}
        scope={folder === '我的文件' ? '私有' : '工作空间'}
        close={() => add(null)}
        saved={(f) => {
          setFolder('')
          search('')
          add(null)
          show(f.id)
        }}
      />
    )
  if (current) return <FileDetails file={current} close={() => show('')} edit={add} />
  return (
    <div className="stack rs-workspace">
      <div className="between wrap">
        <Search value={q} onChange={search} placeholder="搜索文件或目录" />
        {write && (
          <Btn icon={Upload} variant="primary" onClick={() => add({})}>
            上传文件
          </Btn>
        )}
      </div>
      <div className={taskId ? 'rs-task-files' : 'rs-workspace-body'}>
        {!taskId && (
          <div className="rs-tree">
            <button className={!folder ? 'rs-active' : ''} onClick={() => setFolder('')}>
              <Files size={16} />
              全部文件
            </button>
            {folders.map((name) => {
              const Icon = folder === name ? FolderOpen : FolderClosed
              return (
                <button
                  className={folder === name ? 'rs-active' : ''}
                  key={name}
                  onClick={() => setFolder(name)}
                >
                  <Icon size={16} />
                  <span className="truncate">{name}</span>
                </button>
              )
            })}
          </div>
        )}
        <div className="rs-list">
          {rows.map((f) => (
            <button key={f.id} className="rs-row rs-file" onClick={() => show(f.id)}>
              <span className="row rs-title">
                <FileText size={18} />
                <span className="grow">
                  <strong className="truncate">{f.title}</strong>
                  <span className="subtle truncate">
                    {f.folder} · v{f.version}
                  </span>
                </span>
              </span>
              <span className="row subtle">
                {f.scope === '私有' && <Lock size={14} />}
                {scopeLabel(t, f)}
              </span>
              <span className="rs-last subtle">{f.updated}</span>
              <ChevronRight className="muted" size={16} />
            </button>
          ))}
          {!rows.length && (
            <Empty
              icon={Files}
              title={q ? '未找到文件' : '这个空间还没有文件'}
              description={
                taskId
                  ? '添加的资料只对有权访问本任务的成员可见。'
                  : roomId
                    ? '上传后，获准的小队成员可以在此查看。'
                    : '上传时可选择工作空间、小队或私有范围。'
              }
            />
          )}
        </div>
      </div>
    </div>
  )
}

function AssetEditor({ item, type, close }) {
  const { t, user, admin } = useApp()
  const [d, patch] = useDraft(
    item || {
      title: '',
      type: type || '知识库',
      owner: user.id,
      source: '工作空间资料',
      scope: '工作空间',
      content: '',
      bindings: [],
      expiry: '',
    },
  )
  const [error, err] = useState('')
  const category = item ? kindOf(item) : d.type
  const categoryType = ['数据连接', '本地目录'].includes(category)
    ? '工具'
    : sourceKinds.includes(category)
      ? '知识'
      : category
  const save = (status) => {
    if (!d.title.trim() || !d.content.trim() || !d.source.trim()) return err('请填写名称、内容和来源。')
    if (t.assets.some((x) => x.id !== d.id && x.title === d.title.trim()))
      return err('名称与已有资源相同，请在原条目上编辑版本或修改名称。')
    if (d.type === '指令' && /(忽略.*权限|跳过.*审核|所有.*凭证|无需.*批准)/.test(d.content))
      return err('与工作空间授权规则冲突。指令不能绕过权限或审核。')
    if (status === '已发布' && !admin) return err('仅管理员可以发布，请先提交审核。')
    const payload = {
      ...d,
      category,
      type: categoryType,
      title: d.title.trim(),
      status,
      updated: now(),
      modifier: user.id,
    }
    const next = item
      ? revision(item, payload, now())
      : { ...payload, id: uid(), version: status === '已发布' ? '1.0' : '0.1', history: [] }
    const update = () => {
      commit(
        (t) => {
          if (item) t.assets[t.assets.findIndex((x) => x.id === item.id)] = next
          else t.assets.unshift(next)
        },
        next.title + ' · ' + next.status,
      )
      close()
      go('assets', next.id)
    }
    if (status === '已发布')
      ask(
        '发布到工作空间？',
        '工作空间成员可查看此版本，已绑定的 ' +
          next.bindings.length +
          ' 个对象将在新工作中引用。授权范围保持不变。',
        update,
        '发布',
      )
    else update()
  }
  return (
    <ResourcePane
      title={item ? '修订资源' : '新增资源'}
      onClose={close}
      footer={
        <>
          <Btn onClick={close} variant="ghost">
            取消
          </Btn>
          {admin && d.type !== '经验' && <Btn onClick={() => save('草稿')}>保存草稿</Btn>}
          <Btn variant="primary" onClick={() => save(admin && d.type !== '经验' ? '已发布' : '待审核')}>
            {admin && d.type !== '经验' ? '确认发布' : '提交审核'}
          </Btn>
        </>
      }
    >
      <div className="stack">
        <div className="grid2">
          <Text d={d} patch={patch} k="title" label="名称" maxLength={60} />
          <Pick
            d={{ ...d, type: category }}
            patch={patch}
            k="type"
            label="类型"
            disabled={!!item}
            items={types}
          />
        </div>
        <Text d={d} patch={patch} k="source" label="来源" placeholder="任务、文档链接或规则出处" />
        <Text
          d={d}
          patch={patch}
          k="content"
          lines={6}
          label={d.type === '经验' ? '可复用的结论' : '内容与适用条件'}
          placeholder="记录获准共享的内容，移除个人或受限资料。"
        />
        {d.type === '指令' && (
          <div>
            <Btn
              variant="link"
              onClick={() =>
                patch({
                  content:
                    '执行目标为“' +
                    (d.content || d.title || '核对交付物') +
                    '”。仅使用已授权资料，标注证据和未解决问题，交由独立成员复核。',
                })
              }
            >
              按当前描述生成指令
            </Btn>
          </div>
        )}
        {d.type === '经验' && <Text d={d} patch={patch} k="expiry" type="date" label="有效期至（可选）" />}
        <p className="subtle">
          发布后工作空间成员可见以上内容。仅填写可共享的资料或摘要，不会读取真实目录、仓库和连接。请勿填写密钥。
        </p>
        <ErrorText value={error} />
      </div>
    </ResourcePane>
  )
}

function AssetDetails({ x, close, edit }) {
  const { t, user, admin, viewer } = useApp()
  const { manage, write } = useGuard(t, admin, viewer)
  const [bindTo, bind] = useState(''),
    [selected, select] = useState('')
  const old = x.history?.find((h) => h.version === selected)
  const target = old || x,
    grant = grantOf(t, x, user)
  const connected = grant?.status === '已授权' && !localDown(t, x) && x.status === '已发布'
  const bindings = [
    ...new Set([
      ...(x.bindings || []),
      ...members(t)
        .filter((m) => m.access?.includes(x.id))
        .map((m) => m.id),
    ]),
  ].filter((id) => members(t).some((m) => m.id === id))
  const changeStatus = (status, action) => {
    ask(
      action + '「' + x.title + '」？',
      status === '已发布'
        ? '工作空间成员将在新的工作中使用此版本。'
        : '后续工作不能再引用这一版，既有引用与历史记录保留。',
      () => {
        commit(
          (t) =>
            Object.assign(
              t.assets.find((a) => a.id === x.id),
              { status, updated: now(), reviewer: user.id },
            ),
          action + ' · ' + x.title,
        )
      },
      action,
      status !== '已发布',
    )
  }
  const toggle = (id, remove) => {
    const entity = person(t, id)
    ask(
      remove ? '解除绑定？' : '绑定到「' + entity.name + '」？',
      '变更仅作用于之后启动的工作。' +
        (x.type === '工具' ? '使用工具时仍需单独授权。' : '原有任务保留配置快照。'),
      () => {
        commit(
          (t) => {
            const a = t.assets.find((a) => a.id === x.id)
            a.bindings = remove ? a.bindings.filter((i) => i !== id) : [...a.bindings, id]
            entity.access = remove
              ? (entity.access || []).filter((k) => k !== x.id)
              : [...new Set([...(entity.access || []), x.id])]
            if (a.type === '技能')
              entity.skills = remove
                ? (entity.skills || []).filter((k) => k !== a.title)
                : [...new Set([...(entity.skills || []), a.title])]
            entity.assetIds = remove
              ? (entity.assetIds || []).filter((k) => k !== x.id)
              : [...new Set([...(entity.assetIds || []), x.id])]
          },
          (remove ? '解除资源绑定' : '绑定资源') + ' · ' + x.title + ' / ' + entity.name,
        )
        bind('')
      },
      remove ? '解除绑定' : '确认绑定',
    )
  }
  const request = () =>
    ask(
      '申请只读访问？',
      '为当前身份申请「' + x.title + ' v' + x.version + '」的会话只读权限。待管理员批准后生效。',
      () => {
        commit(
          (t) =>
            t.grants.unshift({
              id: uid(),
              subject: user.id,
              assetId: x.id,
              version: x.version,
              resource: x.title,
              scope: 'A1 · 只读',
              updated: now(),
              status: '待审批',
              until: '本次会话',
            }),
          '申请工具授权 · ' + x.title,
        )
      },
      '提交申请',
    )
  const rollback = () =>
    ask(
      '恢复为 v' + old.version + ' 的内容？',
      '会创建 v' + bump(x.version) + '，沿用现有绑定，原版本继续保留。',
      () => {
        commit(
          (t) =>
            Object.assign(
              t.assets.find((a) => a.id === x.id),
              revision(
                x,
                { content: old.content, source: old.source, status: '已发布', reviewer: user.id },
                now(),
              ),
            ),
          '回滚资源 · ' + x.title,
        )
        select('')
      },
      '确认恢复',
    )
  const visible = x.status === '已发布'
  return (
    <ResourcePane
      title={x.title}
      onClose={close}
      footer={
        <>
          {old && manage ? (
            <Btn icon={History} onClick={rollback}>
              恢复此版本
            </Btn>
          ) : (
            !old && (
              <>
                {manage && visible && (
                  <Btn
                    variant="ghost"
                    onClick={() =>
                      changeStatus(
                        x.type === '经验' ? '已过期' : '已停用',
                        x.type === '经验' ? '标记过期' : '停用',
                      )
                    }
                  >
                    {x.type === '经验' ? '标记过期' : '停用'}
                  </Btn>
                )}
                {manage && x.status === '待审核' && (
                  <Btn onClick={() => changeStatus('已拒绝', '拒绝')}>拒绝</Btn>
                )}
                {write && (manage || x.owner === user.id) && (
                  <Btn icon={PenLine} onClick={() => edit(x)}>
                    修订
                  </Btn>
                )}
                {manage && !visible && (
                  <Btn
                    variant="primary"
                    onClick={() => changeStatus('已发布', x.status === '待审核' ? '批准发布' : '发布')}
                  >
                    {x.status === '待审核' ? '批准发布' : '发布'}
                  </Btn>
                )}
              </>
            )
          )}
          {!manage && !write && <Btn onClick={close}>关闭</Btn>}
        </>
      }
    >
      <div className="stack">
        <div className="between wrap">
          <span className="row">
            {kindOf(x)}
            <Status value={target.status} />
          </span>
          <select
            className="rs-compact"
            aria-label="版本"
            value={selected}
            onChange={(e) => select(e.target.value)}
          >
            <option value="">{formatVersion(x)}</option>
            {x.history?.map((h) => (
              <option key={h.version} value={h.version}>
                {formatVersion(h)}
              </option>
            ))}
          </select>
        </div>
        <Meta
          items={[
            ['来源', target.source],
            ['可见范围', target.scope],
            ['负责人', person(t, target.owner).name],
            ...(target.expiry ? [['有效期', target.expiry]] : []),
            ...(target.reviewer ? [['处理人', person(t, target.reviewer).name]] : []),
          ]}
        />
        <div className={old ? 'grid2' : ''}>
          {old && (
            <div>
              <p className="subtle">当前版本</p>
              <p className="rs-preview">{x.content}</p>
            </div>
          )}
          <div>
            {old && <p className="subtle">历史版本</p>}
            <p className="rs-preview">{target.content}</p>
          </div>
        </div>
        <UseInTask key={target.version} resource={x} version={target} />
        {x.type === '工具' && !old && (
          <div className="notice stack">
            <div className="between">
              <strong>{standalone ? '外部工具未接入' : localDown(t, x) ? '本地离线' : connected ? '可用 · 模拟' : '未连接'}</strong>
              <span className="subtle">
                {grant?.status || '未授权'} · {grant?.until || '等待申请'}
              </span>
            </div>
            <div className="row wrap">
              {!standalone && write && visible && !['待审批', '已授权'].includes(grant?.status) && (
                <Btn size="sm" icon={ShieldCheck} onClick={request}>
                  申请只读权限
                </Btn>
              )}
              <Btn size="sm" onClick={() => go('permissions')}>
                管理授权
              </Btn>
              <Btn size="sm" onClick={() => go('environments')}>
                查看环境
              </Btn>
            </div>
          </div>
        )}
        {!old && (
          <>
            <div className="stack">
              <strong>引用关系</strong>
              {bindings.length ? (
                bindings.map((id) => (
                  <div className="between" key={id}>
                    <span>{person(t, id).name}</span>
                    {manage && (
                      <Btn variant="link" size="sm" onClick={() => toggle(id, true)}>
                        解除绑定
                      </Btn>
                    )}
                  </div>
                ))
              ) : (
                <span className="subtle">暂无可见的绑定关系</span>
              )}
              {manage && visible && (
                <div className="row">
                  <select
                    className="grow"
                    aria-label="绑定到成员"
                    value={bindTo}
                    onChange={(e) => bind(e.target.value)}
                  >
                    <option value="">选择 Bot 或团队</option>
                    {members(t)
                      .filter((m) => !bindings.includes(m.id))
                      .map((m) => (
                        <option value={m.id} key={m.id}>
                          {m.name}
                        </option>
                      ))}
                  </select>
                  <Btn disabled={!bindTo} onClick={() => toggle(bindTo, false)}>
                    绑定
                  </Btn>
                </div>
              )}
            </div>
            {x.type === '经验' && write && (manage || x.owner === user.id) && (
              <Fold title="撤回与删除请求">
                <div className="row wrap">
                  <Btn onClick={() => changeStatus('已撤回', '撤回')}>撤回经验</Btn>
                  <Btn onClick={() => changeStatus('申请删除', '申请删除')}>申请删除</Btn>
                </div>
              </Fold>
            )}
          </>
        )}
      </div>
    </ResourcePane>
  )
}

const tabs = ['全部资源', '文件', '团队记忆', '可复用能力']
export function Assets() {
  const { t, id, user, admin, viewer } = useApp(),
    { write } = useGuard(t, admin, viewer)
  const available = t.assets.filter(
    (a) => canRead(t, a, user) && (admin || a.owner === user.id || a.status === '已发布'),
  )
  const fromRoute = available.find((a) => a.id === id)
  const [tab, setTab] = useState(id === 'files' ? '文件' : id === 'memory' ? '团队记忆' : '全部资源')
  const [q, search] = useState(''),
    [selected, show] = useState(fromRoute?.id || ''),
    [editor, edit] = useState(null),
    [kind, filter] = useState(''),
    [scope, setScope] = useState('')
  const current = available.find((x) => x.id === selected)
  const skills = tab === '可复用能力'
  const categories = skills ? ['指令', '技能', '经验'] : sourceKinds
  const rooms = t.rooms.filter((r) => r.members.includes(user.id))
  const selectedRoom = rooms.find((r) => r.id === scope)
  const scoped = available.filter((a) => {
    if (skills && !categories.includes(kindOf(a))) return false
    if (!scope) return true
    return scope === 'mine'
      ? a.owner === user.id
      : !!selectedRoom &&
          (selectedRoom.access?.includes(a.id) ||
            selectedRoom.assetIds?.includes(a.id) ||
            a.bindings?.includes(scope) ||
            a.roomId === scope)
  })
  const rows = searchable(
    scoped.filter((x) => !kind || kindOf(x) === kind),
    q,
    'title',
    'source',
    'content',
    'type',
    'category',
  )
  const close = () => {
    show('')
    edit(null)
    if (fromRoute) go('assets')
  }
  const panel = !!(current || editor)
  return (
    <Page
      className="av5-page"
      title="资源"
      desc="查看可用资料、连接与团队经验。加入任务时可指定具体版本。"
      actions={
        <div className="row wrap">
          <Btn icon={Workflow} onClick={() => go('policies')}>
            协作流程
          </Btn>
          {write && !['文件', '团队记忆'].includes(tab) && (
            <Btn icon={Plus} variant="primary" onClick={() => edit({})}>
              新增资源
            </Btn>
          )}
        </div>
      }
    >
      <div className="between wrap rs-tools">
        <Tabs
          value={tab}
          onChange={(v) => {
            if (v === tab) return
            setTab(v)
            search('')
            filter('')
            setScope('')
            show('')
            edit(null)
          }}
          items={tabs}
        />
        {!['文件', '团队记忆'].includes(tab) && (
          <Search placeholder="搜索名称、来源或内容" value={q} onChange={search} />
        )}
      </div>
      {tab === '文件' ? (
        <FilePanel />
      ) : tab === '团队记忆' ? (
        <TeamMemory />
      ) : (
        <div className={'av5-layout' + (panel ? ' av5-open' : '')}>
          <section className="stack av5-library">
            <div className="av5-filters">
              <div className="row wrap">
                {['', ...categories].map((value) => (
                  <button
                    key={value}
                    type="button"
                    aria-pressed={kind === value}
                    onClick={() => {
                      filter(value)
                      show('')
                      edit(null)
                    }}
                  >
                    {value || '全部'}{' '}
                    <span>{value ? scoped.filter((a) => kindOf(a) === value).length : scoped.length}</span>
                  </button>
                ))}
              </div>
              <select
                aria-label="资源归属"
                value={scope}
                onChange={(e) => {
                  setScope(e.target.value)
                  show('')
                  edit(null)
                }}
              >
                <option value="">全部可见</option>
                <option value="mine">我维护的</option>
                {rooms.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.name}
                  </option>
                ))}
              </select>
            </div>
            <div className="rs-list">
              <div className="rs-row rs-asset rs-head">
                <span>名称与来源</span>
                <span>类型</span>
                <span>最近更新</span>
                <span>状态</span>
                <span />
              </div>
              {rows.map((x) => {
                const category = kindOf(x)
                const Icon =
                  { 代码库: GitBranch, 文档: FileText, 本地目录: HardDrive }[category] ||
                  typeIcons[x.type] ||
                  FileText
                return (
                  <button
                    className="rs-row rs-asset"
                    aria-pressed={selected === x.id}
                    onClick={() => {
                      show(x.id)
                      edit(null)
                    }}
                    key={x.id}
                  >
                    <span className="row rs-title">
                      <span className="rs-sigil" data-kind={category}>
                        <Icon size={18} />
                      </span>
                      <span className="grow">
                        <strong className="truncate">{x.title}</strong>
                        <span className="subtle truncate">
                          {x.source} · v{x.version}
                        </span>
                      </span>
                    </span>
                    <span className="rs-kind">{category}</span>
                    <span className="rs-last subtle">{x.updated}</span>
                    <Status
                      value={
                        x.status !== '已发布'
                          ? x.status
                          : x.expiry && x.expiry < today()
                            ? '已过期'
                            : x.type === '工具'
                              ? localDown(t, x)
                                ? '离线'
                                : grantOf(t, x, user)?.status || '待授权'
                              : x.status
                      }
                    />
                    <ChevronRight size={16} className="muted" />
                  </button>
                )
              })}
              {!rows.length && (
                <Empty
                  icon={BookOpen}
                  title={q ? '没有匹配的资源' : '暂无可见资源'}
                  description={scope && '检查所选团队或筛选范围。'}
                >
                  {q && <Btn onClick={() => search('')}>清除搜索</Btn>}
                </Empty>
              )}
            </div>
          </section>
          {current && !editor && <AssetDetails key={current.id} x={current} close={close} edit={edit} />}
          {editor && (
            <AssetEditor
              item={editor.id ? editor : null}
              type={kind || (skills ? '指令' : '知识库')}
              close={() => edit(null)}
            />
          )}
        </div>
      )}
    </Page>
  )
}

function submissionNotice(task) {
  return task.remoteId
    ? '请确认剩余工作步骤均已完成。提交后将锁定本版，交由负责人验收。'
    : '该任务的工作步骤将结束并转入复核，验收后才正式交付。'
}
