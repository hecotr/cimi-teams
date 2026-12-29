import React, { useState, useLayoutEffect, useRef } from 'react'
import { Btn, Field, Avatar } from './ui.jsx'
import { person } from './store.js'
import { ArrowLeft, AlertCircle, ChevronRight } from 'lucide-react'

export function useDraft(value) {
  const [d, set] = useState(() => ({ ...value }))
  return [d, (fields) => set((prev) => ({ ...prev, ...fields }))]
}
export function Text({ d, patch, k, label, hint, lines, type = 'text', ...props }) {
  const Element = lines ? 'textarea' : 'input'
  return (
    <Field label={label} hint={hint}>
      <Element
        {...props}
        type={lines ? undefined : type}
        rows={lines}
        value={d[k] ?? ''}
        onChange={(e) => patch({ [k]: e.target.value })}
      />
    </Field>
  )
}
export function Pick({ d, patch, k, label, items, hint, ...props }) {
  return (
    <Field label={label} hint={hint}>
      <select {...props} value={d[k] ?? ''} onChange={(e) => patch({ [k]: e.target.value })}>
        {items.map((v) =>
          typeof v === 'string' ? (
            <option key={v}>{v}</option>
          ) : (
            <option key={v.id} value={v.id}>
              {v.name || v.title}
            </option>
          ),
        )}
      </select>
    </Field>
  )
}
export function Fold({ title, children, open }) {
  return (
    <details className="rs-fold" open={open}>
      <summary>
        <ChevronRight size={15} />
        {title}
      </summary>
      <div className="stack">{children}</div>
    </details>
  )
}
export function ErrorText({ value }) {
  const ref = useRef(null)
  useLayoutEffect(() => {
    if (value) ref.current?.scrollIntoView({ block: 'nearest' })
  }, [value])
  return value ? (
    <p role="alert" className="rs-error" ref={ref}>
      <AlertCircle size={15} />
      {value}
    </p>
  ) : null
}
export function Owner({ t, id }) {
  return (
    <span className="row rs-owner">
      <Avatar id={id} size={24} />
      <span className="truncate">{person(t, id).name}</span>
    </span>
  )
}
export function Meta({ items }) {
  return (
    <dl className="rs-meta">
      {items.map(([k, v]) => (
        <React.Fragment key={k}>
          <dt>{k}</dt>
          <dd>{v}</dd>
        </React.Fragment>
      ))}
    </dl>
  )
}
export function Back({ children, onClick }) {
  return (
    <Btn icon={ArrowLeft} size="sm" variant="ghost" onClick={onClick}>
      {children}
    </Btn>
  )
}
export function useGuard(team, admin, viewer) {
  const active = team.status === '已启用'
  return {
    active,
    write: active && !viewer,
    manage: active && admin,
    reason: !active
      ? '工作空间未启用，当前仅可查看。'
      : viewer
        ? '当前为只读身份，无法修改。'
        : !admin
          ? '需要负责人或管理员权限。'
          : '',
  }
}
export const searchable = (list, q, ...keys) =>
  list.filter(
    (x) =>
      !q.trim() ||
      keys.some((k) =>
        String(x[k] || '')
          .toLowerCase()
          .includes(q.trim().toLowerCase()),
      ),
  )
export const validNumber = (x, min = 1, max = 1e7) =>
  String(x).trim() !== '' && Number.isInteger(+x) && +x >= min && +x <= max
