package com.iron.Records;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record FileContentResponse(
    String name,
    String path,
    long size,
    String encoding,
    String content) {
}
