package com.cimi.teams.teamhandoff.infrastructure;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface AssistanceMapper {
  record Row(
      String id,
      String projectId,
      String teamId,
      String taskId,
      String recipientId,
      String duty,
      String excerpt,
      String status,
      String reply,
      int version,
      String createBy,
      LocalDateTime createTime,
      LocalDateTime acceptedAt,
      LocalDateTime returnedAt,
      LocalDateTime updateTime) {}

  String SELECT =
      """
      select id,project_id,team_id,task_id,recipient_id,duty,excerpt,status,reply,version,
        create_by,create_time,accepted_at,returned_at,update_time from th_assistance where is_delete=0
      """;

  @Select(SELECT + "and id=#{id}")
  Row get(String id);

  @Select(SELECT + "and task_id=#{task} and create_by=#{actor} and client_key=#{key}")
  Row previous(@Param("task") String task, @Param("actor") String actor, @Param("key") String key);

  @Select(SELECT + "and team_id=#{team} and task_id=#{task} order by create_time desc")
  List<Row> sent(@Param("team") String team, @Param("task") String task);

  @Select(
      SELECT
          + """
      and project_id=#{project} and recipient_id=#{actor}
      and status in ('PENDING','ACCEPTED','RETURNED') order by update_time desc
      """)
  List<Row> incoming(@Param("project") String project, @Param("actor") String actor);

  @Insert(
      """
      insert into th_assistance (id,project_id,team_id,task_id,recipient_id,client_key,
        duty,excerpt,status,create_by,update_by)
      values (#{id},#{project},#{team},#{task},#{recipient},#{key},#{duty},#{excerpt},'PENDING',#{actor},#{actor})
      on conflict do nothing
      """)
  int invite(
      @Param("id") String id,
      @Param("project") String project,
      @Param("team") String team,
      @Param("task") String task,
      @Param("recipient") String recipient,
      @Param("key") String key,
      @Param("duty") String duty,
      @Param("excerpt") String excerpt,
      @Param("actor") String actor);

  @Update(
      """
      update th_assistance set status=#{status},reply=coalesce(#{reply},reply),
      accepted_at=case when #{status}='ACCEPTED' then now() else accepted_at end,
      returned_at=case when #{status}='RETURNED' then now() else returned_at end,
      version=version+1,update_by=#{actor},update_time=now() where id=#{id} and version=#{version}
      """)
  int decide(
      @Param("id") String id,
      @Param("version") int version,
      @Param("status") String status,
      @Param("reply") String reply,
      @Param("actor") String actor);

  @Update(
      """
      update th_assistance set status='ENDED',version=version+1,update_by=#{actor},update_time=now()
      where project_id=#{project} and recipient_id=#{user} and status in ('PENDING','ACCEPTED','RETURNED')
      """)
  void removeMember(
      @Param("project") String project, @Param("user") String user, @Param("actor") String actor);

  @Update(
      """
      update th_assistance set status='ENDED',version=version+1,update_by=#{actor},update_time=now()
      where task_id=#{task} and status in ('PENDING','ACCEPTED','RETURNED')
      """)
  void endTask(@Param("task") String task, @Param("actor") String actor);
}
