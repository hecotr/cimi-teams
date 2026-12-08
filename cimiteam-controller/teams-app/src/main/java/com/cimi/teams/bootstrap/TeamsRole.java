package com.cimi.teams.bootstrap;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Runtime role of one process. Every process runs the same artifact; {@code teams.roles} selects
 * which inbound components it enables.
 */
public enum TeamsRole {
  GATEWAY,
  API,
  CORE,
  INTELLIGENCE,
  SCHEDULER;

  public static final String PROPERTY = "teams.roles";

  private static final String ALL = "all";

  /** Parses {@code teams.roles}. An empty value or {@code all} enables every role. */
  public static Set<TeamsRole> parse(Collection<String> values) {
    if (values.isEmpty() || values.stream().anyMatch(ALL::equalsIgnoreCase)) {
      return EnumSet.allOf(TeamsRole.class);
    }
    EnumSet<TeamsRole> roles = EnumSet.noneOf(TeamsRole.class);
    for (String value : values) {
      try {
        roles.add(valueOf(value.trim().toUpperCase(Locale.ROOT)));
      } catch (IllegalArgumentException e) {
        throw new IllegalStateException(
            "Unknown "
                + PROPERTY
                + " value '"
                + value
                + "', expected one of "
                + EnumSet.allOf(TeamsRole.class)
                + " or all",
            e);
      }
    }
    return roles;
  }
}
