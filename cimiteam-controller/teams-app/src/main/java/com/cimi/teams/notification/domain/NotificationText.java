package com.cimi.teams.notification.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 仅允许三个纯文本变量，替换值不再参与解析。 */
public record NotificationText(String title, String body) {
  private static final Pattern TOKEN = Pattern.compile("[{](title|body|type)[}]");

  public static NotificationText template(String title, String body) {
    String subject = check(NotificationUnreadPolicy.validateTitle(title));
    if (subject.contains("{body}"))
      throw new BizException(CommonErrorCode.COMMON_4000, "实时提醒标题不能引用正文");
    return new NotificationText(subject, check(NotificationUnreadPolicy.validateBody(body)));
  }

  private static String check(String value) {
    String literal = TOKEN.matcher(value).replaceAll("");
    if (literal.contains("{") || literal.contains("}"))
      throw new BizException(CommonErrorCode.COMMON_4000, "通知模板仅支持 {title}、{body}、{type}");
    return value;
  }

  public NotificationText render(String type, NotificationText original) {
    if (title.contains("{body}")) return original;
    String subject = expand(title, type, original);
    String content = expand(body, type, original);
    if (subject.length() > NotificationUnreadPolicy.MAX_TITLE_LENGTH
        || content.length() > NotificationUnreadPolicy.MAX_BODY_LENGTH) return original;
    return new NotificationText(subject, content);
  }

  private static String expand(String format, String type, NotificationText original) {
    return TOKEN
        .matcher(format)
        .replaceAll(
            m ->
                Matcher.quoteReplacement(
                    switch (m.group(1)) {
                      case "title" -> original.title();
                      case "body" -> original.body();
                      default -> type;
                    }));
  }
}
