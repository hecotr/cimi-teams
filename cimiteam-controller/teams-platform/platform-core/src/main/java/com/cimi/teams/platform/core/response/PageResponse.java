package com.cimi.teams.platform.core.response;

import java.util.List;

/**
 * 页码分页响应结构（主要用于管理后台）。
 *
 * <p>严格对齐 {@code phase1-api.md §0.3}：{@code { "items": [...], "total": 123, "page": 1, "size": 20
 * }}。
 *
 * @param items 当前页数据列表（不可变）
 * @param total 总记录数（大于等于 0）
 * @param page 当前页码（从 1 开始）
 * @param size 每页大小（大于等于 1）
 * @param <T> 列表元素类型
 */
public record PageResponse<T>(List<T> items, long total, int page, int size) {

  /** 最小合法页码。 */
  public static final int MIN_PAGE = 1;

  /** 最小合法每页大小。 */
  public static final int MIN_SIZE = 1;

  /** 紧凑构造器：校验分页参数并对 {@code items} 做不可变拷贝。 */
  public PageResponse {
    if (total < 0) {
      throw new IllegalArgumentException("total must be >= 0");
    }
    if (page < MIN_PAGE) {
      throw new IllegalArgumentException("page must be >= 1");
    }
    if (size < MIN_SIZE) {
      throw new IllegalArgumentException("size must be >= 1");
    }
    items = items == null ? List.of() : List.copyOf(items);
  }

  /**
   * 创建页码分页响应。
   *
   * @param items 当前页元素
   * @param total 总记录数
   * @param page 当前页码（从 1 开始）
   * @param size 每页大小
   * @param <T> 元素类型
   * @return 分页响应对象
   */
  public static <T> PageResponse<T> of(List<T> items, long total, int page, int size) {
    return new PageResponse<>(items, total, page, size);
  }

  /**
   * 创建空页码分页响应。
   *
   * @param page 当前页码（从 1 开始）
   * @param size 每页大小
   * @param <T> 元素类型
   * @return 空分页响应对象
   */
  public static <T> PageResponse<T> empty(int page, int size) {
    return new PageResponse<>(List.of(), 0L, page, size);
  }

  /**
   * 计算总页数。
   *
   * @return 总页数，总记录数为 0 时返回 0
   */
  public long totalPages() {
    if (total == 0L) {
      return 0L;
    }
    return (total + size - 1L) / size;
  }
}
