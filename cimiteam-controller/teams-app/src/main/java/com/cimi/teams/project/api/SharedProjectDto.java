package com.cimi.teams.project.api;

/** 组织中非成员可见的工作空间目录。 */
public record SharedProjectDto(String id, String name, String description, boolean requested) {}
