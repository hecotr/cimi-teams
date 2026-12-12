package com.cimi.teams.platform.core.id;

import java.util.UUID;

/**
 * 全局唯一 ID 生成器。
 *
 * <p>生成 32 位小写无横线十六进制 UUID（匹配 {@code ^[0-9a-f]{32}$}），与 MyBatis-Plus {@code ASSIGN_UUID}
 * 及一期接口约定保持一致。由于 UUID 无序，业务排序与分页应使用 {@code create_time} 或会话内 {@code seq}。
 */
public final class IdGenerator {

  /** 标准 ID 长度（32 位十六进制字符）。 */
  public static final int ID_LENGTH = 32;

  private static final char[] HEX_DIGITS = "0123456789abcdef".toCharArray();
  private static final int NIBBLES_PER_LONG = 16;
  private static final int NIBBLE_BITS = 4;
  private static final int NIBBLE_MASK = 0x0F;

  private IdGenerator() {
    throw new UnsupportedOperationException("Utility class cannot be instantiated");
  }

  /**
   * 生成一个新的 32 位小写无横线十六进制 ID。
   *
   * @return 32 位小写十六进制字符串
   */
  public static String nextId() {
    UUID uuid = UUID.randomUUID();
    char[] chars = new char[ID_LENGTH];
    writeHex(uuid.getMostSignificantBits(), chars, 0);
    writeHex(uuid.getLeastSignificantBits(), chars, NIBBLES_PER_LONG);
    return new String(chars);
  }

  /**
   * 校验给定字符串是否为合法的 32 位小写十六进制 ID。
   *
   * @param id 待校验的 ID 字符串
   * @return 合法返回 {@code true}，否则返回 {@code false}
   */
  public static boolean isValidId(String id) {
    if (id == null || id.length() != ID_LENGTH) {
      return false;
    }
    for (int i = 0; i < ID_LENGTH; i++) {
      char c = id.charAt(i);
      boolean isDigit = c >= '0' && c <= '9';
      boolean isLowerHex = c >= 'a' && c <= 'f';
      if (!isDigit && !isLowerHex) {
        return false;
      }
    }
    return true;
  }

  private static void writeHex(long value, char[] dest, int offset) {
    for (int i = NIBBLES_PER_LONG - 1; i >= 0; i--) {
      dest[offset + i] = HEX_DIGITS[(int) (value & NIBBLE_MASK)];
      value >>>= NIBBLE_BITS;
    }
  }
}
