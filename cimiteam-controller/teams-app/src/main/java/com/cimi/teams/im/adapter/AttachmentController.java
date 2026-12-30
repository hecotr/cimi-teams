package com.cimi.teams.im.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.application.ImAttachments;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/conversations/{conversation}")
@ConditionalOnTeamsRole(TeamsRole.API)
public class AttachmentController {
  private final ImAttachments attachments;
  private final CurrentUserResolver current;

  public AttachmentController(ImAttachments attachments, CurrentUserResolver current) {
    this.attachments = attachments;
    this.current = current;
  }

  @PostMapping("/messages:withFiles")
  public ApiResponse<MessageDto> send(
      @PathVariable String conversation, @RequestBody ImAttachments.Submission submission) {
    return ApiResponse.ok(
        attachments.send(conversation, current.requireCurrentUser().userId(), submission));
  }

  @GetMapping("/messages/{id}/attachments/{index}")
  public ResponseEntity<byte[]> download(
      @PathVariable String conversation, @PathVariable String id, @PathVariable int index) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.APPLICATION_OCTET_STREAM)
        .header("Content-Disposition", "attachment")
        .body(attachments.download(conversation, current.requireCurrentUser().userId(), id, index));
  }
}
