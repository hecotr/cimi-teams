package com.cimi.teams.teamhandoff.infrastructure;

import com.cimi.teams.teamhandoff.domain.HandoffFlow.Status;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface HandoffMapper {
  record Offer(
      String id,
      String providerId,
      String callerId,
      String purpose,
      String status,
      int version,
      boolean pinned) {}

  record Pending(String taskId, Status status) {}

  record Request(
      String id,
      String offerId,
      int offerVersion,
      String sourceTaskId,
      String providerTaskId,
      String title,
      String summary,
      String returnScope,
      LocalDateTime dueAt,
      BigDecimal budget,
      Status status,
      int version,
      String createBy,
      LocalDateTime updateTime) {}

  record Receipt(
      String requestId,
      int version,
      String teamId,
      String action,
      String note,
      String createBy,
      LocalDateTime createTime) {}

  String OFFERS =
      "select id,provider_id,caller_id,purpose,status,version,pinned from th_offer where is_delete=0 ";
  String REQUESTS =
      """
      select id,offer_id,offer_version,source_task_id,provider_task_id,title,summary,return_scope,
             due_at,budget,status,version,create_by,update_time from th_request where is_delete=0
      """;

  @Select(OFFERS + "and (caller_id=#{team} or provider_id=#{team}) order by update_time desc")
  List<Offer> offers(String team);

  @Select(
      """
      select r.source_task_id as task_id,r.status from th_request r
      join th_offer o on o.id=r.offer_id where r.is_delete=0 and o.is_delete=0
      and o.caller_id=#{team} and r.source_task_id is not null
      and r.status in ('SENT','NEEDS_INFO','ACCEPTED','RETURNED')
      """)
  List<Pending> pending(String team);

  @Update(
      """
      update th_offer set pinned=#{pinned} where id=#{id} and caller_id=#{team} and status='ACTIVE'
      """)
  int pin(@Param("id") String id, @Param("team") String team, @Param("pinned") boolean pinned);

  @Select(OFFERS + "and id=#{id}")
  Offer offer(String id);

  // Serialize sends and decisions against pauses and revocations on the same service.
  @Select(OFFERS + "and id=#{id} for update")
  @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
  Offer lock(String id);

  @Select(OFFERS + "and provider_id=#{team} and caller_id=#{caller}")
  Offer find(@Param("team") String team, @Param("caller") String caller);

  @Insert(
      """
      insert into th_offer(id,provider_id,caller_id,purpose,status,create_by,update_by)
      values (#{offer.id},#{offer.providerId},#{offer.callerId},#{offer.purpose},'ACTIVE',#{actor},#{actor})
      on conflict do nothing
      """)
  int publish(@Param("offer") Offer offer, @Param("actor") String actor);

  @Update(
      """
      update th_offer set status=#{offer.status},purpose=#{offer.purpose},version=version+1,
      pinned=case when #{offer.status}='REVOKED' then false else pinned end,
      update_by=#{actor},update_time=clock_timestamp() where id=#{offer.id} and version=#{offer.version}
      """)
  int change(@Param("offer") Offer offer, @Param("actor") String actor);

  @Select(REQUESTS + "and offer_id=#{offer} and create_by=#{actor} and client_key=#{key}")
  Request previous(
      @Param("offer") String offer, @Param("actor") String actor, @Param("key") String key);

  @Select(
      """
      select offer_id from th_request where id=#{id} and is_delete=0 and offer_id in
      (select id from th_offer where provider_id=#{team} or caller_id=#{team})
      """)
  String offerOf(@Param("team") String team, @Param("id") String id);

  @Select(REQUESTS + "and id=#{id}")
  Request get(String id);

  @Select(
      REQUESTS
          + """
      and offer_id in (select id from th_offer where is_delete=0 and (caller_id=#{team} or provider_id=#{team}))
      order by update_time desc, create_time desc limit 100 offset #{offset}
      """)
  List<Request> list(@Param("team") String team, @Param("offset") int offset);

  @Select(
      REQUESTS
          + """
      and offer_id=#{offer} and status in ('SENT','NEEDS_INFO','ACCEPTED','RETURNED')
      """)
  List<Request> open(String offer);

  @Select("select exists(select 1 from th_request where provider_task_id=#{task})")
  boolean isDelegated(String task);

  @Insert(
      """
      insert into th_request(id,offer_id,offer_version,source_task_id,title,summary,return_scope,
      due_at,budget,status,client_key,create_by,update_by)
      values(#{r.id},#{r.offerId},#{r.offerVersion},#{r.sourceTaskId},#{r.title},#{r.summary},#{r.returnScope},
      #{r.dueAt},#{r.budget},'SENT',#{key},#{r.createBy},#{r.createBy}) on conflict do nothing
      """)
  int create(@Param("r") Request request, @Param("key") String key);

  @Update(
      """
      update th_request set status=#{status},provider_task_id=#{task},version=version+1,
      update_by=#{actor},update_time=clock_timestamp() where id=#{r.id} and version=#{r.version}
      """)
  int advance(
      @Param("r") Request request,
      @Param("status") Status status,
      @Param("task") String task,
      @Param("actor") String actor);

  @Insert(
      """
      insert into th_receipt(id,request_id,version,team_id,action,note,create_by,update_by)
      values(#{id},#{request},#{version},#{team},#{action},#{note},#{actor},#{actor})
      """)
  void append(
      @Param("id") String id,
      @Param("request") String request,
      @Param("version") int version,
      @Param("team") String team,
      @Param("action") String action,
      @Param("note") String note,
      @Param("actor") String actor);

  @Select(
      """
      select request_id,version,team_id,action,note,create_by,create_time from th_receipt
      where request_id=#{id} and is_delete=0 order by version
      """)
  List<Receipt> history(String id);

  @Select(
      """
      <script>
      select request_id,version,team_id,action,note,create_by,create_time from th_receipt
      where is_delete=0 and request_id in
      <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
      order by version
      </script>
      """)
  List<Receipt> histories(@Param("ids") List<String> ids);
}
