package com.iron.Records;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PullRequestItem(
    int number,
    String title,
    String state,
    String body,
    @JsonProperty("html_url") String htmlUrl,
    @JsonProperty("created_at") Instant createdAt,
    Owner user,
    BranchRef head,
    BranchRef base) {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record BranchRef(String ref) {
  }
}
