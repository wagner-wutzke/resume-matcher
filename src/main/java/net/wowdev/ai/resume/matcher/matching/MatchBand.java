package net.wowdev.ai.resume.matcher.matching;

import java.math.BigDecimal;
import java.util.Arrays;

public enum MatchBand {
  NO_MATCH("no match"),
  LOW_MATCH("low match"),
  GOOD_MATCH("good match"),
  STRONG_MATCH("strong match");

  private static final BigDecimal LOW_MATCH_THRESHOLD = BigDecimal.valueOf(51);
  private static final BigDecimal GOOD_MATCH_THRESHOLD = BigDecimal.valueOf(71);
  private static final BigDecimal STRONG_MATCH_THRESHOLD = BigDecimal.valueOf(86);

  private final String label;

  MatchBand(String label) {
    this.label = label;
  }

  public String label() {
    return label;
  }

  public static MatchBand fromWeightedTotal(BigDecimal score) {
    if (score == null
        || score.compareTo(BigDecimal.ZERO) < 0
        || score.compareTo(BigDecimal.valueOf(100)) > 0) {
      throw new IllegalArgumentException("weighted total must be between 0 and 100");
    }
    if (score.compareTo(STRONG_MATCH_THRESHOLD) >= 0) {
      return STRONG_MATCH;
    }
    if (score.compareTo(GOOD_MATCH_THRESHOLD) >= 0) {
      return GOOD_MATCH;
    }
    if (score.compareTo(LOW_MATCH_THRESHOLD) >= 0) {
      return LOW_MATCH;
    }
    return NO_MATCH;
  }

  public static MatchBand fromLabel(String label) {
    return Arrays.stream(values())
        .filter(band -> band.label.equals(label))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("unsupported match band"));
  }
}
