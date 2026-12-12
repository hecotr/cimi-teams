package com.cimi.teams.workspace.api;

/**
 * 产物版本发布结果 DTO（{@code phase1-api.md §10.3}）。
 *
 * @param artifact 产物主体（含最新版本号）
 * @param version 本次发布或幂等命中的产物版本
 */
public record PublishArtifactResultDto(ArtifactDto artifact, ArtifactVersionDto version) {}
