package com.cimi.teams.search.application;

import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.search.api.MessageSearchItemDto;
import com.cimi.teams.search.api.MessageSearchResultDto;
import com.cimi.teams.search.api.SearchFacade;
import com.cimi.teams.search.api.TaskSearchItemDto;
import com.cimi.teams.search.api.TaskSearchResultDto;
import com.cimi.teams.search.domain.SearchFilterPolicy;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * 搜索应用服务（实现 {@link SearchFacade}，SR-002 ~ SR-004）。
 *
 * <p>严格通过 {@link ImFacade} 与 {@link TaskFacade} 获取数据，严禁跨模块直接查表或 JOIN。
 */
@Service
public class SearchApplicationService implements SearchFacade {

  private final SearchAccess access;
  private final ImFacade imFacade;
  private final TaskFacade taskFacade;

  /**
   * 构造搜索应用服务。
   *
   * @param imFacade IM 模块对外门面
   * @param taskFacade 任务模块对外门面
   */
  public SearchApplicationService(ImFacade imFacade, TaskFacade taskFacade, SearchAccess access) {
    this.access = access;
    this.imFacade = Objects.requireNonNull(imFacade);
    this.taskFacade = Objects.requireNonNull(taskFacade);
  }

  @Override
  public MessageSearchResultDto searchConversationMessages(
      String userId,
      String conversationId,
      String keyword,
      String senderMemberId,
      LocalDateTime fromTime,
      LocalDateTime toTime,
      Long afterSeq,
      Integer limit) {
    String validConvId = SearchFilterPolicy.requireId(conversationId, "会话 ID");
    SearchFilterPolicy.validateTimeRange(fromTime, toTime);
    String normalizedKeyword = SearchFilterPolicy.normalizeKeyword(keyword);
    int effectiveLimit = SearchFilterPolicy.normalizeLimit(limit);

    long cursorSeq = afterSeq != null && afterSeq > 0 ? afterSeq : 0L;
    cursorSeq = Math.max(cursorSeq, access.firstVisible(userId, validConvId) - 1);
    long scannedToSeq = cursorSeq;
    boolean hasMore = false;
    List<MessageSearchItemDto> matched = new ArrayList<>();

    for (int page = 0; page < SearchFilterPolicy.MAX_SCAN_PAGES; page++) {
      MessagePageDto pageDto =
          imFacade.readMessagesAfterSeq(
              validConvId, cursorSeq, SearchFilterPolicy.MESSAGE_SCAN_BATCH_SIZE, false);
      if (pageDto == null || pageDto.items() == null || pageDto.items().isEmpty()) {
        hasMore = false;
        break;
      }

      for (MessageDto msg : pageDto.items()) {
        if (msg.seq() > scannedToSeq) {
          scannedToSeq = msg.seq();
        }
        if ("CONVERSATION".equals(msg.visibilityScope())
            && SearchFilterPolicy.matchesMessage(
                msg.status(),
                msg.contentText(),
                msg.senderMemberId(),
                msg.createTime(),
                normalizedKeyword,
                senderMemberId,
                fromTime,
                toTime)) {
          matched.add(toMessageSearchItem(msg, normalizedKeyword));
          if (matched.size() >= effectiveLimit) {
            hasMore = pageDto.hasMore() || scannedToSeq < pageDto.lastSeq();
            return new MessageSearchResultDto(
                validConvId,
                normalizedKeyword,
                List.copyOf(matched),
                matched.size(),
                scannedToSeq,
                hasMore);
          }
        }
      }

      hasMore = pageDto.hasMore();
      Long nextSeq = pageDto.nextSeq();
      if (!hasMore || nextSeq == null || nextSeq <= cursorSeq) {
        break;
      }
      cursorSeq = nextSeq;
    }

    return new MessageSearchResultDto(
        validConvId,
        normalizedKeyword,
        List.copyOf(matched),
        matched.size(),
        scannedToSeq,
        hasMore);
  }

  @Override
  public TaskSearchResultDto searchTeamTasks(
      String userId,
      String teamId,
      String keyword,
      String status,
      String priority,
      String assigneeMemberId,
      Integer limit) {
    String validTeamId = SearchFilterPolicy.requireId(teamId, "团队 ID");
    String normalizedKeyword = SearchFilterPolicy.normalizeKeyword(keyword);
    int effectiveLimit = SearchFilterPolicy.normalizeLimit(limit);

    var visible = access.conversations(userId, validTeamId);
    List<TaskDto> allTasks = taskFacade.listTasksByTeam(validTeamId);
    if (allTasks == null || allTasks.isEmpty()) {
      return new TaskSearchResultDto(validTeamId, normalizedKeyword, List.of(), 0);
    }

    List<TaskSearchItemDto> allMatched =
        allTasks.stream()
            .filter(t -> t.conversationId() != null && visible.contains(t.conversationId()))
            .filter(
                task ->
                    SearchFilterPolicy.matchesTask(
                        task.title(),
                        task.description(),
                        task.status(),
                        task.priority(),
                        task.assigneeMemberId(),
                        normalizedKeyword,
                        status,
                        priority,
                        assigneeMemberId))
            .map(SearchApplicationService::toTaskSearchItem)
            .toList();

    List<TaskSearchItemDto> limited =
        allMatched.size() > effectiveLimit ? allMatched.subList(0, effectiveLimit) : allMatched;
    return new TaskSearchResultDto(
        validTeamId, normalizedKeyword, List.copyOf(limited), allMatched.size());
  }

  private static MessageSearchItemDto toMessageSearchItem(MessageDto msg, String keyword) {
    return new MessageSearchItemDto(
        msg.id(),
        msg.conversationId(),
        msg.seq(),
        msg.senderMemberId(),
        msg.senderType(),
        msg.type(),
        msg.contentText(),
        SearchFilterPolicy.buildSnippet(msg.contentText(), keyword),
        msg.createTime());
  }

  private static TaskSearchItemDto toTaskSearchItem(TaskDto task) {
    return new TaskSearchItemDto(
        task.id(),
        task.teamId(),
        task.rootId(),
        task.title(),
        task.description(),
        task.status(),
        task.priority(),
        task.assigneeMemberId(),
        task.paused(),
        task.conversationId(),
        task.updateTime());
  }
}
