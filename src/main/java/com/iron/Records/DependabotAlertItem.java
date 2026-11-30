package com.iron.Records;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record DependabotAlertItem(
    int number,
    String state,
    @JsonProperty("html_url") String htmlUrl,
    @JsonProperty("security_advisory") SecurityAdvisory securityAdvisory) {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record SecurityAdvisory(String severity, String summary) {
  }
}
