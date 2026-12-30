import React, { useEffect, useState } from 'react'
import { Btn } from '../ui'
import { go } from '../store'

export function ServiceStatus() {
  const [data, setData] = useState(null)
  const [error, setError] = useState('')
  const [revision, reload] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    setError('')
    setData(null)
    fetch('/auth/status', { signal: controller.signal, cache: 'no-store' })
      .then((response) => {
        if (!response.ok) throw Error(response.status === 401 ? '登录已过期，请重新登录' : '服务暂时不可用')
        return response.json()
      })
      .then(setData)
      .catch((e) => {
        if (!controller.signal.aborted) setError(e.message)
      })
    return () => controller.abort()
  }, [revision])
  return (
    <div className="adm-stack">
      <div className="between wrap">
        <h2>本机 Teams 服务</h2>
        <Btn onClick={() => reload((n) => n + 1)}>重新检查</Btn>
      </div>
      {error ? (
        <p role="alert">{error}</p>
      ) : !data ? (
        <p role="status">正在检查服务连接…</p>
      ) : (
        <div className="stack">
          <div className="adm-line">
            <strong>当前连接</strong>
            <span>
              {data.name} ·{' '}
              {data.mode === 'production' ? '独立实例' : data.mode === 'restore' ? '恢复演练' : '验收实例'}
            </span>
          </div>
          <div className="adm-line">
            <strong>Teams API</strong>
            <span>{data.health ? '可用' : '健康检查失败'}</span>
          </div>
          <div className="adm-line">
            <strong>执行服务</strong>
            <span>{data.worker ? '已连接' : '未收到近期心跳'}</span>
          </div>
          <div className="adm-line">
            <strong>最近心跳</strong>
            <span>{data.heartbeat ? new Date(data.heartbeat).toLocaleString('zh-CN') : '尚未收到'}</span>
          </div>
          <div className="adm-line">
            <strong>发布版本</strong>
            <span>{data.revision || '启动中'}</span>
          </div>
        </div>
      )}
      <p>内置执行服务可以核对消息中的退货台账、支付流水和任务状态。代码及文档由团队成员交付和复核。</p>
      <p className="notice">
        企业登录、外部模型、设备、知识库、Cimi Pack 和外部计费未接入。这里不会申请这些系统的访问权限。
      </p>
      <div className="row wrap">
        <Btn onClick={() => go('monitor')}>查看执行记录</Btn>
        <Btn onClick={() => go('permissions')}>查看授权</Btn>
      </div>
    </div>
  )
}
