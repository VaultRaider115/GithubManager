package com.iron.Records;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RepoTreeResponse(
    String sha,
    boolean truncated,
    List<TreeNodeItem> tree) {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record TreeNodeItem(
      String path,
      String type, // "blob" (archivo) o "tree" (carpeta)
      long size) {
  }
}
