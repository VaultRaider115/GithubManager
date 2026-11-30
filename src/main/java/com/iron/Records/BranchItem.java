package com.iron.Records;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record BranchItem(
    String name,
    @JsonProperty("protected") boolean isProtected) {
}
