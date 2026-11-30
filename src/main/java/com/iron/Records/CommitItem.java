package com.iron.Records;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record CommitItem(
    String sha,
    CommitDetail commit) {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record CommitDetail(
      String message,
      AuthorDetail author) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record AuthorDetail(
      String name,
      Instant date) {
  }
}
