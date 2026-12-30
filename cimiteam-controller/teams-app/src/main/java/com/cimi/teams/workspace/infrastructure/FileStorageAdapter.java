package com.cimi.teams.workspace.infrastructure;

import java.util.Map;
import java.util.Optional;

/**
 * 文件存储与预签名 URL 适配器接口（对齐 {@code backend-java-imple.md §7}「文件适配」）。
 *
 * <p>屏蔽底层公司文件管理服务或对象存储实现细节，业务用例不直接耦合 S3 或具体文件服务 SDK。
 */
public interface FileStorageAdapter {

  /**
   * 申请预签名上传地址。
   *
   * @param fileServiceId 文件服务引用 ID
   * @param fileName 文件名
   * @param mimeType MIME 类型
   * @param sizeBytes 预期文件大小（字节）
   * @param expiresInSeconds 有效期（秒）
   * @return 预签名上传信息
   */
  PresignedUploadResult generateUploadUrl(
      String fileServiceId, String fileName, String mimeType, long sizeBytes, int expiresInSeconds);

  /**
   * 申请短期预签名下载地址。
   *
   * @param fileServiceId 文件服务引用 ID
   * @param fileName 下载文件名
   * @param expiresInSeconds 有效期（秒）
   * @return 预签名下载信息
   */
  PresignedDownloadResult generateDownloadUrl(
      String fileServiceId, String fileName, int expiresInSeconds);

  /**
   * 直接存储文件内容（用于 Workspace 表单上传或本地开发模式）。
   *
   * @param fileServiceId 文件服务引用 ID
   * @param content 文件字节内容
   */
  void storeContent(String fileServiceId, byte[] content);

  /**
   * 读取文件内容（用于文本预览或文件流下载）。
   *
   * @param fileServiceId 文件服务引用 ID
   * @return 文件字节内容，不存在时返回 {@link Optional#empty()}
   */
  Optional<byte[]> loadContent(String fileServiceId);

  /**
   * 删除底层存储内容。
   *
   * @param fileServiceId 文件服务引用 ID
   */
  void deleteContent(String fileServiceId);

  /**
   * 计算字节数组的 SHA-256 十六进制小写摘要。
   *
   * @param content 文件字节内容
   * @return 64 位小写十六进制 SHA-256 字符串
   */
  String computeSha256(byte[] content);

  /**
   * 从 Workspace 源文件发布不可变产物副本，返回新的文件服务引用 ID。
   *
   * @param sourceFileServiceId 源文件在文件服务中的引用 ID
   * @param artifactId 产物 ID
   * @param versionNo 产物版本号
   * @return 新生成的不可变产物文件服务引用 ID
   */
  String publishArtifactCopy(String sourceFileServiceId, String artifactId, int versionNo);

  /**
   * 预签名上传结果。
   *
   * @param uploadUrl 上传地址
   * @param uploadMethod HTTP 方法（如 {@code PUT}）
   * @param uploadHeaders 需透传的请求头
   * @param expiresIn 有效期（秒）
   */
  record PresignedUploadResult(
      String uploadUrl, String uploadMethod, Map<String, String> uploadHeaders, int expiresIn) {}

  /**
   * 预签名下载结果。
   *
   * @param downloadUrl 下载地址
   * @param expiresIn 有效期（秒）
   */
  record PresignedDownloadResult(String downloadUrl, int expiresIn) {}
}
