package com.cimi.teams.platform.core.id;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** {@link IdGenerator} 单元测试。 */
class IdGeneratorTest {

  private static final Pattern LOWERCASE_HEX_32 = Pattern.compile("^[0-9a-f]{32}$");
  private static final int BATCH_SIZE = 1000;

  @Test
  void nextIdShouldReturn32CharLowercaseHexWithoutDashes() {
    String id = IdGenerator.nextId();
    assertThat(id).matches(LOWERCASE_HEX_32);
    assertThat(IdGenerator.isValidId(id)).isTrue();
  }

  @Test
  void nextIdShouldBeUniqueAcrossBatch() {
    Set<String> ids = new HashSet<>(BATCH_SIZE);
    for (int i = 0; i < BATCH_SIZE; i++) {
      String id = IdGenerator.nextId();
      assertThat(IdGenerator.isValidId(id)).isTrue();
      ids.add(id);
    }
    assertThat(ids).hasSize(BATCH_SIZE);
  }

  @Test
  void isValidIdShouldRejectInvalidInputs() {
    assertThat(IdGenerator.isValidId(null)).isFalse();
    assertThat(IdGenerator.isValidId("")).isFalse();
    assertThat(IdGenerator.isValidId("3f2b9c0e8d7a4e1f9b6c5a4d3e2f1a0")).isFalse();
    assertThat(IdGenerator.isValidId("3f2b9c0e8d7a4e1f9b6c5a4d3e2f1a0bb")).isFalse();
    assertThat(IdGenerator.isValidId("3F2B9C0E8D7A4E1F9B6C5A4D3E2F1A0B")).isFalse();
    assertThat(IdGenerator.isValidId("3f2b9c0e-8d7a-4e1f-9b6c-5a4d3e2f1a0b")).isFalse();
    assertThat(IdGenerator.isValidId("3f2b9c0e8d7a4e1f9b6c5a4d3e2f1a0g")).isFalse();
  }
}
