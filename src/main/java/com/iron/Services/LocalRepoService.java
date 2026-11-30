package com.iron.Services;

import java.awt.Desktop;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import com.iron.Config.AppConfig;
import com.iron.Records.Repo;

public class LocalRepoService {

  public record LocalStatus(
      boolean cloned,
      Path localPath,
      String currentBranch,
      int uncommittedChanges) {
  }

  public LocalStatus inspect(Repo repo) {
    Path baseDir = AppConfig.getLocalProjectsDir();
    if (!Files.isDirectory(baseDir)) {
      return new LocalStatus(false, null, null, 0);
    }

    Optional<Path> match = findMatchingRepoDir(baseDir, repo);
    if (match.isEmpty()) {
      return new LocalStatus(false, null, null, 0);
    }

    Path repoDir = match.get();
    String branch = readCurrentBranch(repoDir);
    int dirtyCount = countUncommittedChanges(repoDir);
    return new LocalStatus(true, repoDir, branch, dirtyCount);
  }

  private Optional<Path> findMatchingRepoDir(Path baseDir, Repo repo) {
    String targetSlug = repo.fullName().toLowerCase();
    try (Stream<Path> walk = Files.walk(baseDir, 3)) {
      return walk
          .filter(Files::isDirectory)
          .filter(dir -> Files.isDirectory(dir.resolve(".git")))
          .filter(dir -> matchesRemote(dir, targetSlug))
          .findFirst();
    } catch (IOException e) {
      return Optional.empty();
    }
  }

  private boolean matchesRemote(Path repoDir, String targetSlug) {
    Path configFile = repoDir.resolve(".git").resolve("config");
    if (!Files.isRegularFile(configFile))
      return false;
    try {
      String content = Files.readString(configFile).toLowerCase();
      return content.contains("/" + targetSlug + ".git")
          || content.contains(":" + targetSlug + ".git")
          || content.contains("/" + targetSlug + "\n")
          || content.contains(":" + targetSlug + "\n");
    } catch (IOException e) {
      return false;
    }
  }

  private String readCurrentBranch(Path repoDir) {
    Path headFile = repoDir.resolve(".git").resolve("HEAD");
    try {
      if (Files.isRegularFile(headFile)) {
        String line = Files.readString(headFile).trim();
        if (line.startsWith("ref: refs/heads/")) {
          return line.substring("ref: refs/heads/".length());
        }
        return line.length() >= 7 ? line.substring(0, 7) : line;
      }
    } catch (IOException ignored) {
    }
    return "unknown";
  }

  private int countUncommittedChanges(Path repoDir) {
    try {
      Process proc = new ProcessBuilder("git", "status", "--porcelain")
          .directory(repoDir.toFile())
          .redirectErrorStream(true)
          .start();
      int lines = 0;
      try (BufferedReader reader = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
        while (reader.readLine() != null) {
          lines++;
        }
      }
      proc.waitFor(5, TimeUnit.SECONDS);
      return lines;
    } catch (Exception e) {
      return 0;
    }
  }

  public String cloneRepo(Repo repo, Path targetParentDir) {
    try {
      Files.createDirectories(targetParentDir);
      Process proc = new ProcessBuilder("git", "clone", repo.clone_url())
          .directory(targetParentDir.toFile())
          .redirectErrorStream(true)
          .start();
      String output = new String(proc.getInputStream().readAllBytes());
      int exit = proc.waitFor();
      return exit == 0 ? "Cloned into " + targetParentDir.resolve(repo.name()) : "Clone failed: " + output;
    } catch (Exception e) {
      return "Error: " + e.getMessage();
    }
  }

  public String pullRepo(Path repoDir) {
    try {
      Process proc = new ProcessBuilder("git", "pull", "--ff-only")
          .directory(repoDir.toFile())
          .redirectErrorStream(true)
          .start();
      String output = new String(proc.getInputStream().readAllBytes()).trim();
      int exit = proc.waitFor();
      return exit == 0 ? (output.isEmpty() ? "Already up to date." : output) : "Pull failed: " + output;
    } catch (Exception e) {
      return "Error: " + e.getMessage();
    }
  }

  public void openFolder(Path repoDir) {
    try {
      if (Desktop.isDesktopSupported()) {
        Desktop.getDesktop().open(repoDir.toFile());
      } else {
        new ProcessBuilder("xdg-open", repoDir.toAbsolutePath().toString()).start();
      }
    } catch (Exception ignored) {
    }
  }

  public void openTerminal(Path repoDir) {
    String dir = repoDir.toAbsolutePath().toString();
    String[] candidates = { "warp-terminal", "konsole", "gnome-terminal", "kitty", "alacritty", "x-terminal-emulator" };
    for (String term : candidates) {
      try {
        if (term.equals("warp-terminal")) {
          new ProcessBuilder(term, dir).start();
        } else {
          new ProcessBuilder(term, "--working-directory=" + dir).start();
        }
        return;
      } catch (IOException ignored) {
      }
    }
  }
}
