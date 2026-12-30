package com.cimi.teams.ops.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

public final class PilotMetrics {
  private PilotMetrics() {}

  public enum Scenario {
    DEVELOPMENT,
    SUMMARY
  }

  public enum Route {
    SINGLE_AGENT,
    MATRIX,
    TEAMS
  }

  public enum Outcome {
    UNDELIVERED,
    FAILED,
    CANCELLED,
    REVIEWING,
    REJECTED,
    ACCEPTED
  }

  public record Sample(
      Scenario scenario,
      Route route,
      String sampleKey,
      int revision,
      boolean plannedRejection,
      String conditions,
      String differences,
      Instant receivedAt,
      Instant acceptedAt,
      Outcome outcome,
      Boolean firstPassed,
      Integer coordinationMinutes,
      Integer waitingMinutes,
      Integer reviewMinutes,
      BigDecimal totalCost,
      String costBasis) {
    public void validate() {
      if (scenario == null
          || route == null
          || sampleKey == null
          || sampleKey.isBlank()
          || sampleKey.length() > 128
          || revision < 1
          || conditions == null
          || conditions.isBlank()
          || differences == null
          || receivedAt == null
          || outcome == null
          || (outcome == Outcome.ACCEPTED) != (acceptedAt != null)
          || acceptedAt != null && acceptedAt.isBefore(receivedAt)
          || Boolean.TRUE.equals(firstPassed) && outcome != Outcome.ACCEPTED
          || (outcome == Outcome.ACCEPTED || outcome == Outcome.REJECTED) && firstPassed == null
          || outcome == Outcome.UNDELIVERED && firstPassed != null
          || coordinationMinutes == null
          || coordinationMinutes < 0
          || waitingMinutes == null
          || waitingMinutes < 0
          || reviewMinutes == null
          || reviewMinutes < 0
          || totalCost == null
          || totalCost.signum() < 0
          || costBasis == null
          || costBasis.isBlank())
        throw new BizException(CommonErrorCode.COMMON_4000, "试点样本字段不完整或相互矛盾");
    }
  }

  public record Group(Scenario scenario, Route route, boolean plannedRejection, String costBasis) {}

  public record Summary(
      Group group,
      int samples,
      long firstDecided,
      long firstPassed,
      BigDecimal firstPassRate,
      long accepted,
      long pendingAcceptance,
      long undelivered,
      long failed,
      long cancelled,
      long coordinationMinutes,
      long waitingMinutes,
      long reviewMinutes,
      BigDecimal averageDeliverySeconds,
      BigDecimal totalCost,
      BigDecimal costPerAccepted) {}

  public record Report(List<Summary> metrics, List<Sample> samples) {}

  private static BigDecimal ratio(BigDecimal value, long count) {
    return count == 0 ? null : value.divide(BigDecimal.valueOf(count), 6, RoundingMode.HALF_UP);
  }

  public static Report report(List<Sample> samples) {
    var groups =
        samples.stream()
            .collect(
                Collectors.groupingBy(
                    s -> new Group(s.scenario(), s.route(), s.plannedRejection(), s.costBasis()),
                    java.util.LinkedHashMap::new,
                    Collectors.toList()));
    var metrics =
        groups.entrySet().stream()
            .map(
                e -> {
                  var rows = e.getValue();
                  long decided = rows.stream().filter(s -> s.firstPassed() != null).count();
                  long passed =
                      rows.stream().filter(s -> Boolean.TRUE.equals(s.firstPassed())).count();
                  var accepted =
                      rows.stream().filter(s -> s.outcome() == Outcome.ACCEPTED).toList();
                  var cost =
                      rows.stream().map(Sample::totalCost).reduce(BigDecimal.ZERO, BigDecimal::add);
                  var seconds =
                      accepted.stream()
                          .map(
                              s ->
                                  BigDecimal.valueOf(
                                      Duration.between(s.receivedAt(), s.acceptedAt()).toSeconds()))
                          .reduce(BigDecimal.ZERO, BigDecimal::add);
                  return new Summary(
                      e.getKey(),
                      rows.size(),
                      decided,
                      passed,
                      ratio(BigDecimal.valueOf(passed), decided),
                      accepted.size(),
                      rows.size() - accepted.size(),
                      rows.stream().filter(s -> s.outcome() == Outcome.UNDELIVERED).count(),
                      rows.stream().filter(s -> s.outcome() == Outcome.FAILED).count(),
                      rows.stream().filter(s -> s.outcome() == Outcome.CANCELLED).count(),
                      rows.stream().mapToLong(Sample::coordinationMinutes).sum(),
                      rows.stream().mapToLong(Sample::waitingMinutes).sum(),
                      rows.stream().mapToLong(Sample::reviewMinutes).sum(),
                      ratio(seconds, accepted.size()),
                      cost,
                      ratio(cost, accepted.size()));
                })
            .toList();
    return new Report(metrics, samples);
  }
}
