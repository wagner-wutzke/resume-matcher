package net.wowdev.ai.resume.matcher.matching;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CandidateMatchingProperties {

  private final int maxResults;
  private final int poolCap;
  private final int chunkSize;
  private final double temperature;
  private final double topP;
  private final Integer seed;

  @Autowired
  public CandidateMatchingProperties(
      @Value("${candidate.matching.max-results:10}") String maxResults,
      @Value("${candidate.matching.pool-cap:20}") String poolCap,
      @Value("${candidate.matching.chunk-size:10}") String chunkSize,
      @Value("${candidate.matching.temperature:0}") String temperature,
      @Value("${candidate.matching.top-p:1}") String topP,
      @Value("${candidate.matching.seed:}") String seed) {
    this.maxResults = parsePositiveInteger(maxResults, "candidate.matching.max-results");
    this.poolCap = parsePositiveInteger(poolCap, "candidate.matching.pool-cap");
    this.chunkSize = parsePositiveInteger(chunkSize, "candidate.matching.chunk-size");
    this.temperature = parseDecimal(temperature, "candidate.matching.temperature", 0, 2);
    this.topP = parseDecimal(topP, "candidate.matching.top-p", 0, 1);
    this.seed = parseOptionalInteger(seed, "candidate.matching.seed");
  }

  public CandidateMatchingProperties(
      String maxResults, String poolCap, String chunkSize) {
    this(maxResults, poolCap, chunkSize, "0", "1", "");
  }

  public int getMaxResults() {
    return maxResults;
  }

  public int getPoolCap() {
    return poolCap;
  }

  public int getChunkSize() {
    return chunkSize;
  }

  public double getTemperature() {
    return temperature;
  }

  public double getTopP() {
    return topP;
  }

  public Integer getSeed() {
    return seed;
  }

  private static double parseDecimal(
      String value, String propertyName, double minimum, double maximum) {
    try {
      double parsed = Double.parseDouble(value.trim());
      if (Double.isFinite(parsed) && parsed >= minimum && parsed <= maximum) {
        return parsed;
      }
    } catch (NumberFormatException ignored) {
      // Report configuration errors consistently without exposing a conversion exception.
    }
    throw new IllegalStateException(
        propertyName + " must be a number from " + minimum + " through " + maximum);
  }

  private static Integer parseOptionalInteger(String value, String propertyName) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return Integer.valueOf(value.trim());
    } catch (NumberFormatException ignored) {
      throw new IllegalStateException(propertyName + " must be an integer when configured");
    }
  }

  private static int parsePositiveInteger(String value, String propertyName) {
    try {
      int parsed = Integer.parseInt(value.trim());
      if (parsed > 0) {
        return parsed;
      }
    } catch (NumberFormatException ignored) {
      // Report configuration errors consistently without exposing a conversion exception.
    }
    throw new IllegalStateException(propertyName + " must be a positive integer");
  }

}
