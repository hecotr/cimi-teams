package com.cimi.teams.workspace.infrastructure;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 默认本地 / 预签名 URL 文件存储适配器实现。
 *
 * <p>在尚未对接企业外部文件管理服务的环境（本地开发、单元测试与集成测试）中提供完整可用的预签名 URL 生成、内存字节存取、 SHA-256 校验与产物快照拷贝能力；生产环境可通过替换
 * {@link FileStorageAdapter} Bean 无缝接入公司文件管理服务。
 */
@Component
public class LocalFileStorageAdapter implements FileStorageAdapter {

  private static final String DEFAULT_HTTP_METHOD_PUT = "PUT";
  private static final String HEADER_CONTENT_TYPE = "Content-Type";
  private static final String HEADER_CONTENT_LENGTH = "Content-Length";
  private static final String DIGEST_ALGORITHM_SHA256 = "SHA-256";

  private final String baseUrl;
  private final ConcurrentHashMap<String, byte[]> contentStore = new ConcurrentHashMap<>();

  /**
   * 构造默认本地文件存储适配器。
   *
   * @param baseUrl 预签名 URL 基础地址（默认 {@code http://localhost:8080/internal/files}）
   */
  public LocalFileStorageAdapter(
      @Value("${teams.workspace.file-service.base-url:http://localhost:8080/internal/files}")
          String baseUrl) {
    this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
  }

  @Override
  public PresignedUploadResult generateUploadUrl(
      String fileServiceId,
      String fileName,
      String mimeType,
      long sizeBytes,
      int expiresInSeconds) {
    String encodedName = URLEncoder.encode(fileName, StandardCharsets.UTF_8);
    String url =
        baseUrl
            + "/upload/"
            + fileServiceId
            + "?name="
            + encodedName
            + "&expiresIn="
            + expiresInSeconds;
    Map<String, String> headers = new LinkedHashMap<>();
    if (mimeType != null && !mimeType.isBlank()) {
      headers.put(HEADER_CONTENT_TYPE, mimeType);
    }
    headers.put(HEADER_CONTENT_LENGTH, String.valueOf(sizeBytes));
    return new PresignedUploadResult(url, DEFAULT_HTTP_METHOD_PUT, headers, expiresInSeconds);
  }

  @Override
  public PresignedDownloadResult generateDownloadUrl(
      String fileServiceId, String fileName, int expiresInSeconds) {
    String encodedName = URLEncoder.encode(fileName, StandardCharsets.UTF_8);
    String url =
        baseUrl
            + "/download/"
            + fileServiceId
            + "?name="
            + encodedName
            + "&expiresIn="
            + expiresInSeconds;
    return new PresignedDownloadResult(url, expiresInSeconds);
  }

  @Override
  public void storeContent(String fileServiceId, byte[] content) {
    byte[] copy = content == null ? new byte[0] : content.clone();
    contentStore.put(fileServiceId, copy);
  }

  @Override
  public Optional<byte[]> loadContent(String fileServiceId) {
    byte[] data = contentStore.get(fileServiceId);
    return data == null ? Optional.empty() : Optional.of(data.clone());
  }

  @Override
  public void deleteContent(String fileServiceId) {
    contentStore.remove(fileServiceId);
  }

  @Override
  public String computeSha256(byte[] content) {
    try {
      MessageDigest digest = MessageDigest.getInstance(DIGEST_ALGORITHM_SHA256);
      byte[] hash = digest.digest(content == null ? new byte[0] : content);
      return HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException ex) {
      throw new BizException(CommonErrorCode.COMMON_5000, "SHA-256 算法不可用", null, ex);
    }
  }

  @Override
  public String publishArtifactCopy(String sourceFileServiceId, String artifactId, int versionNo) {
    String artifactFileServiceId =
        "art-" + artifactId + "-v" + versionNo + "-" + IdGenerator.nextId();
    byte[] source = contentStore.get(sourceFileServiceId);
    if (source != null) {
      contentStore.put(artifactFileServiceId, source.clone());
    }
    return artifactFileServiceId;
  }
}
