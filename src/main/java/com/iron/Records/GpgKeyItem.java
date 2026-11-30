package com.iron.Records;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GpgKeyItem(
    long id,
    String name,
    @JsonProperty("key_id") String keyId,
    @JsonProperty("created_at") Instant createdAt) {
}
