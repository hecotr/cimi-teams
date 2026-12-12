package com.cimi.teams.platform.core.response;

import java.util.List;

/**
 * 游标分页响应结构（业务列表接口默认分页方式）。
 *
 * <p>严格对齐 {@code phase1-api.md §0.3}：{@code { "items": [...], "nextCursor": "eyJ...", "hasMore":
 * true }}。
 *
 * @param items 当前页数据列表（不可变）
 * @param nextCursor 下一页游标（无更多数据时可为 {@code null}）
 * @param hasMore 是否存在更多数据
 * @param <T> 列表元素类型
 */
public record CursorPageResponse<T>(List<T> items, String nextCursor, boolean hasMore) {

  /** 紧凑构造器：对 {@code items} 做不可变拷贝。 */
  public CursorPageResponse {
    items = items == null ? List.of() : List.copyOf(items);
  }

  /**
   * 创建游标分页响应。
   *
   * @param items 当前页元素
   * @param nextCursor 下一页游标
   * @param hasMore 是否有更多数据
   * @param <T> 元素类型
   * @return 游标分页响应对象
   */
  public static <T> CursorPageResponse<T> of(List<T> items, String nextCursor, boolean hasMore) {
    return new CursorPageResponse<>(items, nextCursor, hasMore);
  }

  /**
   * 创建空游标分页响应。
   *
   * @param <T> 元素类型
   * @return 空游标分页响应对象
   */
  public static <T> CursorPageResponse<T> empty() {
    return new CursorPageResponse<>(List.of(), null, false);
  }
}
