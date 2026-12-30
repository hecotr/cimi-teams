package com.cimi.teams.mailbox.infrastructure;

import com.cimi.teams.mailbox.api.ControlCommandDto;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * 基于 Redis Pub/Sub（{@code ctl:worker:{workerId}}）的 Worker 控制命令总线实现（R17）。
 *
 * <p>发布控制命令时：1）若配置了 {@link StringRedisTemplate}，将命令序列化为 JSON 发布至 {@code ctl:worker:{workerId}}
 * 频道以支持跨实例路由；2）同时投递至本实例注册的 {@link ControlCommandListener}，确保单实例及断网降级场景下零延迟送达。
 */
@Component
public class RedisWorkerControlBus implements WorkerControlBus {

  private static final Logger log = LoggerFactory.getLogger(RedisWorkerControlBus.class);

  private final StringRedisTemplate redisTemplate;
  private final ObjectMapper objectMapper;
  private final ConcurrentHashMap<String, CopyOnWriteArraySet<ControlCommandListener>> listeners =
      new ConcurrentHashMap<>();

  /**
   * Spring 注入构造器。
   *
   * @param redisTemplateProvider Redis 模板提供者（可选）
   * @param objectMapperProvider Jackson 序列化器提供者（可选）
   */
  @Autowired
  public RedisWorkerControlBus(
      ObjectProvider<StringRedisTemplate> redisTemplateProvider,
      ObjectProvider<ObjectMapper> objectMapperProvider) {
    this(redisTemplateProvider.getIfAvailable(), objectMapperProvider.getIfAvailable());
  }

  /**
   * 直接构造器（便于单元测试）。
   *
   * @param redisTemplate Redis 模板（可为空）
   * @param objectMapper Jackson 序列化器（可为空）
   */
  public RedisWorkerControlBus(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
    this.redisTemplate = redisTemplate;
    this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
  }

  @Override
  public void publish(ControlCommandDto command) {
    if (command == null || command.workerId() == null || command.workerId().isBlank()) {
      return;
    }
    String channel = WorkerControlBus.channelFor(command.workerId());
    if (redisTemplate != null) {
      try {
        String payload = objectMapper.writeValueAsString(command);
        redisTemplate.convertAndSend(channel, payload);
      } catch (JacksonException ex) {
        log.error("序列化 Worker 控制命令失败: channel={}, commandId={}", channel, command.commandId(), ex);
      } catch (RuntimeException ex) {
        log.warn(
            "Redis 发布 Worker 控制命令失败，已降级本地分发: channel={}, commandId={}, err={}",
            channel,
            command.commandId(),
            ex.getMessage());
      }
    }
    dispatchLocal(command);
  }

  @Override
  public AutoCloseable subscribe(String workerId, ControlCommandListener listener) {
    if (workerId == null || workerId.isBlank() || listener == null) {
      return () -> {};
    }
    listeners.computeIfAbsent(workerId, ignored -> new CopyOnWriteArraySet<>()).add(listener);
    return () -> {
      Set<ControlCommandListener> set = listeners.get(workerId);
      if (set != null) {
        set.remove(listener);
        if (set.isEmpty()) {
          listeners.remove(workerId, set);
        }
      }
    };
  }

  /**
   * 供 Redis 订阅回调或本地直连调用：将 JSON 控制命令反序列化并分发至本地监听器。
   *
   * @param payloadJson JSON 载荷
   */
  public void onRedisMessage(String payloadJson) {
    if (payloadJson == null || payloadJson.isBlank()) {
      return;
    }
    try {
      ControlCommandDto command = objectMapper.readValue(payloadJson, ControlCommandDto.class);
      dispatchLocal(command);
    } catch (JacksonException ex) {
      log.error("反序列化 Redis Worker 控制命令失败: payload={}", payloadJson, ex);
    }
  }

  private void dispatchLocal(ControlCommandDto command) {
    Set<ControlCommandListener> workerListeners = listeners.get(command.workerId());
    if (workerListeners == null || workerListeners.isEmpty()) {
      return;
    }
    for (ControlCommandListener listener : workerListeners) {
      try {
        listener.onCommand(command);
      } catch (RuntimeException ex) {
        log.warn(
            "分发 Worker 控制命令至本地监听器异常: workerId={}, commandId={}, err={}",
            command.workerId(),
            command.commandId(),
            ex.getMessage());
      }
    }
  }
}
