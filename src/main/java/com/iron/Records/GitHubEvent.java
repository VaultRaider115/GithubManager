package com.iron.Records;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GitHubEvent(
    String id,
    String type,
    EventRepo repo,
    @JsonProperty("created_at") Instant createdAt) {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record EventRepo(String name) {
  }
}
