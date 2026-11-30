package com.iron.Records;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RateLimitResponse(Resources resources) {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Resources(Core core) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Core(int limit, int remaining, long reset) {
  }
}
