import React, { useEffect, useRef } from 'react'
import { createPortal } from 'react-dom'
import { X } from 'lucide-react'
import { IconBtn } from './ui.jsx'

export function Sheet({ title, children, onClose, footer, width = 500 }) {
  const ref = useRef()
  const closeRef = useRef(onClose)
  closeRef.current = onClose
  useEffect(() => {
    const prev = document.activeElement
    const pane = ref.current
    if (!pane.contains(prev)) pane.focus()
    const key = (e) => {
      if (document.querySelector('.dialog-backdrop,dialog[open]') || !pane.contains(document.activeElement))
        return
      if (e.key === 'Escape') {
        e.stopPropagation()
        closeRef.current()
      }
      if (e.key !== 'Tab') return
      const controls = [
        ...pane.querySelectorAll('button:not(:disabled),select,input,textarea,a[href],[tabindex="0"]'),
      ].filter((x) => x.getClientRects().length)
      if (!controls.length) return
      if (e.shiftKey && controls[0] === document.activeElement) {
        e.preventDefault()
        controls.at(-1).focus()
      }
      if (!e.shiftKey && controls.at(-1) === document.activeElement) {
        e.preventDefault()
        controls[0].focus()
      }
    }
    document.addEventListener('keydown', key, true)
    return () => {
      document.removeEventListener('keydown', key, true)
      prev?.focus?.()
    }
  }, [])
  return createPortal(
    <div
      className="wk-sheet-wrap"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) onClose()
      }}
    >
      <section
        className="wk-sheet"
        style={{ width }}
        ref={ref}
        tabIndex={-1}
        role="dialog"
        aria-label={title}
        aria-modal="true"
      >
        <header className="between">
          <h2>{title}</h2>
          <IconBtn label="关闭" icon={X} onClick={onClose} />
        </header>
        <div className="wk-sheet-body">{children}</div>
        {footer && <footer className="row wrap">{footer}</footer>}
      </section>
    </div>,
    document.body,
  )
}

export function Inline({ title, children, onClose, footer }) {
  const ref = useRef()
  useEffect(() => {
    ref.current?.scrollIntoView({ block: 'nearest' })
  }, [])
  return (
    <div className="stack wk-inline" ref={ref}>
      <header className="between">
        <h3>{title}</h3>
        <IconBtn label="关闭" icon={X} onClick={onClose} />
      </header>
      {children}
      {footer && <footer className="row wrap">{footer}</footer>}
    </div>
  )
}
