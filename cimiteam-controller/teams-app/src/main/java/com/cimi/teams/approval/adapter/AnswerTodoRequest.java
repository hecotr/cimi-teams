package com.cimi.teams.approval.adapter;

/**
 * 回答 Agent 提问请求体（{@code POST /api/v1/todos/{id}:answer}，TD-004）。
 *
 * @param answer 答复内容（必填）
 * @param via 处理入口（{@code WORKBENCH}/{@code IM_CARD}/{@code PACK}）
 * @param expectedVersion 可选乐观锁预期版本号
 */
public record AnswerTodoRequest(String answer, String via, Integer expectedVersion) {}
