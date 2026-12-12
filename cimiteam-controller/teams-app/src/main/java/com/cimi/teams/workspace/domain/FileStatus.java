package com.cimi.teams.workspace.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 文件上传与就绪状态枚举（{@code phase1-db-schema.md §13.1}）。 */
public enum FileStatus {

  /** 预签名上传中。 */
  UPLOADING,

  /** 校验完成已就绪。 */
  READY,

  /** 上传或校验失败。 */
  FAILED;

  /**
   * 按编码解析文件状态（忽略大小写）。
   *
   * @param code 状态编码
   * @return 对应的 {@link FileStatus}
   * @throws BizException 编码非法时抛出 {@code COMMON_4000}
   */
  public static FileStatus fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "文件状态不能为空");
    }
    try {
      return FileStatus.valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "非法的文件状态: " + code);
    }
  }
}
