package com.cimi.teams.budget.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.budget.api.BudgetFacade;
import com.cimi.teams.budget.api.RecordUsageCommand;
import com.cimi.teams.budget.api.UsageLedgerDto;
import com.cimi.teams.budget.api.UsageSummaryDto;
import com.cimi.teams.budget.domain.BudgetPolicy;
import com.cimi.teams.budget.domain.UsageKind;
import com.cimi.teams.budget.domain.UsageSnapshot;
import com.cimi.teams.budget.infrastructure.UsageLedgerEntity;
import com.cimi.teams.budget.infrastructure.UsageLedgerMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 预算与用量账本应用服务（实现 {@link BudgetFacade}，覆盖 BG-003、BG-004、BG-007 与 R7）。
 *
 * <p>负责将每次 Activation / Summary 消耗写入 {@code bg_usage_ledger}（含 R7 {@code
 * active_exec_ms}），并按团队与根任务维度汇总消耗。
 */
@Service
public class BudgetApplicationService implements BudgetFacade {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");

  private final UsageLedgerMapper usageLedgerMapper;
  private final TokenBudgets budgets;

  /**
   * 构造预算与用量账本应用服务。
   *
   * @param usageLedgerMapper 用量账本 Mapper
   */
  public BudgetApplicationService(UsageLedgerMapper usageLedgerMapper, TokenBudgets budgets) {
    this.budgets = budgets;
    this.usageLedgerMapper = Objects.requireNonNull(usageLedgerMapper);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public UsageLedgerDto recordUsage(RecordUsageCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "消耗记账请求不能为空");
    }
    String teamId = BudgetPolicy.validateTeamId(command.teamId());
    String teamSessionId =
        BudgetPolicy.validateOptionalText(
            command.teamSessionId(), "协作会话 ID", BudgetPolicy.MAX_ID_LENGTH);
    String taskId =
        BudgetPolicy.validateOptionalText(command.taskId(), "任务 ID", BudgetPolicy.MAX_ID_LENGTH);
    String rootTaskId =
        BudgetPolicy.validateOptionalText(
            command.rootTaskId(), "根任务 ID", BudgetPolicy.MAX_ID_LENGTH);
    String teamMemberId =
        BudgetPolicy.validateOptionalText(
            command.teamMemberId(), "团队成员 ID", BudgetPolicy.MAX_ID_LENGTH);
    String activationId =
        BudgetPolicy.validateOptionalText(
            command.activationId(), "Activation ID", BudgetPolicy.MAX_ID_LENGTH);
    UsageKind kind = UsageKind.parse(command.kind());
    String model =
        BudgetPolicy.validateOptionalText(command.model(), "模型标识", BudgetPolicy.MAX_MODEL_LENGTH);
    long inputTokens = BudgetPolicy.validateNonNegativeTokens(command.inputTokens(), "输入 Token 数");
    long outputTokens =
        BudgetPolicy.validateNonNegativeTokens(command.outputTokens(), "输出 Token 数");
    BudgetPolicy.validateDurations(command.durationMs(), command.activeExecMs());

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    UsageLedgerEntity entity = new UsageLedgerEntity();
    entity.setId(IdGenerator.nextId());
    entity.setTeamId(teamId);
    entity.setTeamSessionId(teamSessionId);
    entity.setTaskId(taskId);
    entity.setRootTaskId(rootTaskId != null ? rootTaskId : taskId);
    entity.setTeamMemberId(teamMemberId);
    entity.setActivationId(activationId);
    entity.setKind(kind.name());
    entity.setModel(model);
    entity.setInputTokens(inputTokens);
    entity.setCachedTokens(
        BudgetPolicy.validateNonNegativeTokens(command.cachedTokens(), "缓存 Token 数"));
    entity.setOutputTokens(outputTokens);
    entity.setDurationMs(command.durationMs());
    entity.setActiveExecMs(command.activeExecMs());
    entity.setCreateTime(now);
    entity.setUpdateTime(now);

    usageLedgerMapper.insert(entity);
    return toDto(entity);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public UsageSummaryDto summarizeTeamUsage(String teamId) {
    String validTeamId = BudgetPolicy.validateTeamId(teamId);
    LambdaQueryWrapper<UsageLedgerEntity> wrapper =
        new LambdaQueryWrapper<UsageLedgerEntity>().eq(UsageLedgerEntity::getTeamId, validTeamId);
    List<UsageLedgerEntity> rows = usageLedgerMapper.selectList(wrapper);
    return BudgetPolicy.aggregate(BudgetPolicy.SCOPE_TEAM, validTeamId, toSnapshots(rows));
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public UsageSummaryDto summarizeTaskUsage(String rootTaskId) {
    String validRootTaskId = BudgetPolicy.validateRootTaskId(rootTaskId);
    LambdaQueryWrapper<UsageLedgerEntity> wrapper =
        new LambdaQueryWrapper<UsageLedgerEntity>()
            .eq(UsageLedgerEntity::getRootTaskId, validRootTaskId);
    List<UsageLedgerEntity> rows = usageLedgerMapper.selectList(wrapper);
    return BudgetPolicy.aggregate(BudgetPolicy.SCOPE_TASK, validRootTaskId, toSnapshots(rows));
  }

  private List<UsageSnapshot> toSnapshots(List<UsageLedgerEntity> rows) {
    if (rows == null || rows.isEmpty()) {
      return List.of();
    }
    return rows.stream()
        .map(
            row ->
                new UsageSnapshot(
                    row.getKind() == null ? UsageKind.TURN : UsageKind.parse(row.getKind()),
                    row.getInputTokens() == null ? 0L : row.getInputTokens(),
                    row.getOutputTokens() == null ? 0L : row.getOutputTokens(),
                    row.getDurationMs(),
                    row.getActiveExecMs()))
        .toList();
  }

  private UsageLedgerDto toDto(UsageLedgerEntity entity) {
    long inTokens = entity.getInputTokens() == null ? 0L : entity.getInputTokens();
    long outTokens = entity.getOutputTokens() == null ? 0L : entity.getOutputTokens();
    return new UsageLedgerDto(
        entity.getId(),
        entity.getTeamId(),
        entity.getTeamSessionId(),
        entity.getTaskId(),
        entity.getRootTaskId(),
        entity.getTeamMemberId(),
        entity.getActivationId(),
        entity.getKind(),
        entity.getModel(),
        inTokens,
        outTokens,
        entity.getCachedTokens(),
        inTokens + outTokens,
        entity.getDurationMs(),
        entity.getActiveExecMs(),
        entity.getCreateTime());
  }

  @Override
  public Consumption consumption(List<String> teams, LocalDateTime since) {
    if (teams.isEmpty()) return new Consumption(0, 0, 0);
    return usageLedgerMapper.consumption(teams, since);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public boolean schedulingBlocked(String teamId, String rootTaskId) {
    return budgets.blocked(teamId, null)
        || (rootTaskId != null && budgets.blocked(teamId, rootTaskId));
  }
}
