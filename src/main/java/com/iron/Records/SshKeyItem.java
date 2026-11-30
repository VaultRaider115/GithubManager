package com.iron.Records;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record SshKeyItem(
    long id,
    String title,
    String key,
    @JsonProperty("created_at") Instant createdAt) {
}
