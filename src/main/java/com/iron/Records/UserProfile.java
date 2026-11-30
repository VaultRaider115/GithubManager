package com.iron.Records;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record UserProfile(
    String login,
    String name,
    @JsonProperty("avatar_url") String avatarUrl,
    String bio,
    String location,
    String blog,
    String email,
    @JsonProperty("public_repos") int publicRepos,
    @JsonProperty("total_private_repos") int totalPrivateRepos,
    int followers,
    int following,
    @JsonProperty("two_factor_authentication") boolean twoFactorAuthentication,
    @JsonProperty("created_at") Instant createdAt,
    Plan plan) {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Plan(String name) {
  }
}
