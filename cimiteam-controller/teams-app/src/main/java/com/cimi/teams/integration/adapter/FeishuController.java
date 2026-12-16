package com.cimi.teams.integration.adapter;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.integration.application.FeishuBridge;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
public class FeishuController {
  private final ObjectMapper json;
  private final FeishuBridge bridge;
  private final String app, key, token;

  public FeishuController(
      ObjectMapper json,
      FeishuBridge bridge,
      @Value("${teams.feishu.app-id:}") String app,
      @Value("${teams.feishu.encrypt-key:}") String key,
      @Value("${teams.feishu.verification-token:}") String token) {
    this.json = json;
    this.bridge = bridge;
    this.app = app;
    this.key = key;
    this.token = token;
  }

  @PostMapping(value = "/api/v1/open/feishu/events", consumes = "application/json")
  public ResponseEntity<?> receive(@RequestHeader HttpHeaders headers, InputStream input)
      throws IOException {
    if (app.isBlank() || key.isBlank() || token.isBlank()) return ResponseEntity.notFound().build();
    byte[] body = input.readNBytes(262145);
    if (body.length > 262144) return ResponseEntity.status(413).build();
    JsonNode payload;
    try {
      payload = decode(headers, body);
    } catch (GeneralSecurityException
        | IllegalArgumentException
        | tools.jackson.core.JacksonException ex) {
      return ResponseEntity.status(401).build();
    }
    if (payload == null) return ResponseEntity.status(401).build();
    if ("url_verification".equals(payload.path("type").asString(""))) {
      String challenge = payload.path("challenge").asString("");
      if (!validToken(payload) || challenge.isBlank()) return ResponseEntity.status(401).build();
      return ResponseEntity.ok(Map.of("challenge", challenge));
    }
    var header = payload.path("header");
    if (!validToken(header) || !app.equals(header.path("app_id").asString("")))
      return ResponseEntity.status(401).build();
    if ("2.0".equals(payload.path("schema").asString(""))
        && "im.message.receive_v1".equals(header.path("event_type").asString("")))
      bridge.receive(app, header.path("tenant_key").asString(""), payload.path("event"));
    return ResponseEntity.ok(Map.of("code", 0));
  }

  private boolean validToken(JsonNode node) {
    return MessageDigest.isEqual(
        token.getBytes(UTF_8), node.path("token").asString("").getBytes(UTF_8));
  }

  private JsonNode decode(HttpHeaders headers, byte[] body) throws GeneralSecurityException {
    String ts = headers.getFirst("X-Lark-Request-Timestamp");
    String nonce = headers.getFirst("X-Lark-Request-Nonce");
    String sign = headers.getFirst("X-Lark-Signature");
    var sha = MessageDigest.getInstance("SHA-256");
    if (sign != null) {
      if (ts == null
          || nonce == null
          || nonce.isBlank()
          || !ts.matches("[0-9]{10}")
          || sign.length() != 64
          || Math.abs(Instant.now().getEpochSecond() - Long.parseLong(ts)) > 300) return null;
      sha.update((ts + nonce + key).getBytes(UTF_8));
      if (!MessageDigest.isEqual(sha.digest(body), HexFormat.of().parseHex(sign))) return null;
    }
    byte[] data = Base64.getDecoder().decode(json.readTree(body).path("encrypt").asString(""));
    if (data.length < 32 || data.length % 16 != 0) return null;
    var cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
    cipher.init(
        Cipher.DECRYPT_MODE,
        new SecretKeySpec(sha.digest(key.getBytes(UTF_8)), "AES"),
        new IvParameterSpec(data, 0, 16));
    var decoded = json.readTree(cipher.doFinal(data, 16, data.length - 16));
    // 首次 URL 验证可能不含签名，绝不能将此例外用于消息事件。
    if (sign == null && !"url_verification".equals(decoded.path("type").asString(""))) return null;
    return decoded;
  }
}
