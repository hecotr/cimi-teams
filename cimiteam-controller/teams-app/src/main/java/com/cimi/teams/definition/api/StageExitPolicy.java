package com.cimi.teams.definition.api;

import com.cimi.teams.platform.expression.CelExpressionEvaluator;
import com.cimi.teams.platform.expression.CelSandboxOptions;
import dev.cel.common.types.SimpleType;
import java.util.Map;

public final class StageExitPolicy {
  private static final CelExpressionEvaluator CEL =
      new CelExpressionEvaluator(
          CelSandboxOptions.builder()
              .allowVariable("approved", SimpleType.BOOL)
              .allowVariable("openChildren", SimpleType.INT)
              .build());

  private StageExitPolicy() {}

  public static boolean allows(String expression, boolean approved, long openChildren) {
    return CEL.evaluateBoolean(
        expression, Map.of("approved", approved, "openChildren", openChildren));
  }
}
