package com.cimi.teams.project.infrastructure;

import com.cimi.teams.project.api.SharedProjectDto;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ProjectJoinMapper {
  record Applicant(String id, String userId) {}

  @Select(
      """
      select p.id,p.name,p.description,exists (
        select 1 from prj_join_request r where r.project_id=p.id and r.user_id=#{user}
          and r.status='PENDING' and r.is_delete=0
      ) as requested
      from prj_project p
      where p.is_delete=0 and p.status='ACTIVE' and p.discoverable
        and not exists (select 1 from prj_project_member m
          where m.project_id=p.id and m.user_id=#{user} and m.is_delete=0)
        and not exists (select 1 from org_membership_invitation i
          where i.project_id=p.id and i.user_id=#{user} and i.team_id is null
            and i.status='PENDING' and i.is_delete=0)
      order by p.create_time desc,p.name
      """)
  List<SharedProjectDto> discover(@Param("user") String user);

  // Serialize new applications and reviews against a concurrent change of visibility.
  @Select(
      """
      select id from prj_project where id=#{project} and is_delete=0
        and status='ACTIVE' and discoverable for update
      """)
  String lockOpen(@Param("project") String project);

  @Insert(
      """
      insert into prj_join_request(id,project_id,user_id,status,create_by,update_by)
      select #{id},#{project},#{user},'PENDING',#{user},#{user}
      where not exists (select 1 from org_membership_invitation i
        where i.project_id=#{project} and i.user_id=#{user} and i.team_id is null
          and i.status='PENDING' and i.is_delete=0)
      on conflict (project_id,user_id) where status='PENDING' and is_delete=0 do nothing
      """)
  int request(@Param("id") String id, @Param("project") String project, @Param("user") String user);

  @Select(
      """
      select r.id,r.user_id as "userId" from prj_join_request r
      join prj_project p on p.id=r.project_id
      where r.project_id=#{project} and p.is_delete=0 and p.status='ACTIVE' and p.discoverable
        and r.status='PENDING' and r.is_delete=0
        and not exists (select 1 from prj_project_member m where m.project_id=p.id
          and m.user_id=r.user_id and m.is_delete=0)
      order by r.create_time
      """)
  List<Applicant> pending(@Param("project") String project);

  @Select(
      """
      select user_id from prj_join_request where id=#{id} and project_id=#{project}
        and status='PENDING' and is_delete=0 for update
      """)
  String applicant(@Param("project") String project, @Param("id") String id);

  @Update(
      """
      update prj_join_request set status=#{status},update_by=#{actor},update_time=now()
      where id=#{id} and project_id=#{project} and status='PENDING' and is_delete=0
      """)
  int decide(
      @Param("project") String project,
      @Param("id") String id,
      @Param("status") String status,
      @Param("actor") String actor);
}
