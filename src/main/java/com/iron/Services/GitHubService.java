package com.iron.Services;

import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.net.*;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;

import com.iron.Config.AppConfig;
import com.iron.Records.BranchItem;
import com.iron.Records.CommitItem;
import com.iron.Records.DependabotAlertItem;
import com.iron.Records.FileContentResponse;
import com.iron.Records.GitHubEvent;
import com.iron.Records.GitHubResult;
import com.iron.Records.GpgKeyItem;
import com.iron.Records.IssueItem;
import com.iron.Records.OrgItem;
import com.iron.Records.PullRequestItem;
import com.iron.Records.RateLimitResponse;
import com.iron.Records.Repo;
import com.iron.Records.RepoSearchResponse;
import com.iron.Records.RepoTreeResponse;
import com.iron.Records.SshKeyItem;
import com.iron.Records.UserProfile;

public class GitHubService {

  private static final String BASE_REPOS_URL = "https://api.github.com/user/repos?per_page=100&sort=pushed&affiliation=owner,collaborator,organization_member";
  private static final String API_VERSION = "2022-11-28";

  private final String token = AppConfig.getGithubToken();
  private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
      .followRedirects(HttpClient.Redirect.NORMAL).build();
  private final ObjectMapper mapper;
  private final Semaphore semaphore;

  private volatile String lastReposEtag;

  public GitHubService() {
    this.semaphore = new Semaphore(5);
    this.mapper = new ObjectMapper().findAndRegisterModules()
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
  }

  private String extractNextUrl(HttpHeaders headers) {
    Optional<String> value = headers.firstValue("Link");
    if (!value.isPresent())
      return null;

    String data = value.get();
    String[] parts = data.split(",");

    for (String part : parts) {
      if (part.contains("rel=\"next\"")) {
        int start = part.indexOf('<');
        int end = part.indexOf('>');

        if (start >= 0 && end > start)
          return part.substring(start + 1, end);
      }
    }

    return null;
  }

  public GitHubResult<List<Repo>> fetchAllRepos() {
    try {
      List<Repo> allRepos = new ArrayList<>();
      String nextUrl = BASE_REPOS_URL;
      boolean isFirstPage = true;
      String firstPageEtag = null;

      while (nextUrl != null) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(nextUrl))
            .timeout(Duration.ofSeconds(15))
            .header("Authorization", "Bearer " + token)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", API_VERSION).GET();

        if (isFirstPage && lastReposEtag != null)
          builder.header("If-None-Match", lastReposEtag);
        HttpRequest req = builder.build();
        semaphore.acquire();
        HttpResponse<String> response;

        try {
          response = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        } finally {
          semaphore.release();
        }

        int status = response.statusCode();
        if (status == 304)
          return new GitHubResult.NotModified<>();

        if (status == 403 || status == 429) {
          Instant out = response.headers().firstValue("X-RateLimit-Reset")
              .map(val -> Instant.ofEpochSecond(Long.parseLong(val))).orElseGet(() -> Instant.now().plusSeconds(60));
          return new GitHubResult.RateLimited<>(out);
        }

        if (status >= 400)
          return new GitHubResult.Error<>(status, response.body());

        if (isFirstPage)
          firstPageEtag = response.headers().firstValue("ETag").orElse(null);

        List<Repo> pageRepos = mapper.readValue(response.body(), new TypeReference<List<Repo>>() {
        });
        allRepos.addAll(pageRepos);
        nextUrl = extractNextUrl(response.headers());
        isFirstPage = false;
      }

      this.lastReposEtag = firstPageEtag;
      return new GitHubResult.Success<>(List.copyOf(allRepos));

    } catch (IOException e) {
      return new GitHubResult.Error<>(-1, e.getMessage());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return new GitHubResult.Error<>(-1, "Operacion interrumpida");
    }
  }

  public GitHubResult<Repo> fetchRepo(String fullName) {
    return sendRequest("GET", "https://api.github.com/repos/" + fullName, null, Repo.class);
  }

  public GitHubResult<List<Repo>> searchRepositories(String query) {
    String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
    GitHubResult<RepoSearchResponse> res = sendRequest(
        "GET",
        "https://api.github.com/search/repositories?q=" + encoded + "&sort=stars&per_page=25",
        null,
        RepoSearchResponse.class);
    return switch (res) {
      case GitHubResult.Success(var data) ->
        new GitHubResult.Success<>(data.items() != null ? data.items() : List.of());
      case GitHubResult.Error(var code, var msg) -> new GitHubResult.Error<>(code, msg);
      case GitHubResult.RateLimited(var resetAt) -> new GitHubResult.RateLimited<>(resetAt);
      case GitHubResult.NotModified() -> new GitHubResult.NotModified<>();
    };
  }

  public GitHubResult<List<CommitItem>> fetchRecentCommits(String fullName, int limit) {
    return fetchList(
        "https://api.github.com/repos/" + fullName + "/commits?per_page=" + limit,
        new TypeReference<List<CommitItem>>() {
        });
  }

  public GitHubResult<List<BranchItem>> fetchBranches(String fullName) {
    return fetchList(
        "https://api.github.com/repos/" + fullName + "/branches?per_page=30",
        new TypeReference<List<BranchItem>>() {
        });
  }

  public GitHubResult<List<RepoTreeResponse.TreeNodeItem>> fetchRepoTree(String fullName, String branch) {
    try {
      String encodedBranch = URLEncoder.encode(branch, StandardCharsets.UTF_8);
      String url = "https://api.github.com/repos/" + fullName + "/git/trees/" + encodedBranch + "?recursive=1";
      HttpRequest req = HttpRequest.newBuilder(URI.create(url))
          .timeout(Duration.ofSeconds(15))
          .header("Authorization", "Bearer " + token)
          .header("Accept", "application/vnd.github+json")
          .header("X-GitHub-Api-Version", API_VERSION)
          .GET()
          .build();

      semaphore.acquire();
      HttpResponse<String> response;
      try {
        response = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
      } finally {
        semaphore.release();
      }

      if (response.statusCode() == 409 || response.statusCode() == 404) {
        return new GitHubResult.Success<>(List.of());
      }
      if (response.statusCode() >= 400) {
        return new GitHubResult.Error<>(response.statusCode(), response.body());
      }

      RepoTreeResponse treeRes = mapper.readValue(response.body(), RepoTreeResponse.class);
      return new GitHubResult.Success<>(treeRes.tree() != null ? treeRes.tree() : List.of());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return new GitHubResult.Error<>(-1, "Operacion interrumpida");
    } catch (Exception e) {
      return new GitHubResult.Error<>(-1, e.getMessage());
    }
  }

  public GitHubResult<String> fetchFileContent(String fullName, String path, String ref) {
    try {
      String encodedPath = URLEncoder.encode(path, StandardCharsets.UTF_8).replace("+", "%20").replace("%2F", "/");
      String encodedRef = URLEncoder.encode(ref, StandardCharsets.UTF_8);
      String url = "https://api.github.com/repos/" + fullName + "/contents/" + encodedPath + "?ref=" + encodedRef;
      HttpRequest req = HttpRequest.newBuilder(URI.create(url))
          .timeout(Duration.ofSeconds(15))
          .header("Authorization", "Bearer " + token)
          .header("Accept", "application/vnd.github+json")
          .header("X-GitHub-Api-Version", API_VERSION)
          .GET()
          .build();

      semaphore.acquire();
      HttpResponse<String> response;
      try {
        response = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
      } finally {
        semaphore.release();
      }

      if (response.statusCode() >= 400) {
        return new GitHubResult.Error<>(response.statusCode(),
            "No se pudo leer el archivo (" + response.statusCode() + ")");
      }

      FileContentResponse fileRes = mapper.readValue(response.body(), FileContentResponse.class);
      if ("base64".equalsIgnoreCase(fileRes.encoding()) && fileRes.content() != null) {
        String cleanBase64 = fileRes.content().replaceAll("\\s+", "");
        byte[] decoded = Base64.getDecoder().decode(cleanBase64);
        return new GitHubResult.Success<>(new String(decoded, StandardCharsets.UTF_8));
      }
      return new GitHubResult.Success<>(fileRes.content() != null ? fileRes.content() : "");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return new GitHubResult.Error<>(-1, "Operacion interrumpida");
    } catch (Exception e) {
      return new GitHubResult.Error<>(-1, e.getMessage());
    }
  }

  public GitHubResult<List<PullRequestItem>> fetchPullRequests(String fullName) {
    return fetchList(
        "https://api.github.com/repos/" + fullName + "/pulls?state=all&per_page=30",
        new TypeReference<List<PullRequestItem>>() {
        });
  }

  public GitHubResult<PullRequestItem> createPullRequest(
      String fullName, String title, String body, String head, String base) {
    try {
      String jsonPayload = mapper.writeValueAsString(Map.of(
          "title", title,
          "body", body == null ? "" : body,
          "head", head,
          "base", base));

      HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/" + fullName + "/pulls"))
          .timeout(Duration.ofSeconds(15))
          .header("Authorization", "Bearer " + token)
          .header("Accept", "application/vnd.github+json")
          .header("Content-Type", "application/json")
          .header("X-GitHub-Api-Version", API_VERSION)
          .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
          .build();

      semaphore.acquire();
      HttpResponse<String> response;
      try {
        response = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
      } finally {
        semaphore.release();
      }

      if (response.statusCode() == 201) {
        PullRequestItem created = mapper.readValue(response.body(), PullRequestItem.class);
        return new GitHubResult.Success<>(created);
      }
      return new GitHubResult.Error<>(response.statusCode(), response.body());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return new GitHubResult.Error<>(-1, "Operacion interrumpida");
    } catch (Exception e) {
      return new GitHubResult.Error<>(-1, e.getMessage());
    }
  }

  public GitHubResult<List<IssueItem>> fetchIssues(String fullName) {
    return fetchList(
        "https://api.github.com/repos/" + fullName + "/issues?state=all&per_page=30",
        new TypeReference<List<IssueItem>>() {
        });
  }

  public GitHubResult<IssueItem> createIssue(String fullName, String title, String body) {
    return sendRequest("POST", "https://api.github.com/repos/" + fullName + "/issues", Map.of(
        "title", title,
        "body", body == null ? "" : body), IssueItem.class);
  }

  public GitHubResult<UserProfile> fetchUserProfile() {
    return sendRequest("GET", "https://api.github.com/user", null, UserProfile.class);
  }

  public GitHubResult<RateLimitResponse> fetchRateLimit() {
    return sendRequest("GET", "https://api.github.com/rate_limit", null, RateLimitResponse.class);
  }

  public GitHubResult<List<OrgItem>> fetchOrgs() {
    return fetchList("https://api.github.com/user/orgs", new TypeReference<List<OrgItem>>() {
    });
  }

  public GitHubResult<List<GitHubEvent>> fetchUserEvents(String login) {
    return fetchList(
        "https://api.github.com/users/" + URLEncoder.encode(login, StandardCharsets.UTF_8) + "/events?per_page=100",
        new TypeReference<List<GitHubEvent>>() {
        });
  }

  public GitHubResult<List<SshKeyItem>> fetchSshKeys() {
    return fetchList("https://api.github.com/user/keys", new TypeReference<List<SshKeyItem>>() {
    });
  }

  public GitHubResult<List<GpgKeyItem>> fetchGpgKeys() {
    return fetchList("https://api.github.com/user/gpg_keys", new TypeReference<List<GpgKeyItem>>() {
    });
  }

  public GitHubResult<List<DependabotAlertItem>> fetchDependabotAlerts(String fullName) {
    GitHubResult<List<DependabotAlertItem>> res = fetchList(
        "https://api.github.com/repos/" + fullName + "/dependabot/alerts?state=open&per_page=10",
        new TypeReference<List<DependabotAlertItem>>() {
        });
    if (res instanceof GitHubResult.Error(var code, var msg) && (code == 403 || code == 404)) {
      return new GitHubResult.Success<>(List.of());
    }
    return res;
  }

  public String fetchTokenScopes() {
    try {
      HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.github.com/user"))
          .timeout(Duration.ofSeconds(10))
          .header("Authorization", "Bearer " + token)
          .header("Accept", "application/vnd.github+json")
          .header("X-GitHub-Api-Version", API_VERSION)
          .GET()
          .build();
      semaphore.acquire();
      HttpResponse<Void> res;
      try {
        res = httpClient.send(req, HttpResponse.BodyHandlers.discarding());
      } finally {
        semaphore.release();
      }
      return res.headers().firstValue("X-OAuth-Scopes").orElse("");
    } catch (Exception e) {
      return "";
    }
  }

  public GitHubResult<Repo> createRepo(
      String name, String description, boolean isPrivate,
      boolean autoInit, String gitignoreTemplate, String licenseTemplate) {
    Map<String, Object> body = new java.util.HashMap<>();
    body.put("name", name);
    body.put("description", description == null ? "" : description);
    body.put("private", isPrivate);
    body.put("auto_init", autoInit);
    if (gitignoreTemplate != null && !gitignoreTemplate.isBlank() && !"None".equals(gitignoreTemplate)) {
      body.put("gitignore_template", gitignoreTemplate);
    }
    if (licenseTemplate != null && !licenseTemplate.isBlank() && !"None".equals(licenseTemplate)) {
      body.put("license_template", licenseTemplate);
    }
    return sendRequest("POST", "https://api.github.com/user/repos", body, Repo.class);
  }

  public GitHubResult<UserProfile> updateUserProfile(String name, String blog, String location, String bio) {
    return sendRequest("PATCH", "https://api.github.com/user", Map.of(
        "name", name == null ? "" : name,
        "blog", blog == null ? "" : blog,
        "location", location == null ? "" : location,
        "bio", bio == null ? "" : bio), UserProfile.class);
  }

  private <T> GitHubResult<T> sendRequest(String method, String url, Object payload, Class<T> responseType) {
    try {
      HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
          .timeout(Duration.ofSeconds(15))
          .header("Authorization", "Bearer " + token)
          .header("Accept", "application/vnd.github+json")
          .header("X-GitHub-Api-Version", API_VERSION);

      if (payload != null) {
        String json = mapper.writeValueAsString(payload);
        builder.header("Content-Type", "application/json")
            .method(method, HttpRequest.BodyPublishers.ofString(json));
      } else {
        builder.method(method, HttpRequest.BodyPublishers.noBody());
      }

      semaphore.acquire();
      HttpResponse<String> response;
      try {
        response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
      } finally {
        semaphore.release();
      }

      int status = response.statusCode();
      if (status == 403 || status == 429) {
        Instant out = response.headers().firstValue("X-RateLimit-Reset")
            .map(val -> Instant.ofEpochSecond(Long.parseLong(val))).orElseGet(() -> Instant.now().plusSeconds(60));
        return new GitHubResult.RateLimited<>(out);
      }
      if (status >= 400) {
        return new GitHubResult.Error<>(status, response.body());
      }
      return new GitHubResult.Success<>(mapper.readValue(response.body(), responseType));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return new GitHubResult.Error<>(-1, "Operacion interrumpida");
    } catch (Exception e) {
      return new GitHubResult.Error<>(-1, e.getMessage());
    }
  }

  private <T> GitHubResult<List<T>> fetchList(String url, TypeReference<List<T>> typeRef) {
    try {
      HttpRequest req = HttpRequest.newBuilder(URI.create(url))
          .timeout(Duration.ofSeconds(15))
          .header("Authorization", "Bearer " + token)
          .header("Accept", "application/vnd.github+json")
          .header("X-GitHub-Api-Version", API_VERSION)
          .GET()
          .build();

      semaphore.acquire();
      HttpResponse<String> response;
      try {
        response = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
      } finally {
        semaphore.release();
      }

      int status = response.statusCode();
      if (status == 409) {
        return new GitHubResult.Success<>(List.of());
      }
      if (status == 403 || status == 429) {
        Instant out = response.headers().firstValue("X-RateLimit-Reset")
            .map(val -> Instant.ofEpochSecond(Long.parseLong(val))).orElseGet(() -> Instant.now().plusSeconds(60));
        return new GitHubResult.RateLimited<>(out);
      }
      if (status >= 400) {
        return new GitHubResult.Error<>(status, response.body());
      }

      List<T> items = mapper.readValue(response.body(), typeRef);
      return new GitHubResult.Success<>(List.copyOf(items));

    } catch (IOException e) {
      return new GitHubResult.Error<>(-1, e.getMessage());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return new GitHubResult.Error<>(-1, "Operacion interrumpida");
    }
  }
}
