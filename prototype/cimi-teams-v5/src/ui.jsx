import React, { useLayoutEffect, useRef, useEffect } from 'react'
import { X, Search as SearchIcon, Inbox } from 'lucide-react'
import { useApp, person, answer, go } from './store'
import { Figure } from './art'

export function Avatar({ id, size = 28, item: given, type: givenType }) {
  const { t } = useApp()
  const item = given || person(t, id)
  const type =
    givenType ||
    (t.members.some((m) => m.id === item.id)
      ? 'member'
      : t.rooms.some((m) => m.id === item.id)
        ? 'room'
        : 'bot')
  return (
    <span className="avatar" title={item.name} style={{ width: size, height: size }}>
      <Figure item={item} type={type} size={size} />
    </span>
  )
}
export function Avatars({ ids = [], max = 4, size = 26 }) {
  return (
    <div className="avatars">
      {ids.slice(0, max).map((m) => (
        <Avatar key={m} id={m} size={size} />
      ))}
      {ids.length > max && <span style={{ width: size, height: size }}>+{ids.length - max}</span>}
    </div>
  )
}
export function Status({ value = '', children, className = '', attention = false }) {
  const label = value || children || '未知'
  const problem = /失败|阻塞|离线|不可用|异常|拒绝|禁用|错误|未通过|超限|不通过|驳回|过期/.test(label)
  return (
    <span
      className={['status', problem && 'status-problem', attention && 'status-attention', className]
        .filter(Boolean)
        .join(' ')}
    >
      {label}
    </span>
  )
}
export function Btn({
  icon: Icon,
  variant = 'default',
  size = '',
  type = 'button',
  className = '',
  children,
  ...rest
}) {
  return (
    <button
      type={type}
      className={['btn', 'btn-' + variant, size === 'sm' ? 'btn-sm' : '', className].join(' ')}
      {...rest}
    >
      {Icon && <Icon size={size === 'sm' ? 15 : 16} />}
      {children}
    </button>
  )
}
export function IconBtn({ icon: Icon, label, className = '', size = 17, ...props }) {
  return (
    <button type="button" className={'icon-btn ' + className} title={label} aria-label={label} {...props}>
      <Icon size={size} />
    </button>
  )
}
export function Empty({ title = '暂无内容', description, icon: Icon = Inbox, children }) {
  return (
    <div className="empty">
      <Icon size={32} strokeWidth={1.45} />
      <h3>{title}</h3>
      {description && <p>{description}</p>}
      {children}
    </div>
  )
}
export function Tabs({ value, onChange, items, className = '' }) {
  return (
    <div className={'tabs ' + className}>
      {items.map((x) => {
        const key = typeof x === 'string' ? x : x.value
        return (
          <button
            key={key}
            type="button"
            className={key === value ? 'is-active' : ''}
            aria-pressed={key === value}
            onClick={() => onChange(key)}
          >
            {typeof x === 'string' ? x : x.label}
          </button>
        )
      })}
    </div>
  )
}
export function Field({ label, hint, children, className = '' }) {
  return (
    <label className={'field ' + className}>
      <span>{label}</span>
      {children}
      {hint && <small>{hint}</small>}
    </label>
  )
}
export function Search({ value, onChange, placeholder = '搜索', className = '', ...props }) {
  return (
    <div className={'search-input ' + className}>
      <SearchIcon size={16} />
      <input
        value={value}
        aria-label={placeholder}
        onChange={(e) => onChange(e.target.value)}
        placeholder={placeholder}
        {...props}
      />
      {value && <IconBtn icon={X} label="清空" onClick={() => onChange('')} />}
    </div>
  )
}
export function Page({ title, desc, actions, children, className = '' }) {
  return (
    <div className={'scroll-page ' + className}>
      <div className="page-body stack">
        {(title || actions) && (
          <header className="page-heading between wrap">
            <div className="grow">
              <h1>{title}</h1>
              {desc && <p className="muted">{desc}</p>}
            </div>
            <div className="row wrap">{actions}</div>
          </header>
        )}
        {children}
      </div>
    </div>
  )
}
export function Dialog({ title, onClose, width = 560, footer, children, className = '' }) {
  const ref = useRef(null),
    { alertText } = useApp(),
    down = useRef(false)
  useLayoutEffect(() => {
    const el = ref.current,
      prev = document.activeElement
    el.showModal()
    const f = el.querySelector('input[autofocus],textarea[autofocus],[data-focus]')
    if (f) f.focus()
    return () => {
      el.close()
      if (prev?.isConnected) prev.focus({ preventScroll: true })
    }
  }, [])
  return (
    <dialog
      aria-label={typeof title === 'string' ? title : '详细信息'}
      ref={ref}
      style={{ width }}
      className={'dialog ' + className}
      onCancel={(e) => {
        e.preventDefault()
        onClose?.()
      }}
      onMouseDown={(e) => (down.current = e.target === ref.current)}
      onClick={(e) => {
        if (e.target === ref.current && down.current) onClose?.()
      }}
    >
      <div className="dialog-head between">
        <h2>{title}</h2>
        <IconBtn icon={X} label="关闭" onClick={onClose} />
      </div>
      <div className="dialog-body">{children}</div>
      {footer && <div className="dialog-actions">{footer}</div>}
      {alertText && (
        <div className="toast" role="status">
          {alertText}
        </div>
      )}
    </dialog>
  )
}
export function Confirmation() {
  const { confirmBox: c } = useApp()
  if (!c) return null
  return (
    <Dialog
      title={c.title}
      width={430}
      onClose={() => answer(false)}
      footer={
        <>
          <Btn onClick={() => answer(false)}>取消</Btn>
          <Btn variant={c.danger ? 'danger' : 'primary'} onClick={() => answer(true)}>
            {c.actionText}
          </Btn>
        </>
      }
    >
      <div style={{ whiteSpace: 'pre-line', lineHeight: 1.8, color: 'var(--text)' }}>{c.description}</div>
    </Dialog>
  )
}
export function Picker({
  label,
  icon: Icon,
  children,
  align = 'left',
  up = false,
  small = false,
  className = '',
}) {
  const box = useRef(null)
  useEffect(() => {
    const close = (e) => {
      if (!box.current?.contains(e.target) || e.key === 'Escape') box.current?.removeAttribute('open')
    }
    document.addEventListener('pointerdown', close)
    document.addEventListener('keydown', close)
    return () => {
      document.removeEventListener('pointerdown', close)
      document.removeEventListener('keydown', close)
    }
  }, [])
  return (
    <details ref={box} className={'picker ' + className}>
      <summary
        aria-label={typeof label === 'string' ? label : undefined}
        title={typeof label === 'string' ? label : undefined}
        className={small ? 'icon-btn' : 'row'}
      >
        {Icon ? <Icon size={17} /> : null}
        {!small && label}
      </summary>
      <div
        className={'popover stack ' + align + (up ? ' up' : '')}
        onClick={(e) => {
          if (e.target.closest('button')) box.current.open = false
        }}
      >
        {children}
      </div>
    </details>
  )
}
export function Member({ id, size = 20 }) {
  const { t } = useApp()
  return (
    <span className="row">
      <Avatar id={id} size={size} />
      <span className="truncate">{person(t, id).name}</span>
    </span>
  )
}
export function TaskTabs() {
  const { page } = useApp()
  return (
    <Tabs
      value={page}
      items={[
        { label: '任务中心', value: 'tasks' },
        { label: '待我处理', value: 'attention' },
        { label: '自动化', value: 'routines' },
      ]}
      onChange={(value) => go(value)}
      className="task-v5-tabs"
    />
  )
}
