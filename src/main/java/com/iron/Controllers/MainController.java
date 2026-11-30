package com.iron.Controllers;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import com.iron.Config.AppConfig;
import com.iron.Records.DependabotAlertItem;
import com.iron.Records.GitHubEvent;
import com.iron.Records.GitHubResult;
import com.iron.Records.GpgKeyItem;
import com.iron.Records.OrgItem;
import com.iron.Records.RateLimitResponse;
import com.iron.Records.Repo;
import com.iron.Records.SshKeyItem;
import com.iron.Records.UserProfile;
import com.iron.Services.GitHubService;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Arc;
import javafx.scene.shape.Circle;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;

public class MainController {

  private static final DateTimeFormatter DATE_FMT = DateTimeFormatter
      .ofPattern("MMM dd, yyyy")
      .withZone(ZoneId.systemDefault());
  private static final DateTimeFormatter TIME_FMT = DateTimeFormatter
      .ofPattern("HH:mm")
      .withZone(ZoneId.systemDefault());

  @FXML
  private BorderPane root;
  @FXML
  private TabPane tabs;
  @FXML
  private RepositoriesController repositoriesController;

  private final GitHubService service = new GitHubService();
  private UserProfile currentProfile;
  private List<Repo> cachedRepos = List.of();
  private List<GitHubEvent> latestEvents = List.of();
  private List<DependabotAlertItem> latestAlerts = List.of();
  private Image cachedAvatar;
  private List<Button> mainNavButtons = List.of();

  @FXML
  public void initialize() {
    wireSidebar();
    wireTopbar();
    wireOverviewButtons();
    wireActivityButtons();
    wireSecurityButtons();
    wireSettingsButtons();
    wireRepositoriesNewButton();

    tabs.getSelectionModel().selectedIndexProperty().addListener((obs, oldIdx, newIdx) -> {
      updateSidebarActive(newIdx.intValue());
    });

    root.sceneProperty().addListener((obs, oldScene, newScene) -> {
      if (newScene != null) {
        Node topbarSearch = root.lookup(".topbar .search-field");
        if (topbarSearch instanceof TextField tf) {
          newScene.getAccelerators().put(
              new KeyCodeCombination(KeyCode.K, KeyCombination.CONTROL_DOWN),
              tf::requestFocus);
        }
      }
    });

    loadAllData();
  }

  private void wireSidebar() {
    Node sidebar = root.getLeft();
    if (sidebar == null)
      return;

    List<Button> allButtons = sidebar.lookupAll(".nav-item").stream()
        .filter(Button.class::isInstance)
        .map(Button.class::cast)
        .toList();

    List<String> tabNames = List.of("Overview", "Repositories", "Activity", "Security", "Settings");
    mainNavButtons = allButtons.stream()
        .filter(b -> tabNames.contains(b.getText()))
        .toList();

    for (Button btn : allButtons) {
      String text = btn.getText();
      int tabIdx = tabNames.indexOf(text);
      if (tabIdx >= 0) {
        btn.setOnAction(e -> selectTab(tabIdx));
      } else if ("Starred repositories".equals(text) || "Pull requests".equals(text)) {
        btn.setOnAction(e -> selectTab(1));
      } else if ("Issues".equals(text)) {
        btn.setOnAction(e -> openUrl("https://github.com/issues"));
      }
    }

    Node signOut = sidebar.lookup(".link-button");
    if (signOut instanceof Button btn) {
      btn.setOnAction(e -> showInfo("Session", "Token is configured via application.properties."));
    }
  }

  private void wireTopbar() {
    Node topbar = root.lookup(".topbar");
    if (topbar == null)
      return;

    if (topbar.lookup(".search-field") instanceof TextField searchField) {
      searchField.setOnAction(e -> {
        String q = searchField.getText();
        selectTab(1);
        if (repositoriesController != null) {
          if (RepositoriesController.normalizeRepoSlug(q) != null) {
            repositoriesController.openExternalRepo(q);
          } else {
            repositoriesController.searchOrExplore(q);
          }
        }
      });
    }

    if (topbar.lookup(".button-primary") instanceof Button newRepoBtn) {
      newRepoBtn.setOnAction(e -> openNewRepoDialog());
    }
  }

  private void wireRepositoriesNewButton() {
    Node reposRoot = tabs.getTabs().get(1).getContent();
    if (reposRoot == null)
      return;
    for (Node n : reposRoot.lookupAll(".button-primary")) {
      if (n instanceof Button btn && "New repository".equals(btn.getText())) {
        btn.setOnAction(e -> openNewRepoDialog());
      }
    }
  }

  private void wireOverviewButtons() {
    Node overview = tabs.getTabs().get(0).getContent();
    if (overview == null)
      return;

    if (overview.lookup("#overviewRefresh") instanceof Button refreshBtn) {
      refreshBtn.setOnAction(e -> loadAllData());
    }

    for (Node n : overview.lookupAll(".button, .link-button, .button-secondary")) {
      if (n instanceof Button btn) {
        switch (btn.getText()) {
          case "View all" -> btn.setOnAction(e -> selectTab(1));
          case "View timeline" -> btn.setOnAction(e -> selectTab(2));
          case "Review security settings" -> btn.setOnAction(e -> selectTab(3));
          case "Edit profile" -> btn.setOnAction(e -> selectTab(4));
          default -> {
          }
        }
      }
    }
  }

  private void wireActivityButtons() {
    Node activity = tabs.getTabs().get(2).getContent();
    if (activity == null)
      return;

    for (Node n : activity.lookupAll(".button, .link-button, .button-secondary")) {
      if (n instanceof Button btn) {
        switch (btn.getText()) {
          case "View all" -> btn.setOnAction(e -> selectTab(1));
          case "Export CSV" -> btn.setOnAction(e -> exportActivityCsv());
          default -> {
          }
        }
      }
    }
  }

  private void wireSecurityButtons() {
    Node security = tabs.getTabs().get(3).getContent();
    if (security == null)
      return;

    for (Node n : security.lookupAll(".button, .link-button, .button-secondary, .button-primary")) {
      if (n instanceof Button btn) {
        switch (btn.getText()) {
          case "Security log", "View log" -> btn.setOnAction(e -> openUrl("https://github.com/settings/security-log"));
          case "View alerts" -> btn.setOnAction(e -> showDependabotAlertsDialog());
          case "Manage" -> btn.setOnAction(e -> openUrl("https://github.com/settings/applications"));
          case "Revoke" -> btn.setOnAction(e -> openUrl("https://github.com/settings/sessions"));
          case "Review" -> btn.setOnAction(e -> openUrl("https://github.com/settings/security"));
          case "Run checkup" -> btn.setOnAction(e -> {
            loadRateLimit();
            if (currentProfile != null) {
              loadSecurityData(currentProfile, cachedRepos);
            }
            showInfo("Security Checkup", "Refreshed 2FA, SSH/GPG keys, token scopes and Dependabot alerts.");
          });
          default -> {
          }
        }
      }
    }
  }

  private void wireSettingsButtons() {
    Node settings = tabs.getTabs().get(4).getContent();
    if (settings == null)
      return;

    for (Node n : settings.lookupAll(".button, .link-button, .button-secondary, .button-primary")) {
      if (n instanceof Button btn) {
        switch (btn.getText()) {
          case "Save changes" -> btn.setOnAction(e -> saveProfileSettings(settings));
          case "Discard" -> btn.setOnAction(e -> populateSettings(currentProfile));
          case "View profile" -> btn.setOnAction(e -> {
            if (currentProfile != null && currentProfile.login() != null) {
              openUrl("https://github.com/" + currentProfile.login());
            }
          });
          case "Copy" -> btn.setOnAction(e -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(AppConfig.getGithubToken());
            Clipboard.getSystemClipboard().setContent(content);
            btn.setText("Copied!");
          });
          default -> {
          }
        }
      }
    }
  }

  private void selectTab(int index) {
    tabs.getSelectionModel().select(index);
    updateSidebarActive(index);
  }

  private void updateSidebarActive(int activeIndex) {
    for (int i = 0; i < mainNavButtons.size(); i++) {
      Button btn = mainNavButtons.get(i);
      btn.getStyleClass().remove("nav-item-active");
      if (i == activeIndex) {
        btn.getStyleClass().add("nav-item-active");
      }
    }
  }

  private void loadAllData() {
    setLabelText(tabs.getTabs().get(0).getContent(), "#overviewStatus", "Syncing GitHub…");
    loadRateLimit();

    Thread.ofVirtual().start(() -> {
      var profileRes = service.fetchUserProfile();
      var reposRes = service.fetchAllRepos();
      var orgsRes = service.fetchOrgs();

      Platform.runLater(() -> {
        if (reposRes instanceof GitHubResult.Success(var repos)) {
          this.cachedRepos = repos;
          populateOverviewRepos(repos);
        }
        if (profileRes instanceof GitHubResult.Success(var profile)) {
          this.currentProfile = profile;
          populateUserIdentity(profile);
          populateSettings(profile);
          loadUserEvents(profile.login());
          loadSecurityData(profile, cachedRepos);
        } else if (profileRes instanceof GitHubResult.Error(var code, var msg)) {
          setLabelText(tabs.getTabs().get(0).getContent(), "#overviewStatus", "Error (" + code + "): " + msg);
        }
        if (orgsRes instanceof GitHubResult.Success(var orgs)) {
          populateOverviewOrgs(orgs);
        }
        setLabelText(tabs.getTabs().get(0).getContent(), "#overviewStatus",
            "Synced at " + TIME_FMT.format(Instant.now()));
      });
    });
  }

  private void loadRateLimit() {
    Thread.ofVirtual().start(() -> {
      var res = service.fetchRateLimit();
      Platform.runLater(() -> {
        if (res instanceof GitHubResult.Success(var rl)
            && rl.resources() != null && rl.resources().core() != null) {
          var core = rl.resources().core();
          Node sidebar = root.getLeft();
          setLabelText(sidebar, "#apiUsageValue", core.remaining() + " / " + core.limit());
          if (sidebar != null && sidebar.lookup("#apiUsageBar") instanceof ProgressBar bar && core.limit() > 0) {
            bar.setProgress((double) core.remaining() / core.limit());
          }
          setLabelText(sidebar, "#apiUsageDetail", core.remaining() + " requests remaining");
          setLabelText(sidebar, "#apiUsageReset", "Resets at " + TIME_FMT.format(Instant.ofEpochSecond(core.reset())));
          setLabelText(sidebar, "#apiStatus", "Connected");
        }
      });
    });
  }

  private void loadUserEvents(String login) {
    if (login == null || login.isBlank())
      return;
    Thread.ofVirtual().start(() -> {
      var res = service.fetchUserEvents(login);
      Platform.runLater(() -> {
        if (res instanceof GitHubResult.Success(var events)) {
          populateEvents(events);
        }
      });
    });
  }

  private void populateUserIdentity(UserProfile profile) {
    String displayName = (profile.name() != null && !profile.name().isBlank()) ? profile.name() : profile.login();
    String initials = computeInitials(displayName);
    String handle = "@" + profile.login();

    Node sidebar = root.getLeft();
    setLabelText(sidebar, "#sidebarInitials", initials);
    setLabelText(sidebar, "#sidebarName", displayName);
    setLabelText(sidebar, "#sidebarHandle", handle);

    Node topbar = root.lookup(".topbar");
    setLabelText(topbar, "#topbarCrumb", profile.login());
    setLabelText(topbar, "#topbarInitials", initials);

    Node overview = tabs.getTabs().get(0).getContent();
    setLabelText(overview, "#heroInitials", initials);
    setLabelText(overview, "#heroName", displayName);
    setLabelText(overview, "#heroHandle", handle);
    setLabelText(overview, "#heroBio",
        profile.bio() != null && !profile.bio().isBlank() ? profile.bio() : "No bio set.");
    setLabelText(overview, "#heroLocation",
        profile.location() != null && !profile.location().isBlank() ? profile.location() : "Earth");
    setLabelText(overview, "#heroBlog",
        profile.blog() != null && !profile.blog().isBlank() ? profile.blog() : "github.com/" + profile.login());
    setLabelText(overview, "#heroJoined",
        profile.createdAt() != null ? "Joined " + DATE_FMT.format(profile.createdAt()) : "");

    int totalRepos = profile.publicRepos() + profile.totalPrivateRepos();
    setLabelText(overview, "#statRepos", String.valueOf(totalRepos));
    setLabelText(overview, "#statFollowers", String.valueOf(profile.followers()));
    setLabelText(overview, "#statFollowing", String.valueOf(profile.following()));
    setLabelText(overview, "#overviewFooterLogin", "Connected as " + handle);

    if (profile.avatarUrl() != null && !profile.avatarUrl().isBlank()) {
      if (cachedAvatar == null || !profile.avatarUrl().equals(cachedAvatar.getUrl())) {
        cachedAvatar = new Image(profile.avatarUrl(), true);
      }
      applyAvatar(sidebar, cachedAvatar, 38.0);
      applyAvatar(topbar, cachedAvatar, 30.0);
      applyAvatar(overview, cachedAvatar, 68.0);
      applyAvatar(tabs.getTabs().get(4).getContent(), cachedAvatar, 64.0);
    }
  }

  private void applyAvatar(Node container, Image image, double size) {
    if (container == null || image == null)
      return;
    if (!(container.lookup(".avatar") instanceof StackPane avatarBox))
      return;

    Runnable attach = () -> {
      if (image.isError())
        return;
      avatarBox.getChildren().removeIf(ImageView.class::isInstance);
      ImageView iv = new ImageView(image);
      iv.setFitWidth(size);
      iv.setFitHeight(size);
      iv.setPreserveRatio(false);
      iv.setSmooth(true);
      iv.setClip(new Circle(size / 2.0, size / 2.0, size / 2.0));
      avatarBox.getChildren().addFirst(iv);
      if (avatarBox.lookup(".avatar-initials") instanceof Label lbl) {
        lbl.setVisible(false);
      }
    };

    if (image.getProgress() >= 1.0) {
      attach.run();
    } else {
      image.progressProperty().addListener((obs, oldVal, newVal) -> {
        if (newVal.doubleValue() >= 1.0) {
          Platform.runLater(attach);
        }
      });
    }
  }

  private void populateOverviewRepos(List<Repo> repos) {
    Node overview = tabs.getTabs().get(0).getContent();
    if (overview == null)
      return;

    int totalStars = repos.stream().mapToInt(Repo::stargazersCount).sum();
    setLabelText(overview, "#statStars", String.valueOf(totalStars));
    setLabelText(overview, "#statRepos", String.valueOf(repos.size()));

    if (overview.lookup("#overviewRepos") instanceof VBox box) {
      box.getChildren().clear();
      repos.stream()
          .sorted(Comparator.comparingInt(Repo::stargazersCount).reversed())
          .limit(4)
          .forEach(repo -> {
            VBox row = new VBox(4.0);
            row.getStyleClass().add("timeline-item");
            row.setCursor(Cursor.HAND);
            row.setOnMouseClicked(e -> {
              selectTab(1);
              if (repositoriesController != null) {
                repositoriesController.openDetail(repo);
              }
            });

            HBox top = new HBox(8.0);
            top.setAlignment(Pos.CENTER_LEFT);
            Label name = new Label(repo.name());
            name.getStyleClass().add("setting-title");
            Label vis = new Label(repo.isPrivate() ? "Private" : "Public");
            vis.getStyleClass().add(repo.isPrivate() ? "badge-warning" : "badge-outline");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            Label stars = new Label("★ " + repo.stargazersCount());
            stars.getStyleClass().add("setting-desc");
            top.getChildren().addAll(name, vis, spacer, stars);

            String descText = (repo.description() != null && !repo.description().isBlank())
                ? repo.description()
                : (repo.language() != null ? repo.language() : "Repository");
            Label desc = new Label(descText);
            desc.getStyleClass().add("setting-desc");
            desc.setWrapText(true);

            row.getChildren().addAll(top, desc);
            box.getChildren().add(row);
          });
    }
  }

  private void populateOverviewOrgs(List<OrgItem> orgs) {
    Node overview = tabs.getTabs().get(0).getContent();
    if (overview != null && overview.lookup("#overviewOrgs") instanceof VBox box) {
      box.getChildren().clear();
      if (orgs.isEmpty()) {
        Label empty = new Label("No organizations found.");
        empty.getStyleClass().add("setting-desc");
        box.getChildren().add(empty);
        return;
      }
      for (OrgItem org : orgs) {
        HBox row = new HBox(10.0);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("security-row");
        Label name = new Label("@" + org.login());
        name.getStyleClass().add("setting-title");
        row.getChildren().add(name);
        box.getChildren().add(row);
      }
    }
  }

  private void populateEvents(List<GitHubEvent> events) {
    this.latestEvents = events;
    Node overview = tabs.getTabs().get(0).getContent();
    if (overview != null && overview.lookup("#overviewActivity") instanceof VBox box) {
      box.getChildren().clear();
      events.stream().limit(5).forEach(ev -> box.getChildren().add(createEventRow(ev)));
    }

    Node activity = tabs.getTabs().get(2).getContent();
    if (activity != null && activity.lookup("#activityList") instanceof VBox listBox) {
      listBox.getChildren().clear();
      if (events.isEmpty()) {
        Label empty = new Label("No recent public events.");
        empty.getStyleClass().add("setting-desc");
        listBox.getChildren().add(empty);
      } else {
        events.forEach(ev -> listBox.getChildren().add(createEventRow(ev)));
      }
    }

    if (activity != null && activity.lookup("#activityRepoBox") instanceof VBox repoBox) {
      repoBox.getChildren().clear();
      Map<String, Long> byRepo = events.stream()
          .filter(e -> e.repo() != null && e.repo().name() != null)
          .collect(Collectors.groupingBy(e -> e.repo().name(), Collectors.counting()));
      long max = byRepo.values().stream().mapToLong(Long::longValue).max().orElse(1);

      byRepo.entrySet().stream()
          .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()))
          .limit(5)
          .forEach(entry -> {
            VBox row = new VBox(4.0);
            HBox top = new HBox();
            Label name = new Label(entry.getKey());
            name.getStyleClass().add("setting-title");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            Label count = new Label(entry.getValue() + " events");
            count.getStyleClass().add("setting-desc");
            top.getChildren().addAll(name, spacer, count);

            ProgressBar bar = new ProgressBar((double) entry.getValue() / max);
            bar.setMaxWidth(Double.MAX_VALUE);
            bar.getStyleClass().add("usage-bar");

            row.getChildren().addAll(top, bar);
            repoBox.getChildren().add(row);
          });
    }

    updateActivityStats(overview, activity, events);
  }

  private void updateActivityStats(Node overview, Node activity, List<GitHubEvent> events) {
    ZoneId zone = ZoneId.systemDefault();
    LocalDate today = LocalDate.now(zone);
    Map<LocalDate, Long> countsByDate = events.stream()
        .filter(e -> e.createdAt() != null)
        .collect(Collectors.groupingBy(e -> e.createdAt().atZone(zone).toLocalDate(), Collectors.counting()));

    int currentStreak = 0;
    LocalDate cursor = countsByDate.containsKey(today) ? today : today.minusDays(1);
    while (countsByDate.getOrDefault(cursor, 0L) > 0) {
      currentStreak++;
      cursor = cursor.minusDays(1);
    }

    int longestStreak = 0;
    int running = 0;
    for (int i = 167; i >= 0; i--) {
      if (countsByDate.getOrDefault(today.minusDays(i), 0L) > 0) {
        running++;
        if (running > longestStreak)
          longestStreak = running;
      } else {
        running = 0;
      }
    }

    long bestDay = countsByDate.values().stream().mapToLong(Long::longValue).max().orElse(0);
    long prEvents = events.stream()
        .filter(e -> "PullRequestEvent".equals(e.type()) || "PullRequestReviewEvent".equals(e.type()))
        .count();

    updateHeatmapGrid(overview, countsByDate, today, 15);
    updateHeatmapGrid(activity, countsByDate, today, 23);

    if (overview != null) {
      for (Node n : overview.lookupAll(".contribution-count")) {
        if (n instanceof Label lbl) {
          lbl.setText(String.valueOf(events.size()));
          break;
        }
      }
    }

    if (activity != null) {
      List<Node> miniStats = activity.lookupAll(".mini-stat").stream().toList();
      if (miniStats.size() >= 4) {
        setLabelText(miniStats.get(0), ".mini-stat-value", String.valueOf(events.size()));
        setLabelText(miniStats.get(1), ".mini-stat-value", String.valueOf(currentStreak));
        setLabelText(miniStats.get(2), ".mini-stat-value", String.valueOf(longestStreak));
        setLabelText(miniStats.get(3), ".mini-stat-value", String.valueOf(prEvents));
      }

      for (Node n : activity.lookupAll(".setting-desc")) {
        if (n instanceof Label lbl) {
          if (lbl.getText().startsWith("Current streak:")) {
            lbl.setText("Current streak: " + currentStreak + " days");
          } else if (lbl.getText().startsWith("Best day:")) {
            lbl.setText("Best day: " + bestDay + " events");
          }
        }
      }

      updateWeekChart(activity, countsByDate, today);
    }
  }

  private void updateHeatmapGrid(Node container, Map<LocalDate, Long> countsByDate, LocalDate today, int maxCol) {
    if (container == null || !(container.lookup(".heatmap") instanceof GridPane grid))
      return;

    for (Node cell : grid.getChildren()) {
      Integer col = GridPane.getColumnIndex(cell);
      Integer row = GridPane.getRowIndex(cell);
      if (col == null || row == null)
        continue;
      long daysAgo = (long) (maxCol - col) * 7L + (6 - row);
      long count = countsByDate.getOrDefault(today.minusDays(daysAgo), 0L);

      cell.getStyleClass().removeAll("heat-0", "heat-1", "heat-2", "heat-3", "heat-4");
      String level = count == 0 ? "heat-0"
          : count == 1 ? "heat-1"
              : count <= 3 ? "heat-2"
                  : count <= 6 ? "heat-3" : "heat-4";
      cell.getStyleClass().add(level);
    }
  }

  private void updateWeekChart(Node activity, Map<LocalDate, Long> countsByDate, LocalDate today) {
    List<Node> cols = activity.lookupAll(".week-col").stream().toList();
    if (cols.size() != 7)
      return;

    long[] dayCounts = new long[7];
    long max = 1;
    long total = 0;
    int bestIdx = 0;
    for (int i = 0; i < 7; i++) {
      dayCounts[i] = countsByDate.getOrDefault(today.minusDays(6 - i), 0L);
      total += dayCounts[i];
      if (dayCounts[i] > max)
        max = dayCounts[i];
      if (dayCounts[i] > dayCounts[bestIdx])
        bestIdx = i;
    }

    for (int i = 0; i < 7; i++) {
      Node col = cols.get(i);
      LocalDate day = today.minusDays(6 - i);
      if (col.lookup(".week-bar") instanceof Region bar) {
        double h = dayCounts[i] == 0 ? 12.0 : 18.0 + (66.0 * dayCounts[i] / max);
        bar.setPrefHeight(h);
        bar.getStyleClass().removeAll("week-bar-hot", "week-bar-muted");
        if (dayCounts[i] == 0) {
          bar.getStyleClass().add("week-bar-muted");
        } else if (dayCounts[i] == max && max > 0) {
          bar.getStyleClass().add("week-bar-hot");
        }
      }
      if (col.lookup(".week-label") instanceof Label lbl) {
        lbl.setText(day.getDayOfWeek().getDisplayName(TextStyle.NARROW, Locale.ENGLISH));
      }
    }

    LocalDate bestDay = today.minusDays(6 - bestIdx);
    String bestDayName = bestDay.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    for (Node n : activity.lookupAll(".setting-title")) {
      if (n instanceof Label lbl && lbl.getText().contains("contributions")) {
        lbl.setText(bestDayName + " · " + dayCounts[bestIdx] + " events");
      }
    }
    List<Node> counts = activity.lookupAll(".contribution-count").stream().toList();
    if (counts.size() >= 2 && counts.get(1) instanceof Label weekTotal) {
      weekTotal.setText(String.valueOf(total));
    }
  }

  private void exportActivityCsv() {
    FileChooser chooser = new FileChooser();
    chooser.setTitle("Export Activity CSV");
    chooser.setInitialFileName("github-activity.csv");
    chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV Files", "*.csv"));
    File file = chooser.showSaveDialog(root.getScene().getWindow());
    if (file == null)
      return;

    StringBuilder sb = new StringBuilder("id,type,repo,created_at\n");
    for (GitHubEvent ev : latestEvents) {
      String repoName = ev.repo() != null && ev.repo().name() != null ? ev.repo().name() : "";
      sb.append(ev.id()).append(',')
          .append(ev.type()).append(',')
          .append(repoName).append(',')
          .append(ev.createdAt() != null ? ev.createdAt() : "")
          .append('\n');
    }
    try {
      Files.writeString(file.toPath(), sb.toString());
      showInfo("Export Complete", "Saved " + latestEvents.size() + " events to " + file.getName());
    } catch (IOException e) {
      showInfo("Export Failed", e.getMessage());
    }
  }

  private void loadSecurityData(UserProfile profile, List<Repo> repos) {
    Thread.ofVirtual().start(() -> {
      var sshRes = service.fetchSshKeys();
      var gpgRes = service.fetchGpgKeys();
      String scopesHeader = service.fetchTokenScopes();

      List<Repo> ownedSample = repos.stream()
          .filter(r -> r.owner() != null && profile.login().equalsIgnoreCase(r.owner().login()))
          .limit(6)
          .toList();
      List<DependabotAlertItem> alerts = new java.util.ArrayList<>();
      for (Repo r : ownedSample) {
        if (service.fetchDependabotAlerts(r.fullName()) instanceof GitHubResult.Success(var repoAlerts)) {
          alerts.addAll(repoAlerts);
        }
      }

      Platform.runLater(() -> {
        List<SshKeyItem> sshKeys = sshRes instanceof GitHubResult.Success(var sk) ? sk : List.of();
        List<GpgKeyItem> gpgKeys = gpgRes instanceof GitHubResult.Success(var gk) ? gk : List.of();
        this.latestAlerts = List.copyOf(alerts);

        boolean twoFactor = profile.twoFactorAuthentication();
        long criticalCount = alerts.stream()
            .filter(a -> a.securityAdvisory() != null
                && ("critical".equalsIgnoreCase(a.securityAdvisory().severity())
                    || "high".equalsIgnoreCase(a.securityAdvisory().severity())))
            .count();
        long moderateCount = alerts.stream()
            .filter(a -> a.securityAdvisory() != null
                && ("medium".equalsIgnoreCase(a.securityAdvisory().severity())
                    || "moderate".equalsIgnoreCase(a.securityAdvisory().severity())))
            .count();
        long lowCount = alerts.size() - criticalCount - moderateCount;

        int score = 25
            + (twoFactor ? 35 : 0)
            + (!sshKeys.isEmpty() ? 20 : 0)
            + (!gpgKeys.isEmpty() ? 10 : 0)
            + (criticalCount == 0 ? 10 : 0);

        Node security = tabs.getTabs().get(3).getContent();
        if (security != null) {
          setLabelText(security, "#securityScoreNumber", String.valueOf(score));
          if (security.lookup("#securityScoreArc") instanceof Arc arc) {
            arc.setLength(-360.0 * score / 100.0);
          }
          setLabelText(security, "#securityHeroTitle",
              score >= 80 ? "Strong protection" : score >= 50 ? "Moderate protection" : "Needs attention");
          setLabelText(security, "#securityHeroBadge", score + "/100");
          setLabelText(security, "#securityHeroDesc",
              "2FA is " + (twoFactor ? "enabled" : "not reported as active")
                  + " · " + sshKeys.size() + " SSH key(s) · "
                  + gpgKeys.size() + " GPG key(s) · "
                  + alerts.size() + " open Dependabot alert(s) across " + ownedSample.size() + " scanned repositories.");
          setLabelText(security, "#securityLastCheckup", "Last checkup: " + TIME_FMT.format(Instant.now()));
          setLabelText(security, "#securityAlertsBadge",
              criticalCount == 0 ? "No critical alerts" : criticalCount + " critical alerts");

          setLabelText(security, "#secStat2fa", twoFactor ? "On" : "Off");
          setLabelText(security, "#secStatSsh", String.valueOf(sshKeys.size()));
          setLabelText(security, "#secStatAlerts", String.valueOf(alerts.size()));

          int passedChecks = 2 + (twoFactor ? 1 : 0) + (!sshKeys.isEmpty() ? 1 : 0)
              + (!gpgKeys.isEmpty() ? 1 : 0) + (criticalCount == 0 ? 1 : 0);
          setLabelText(security, "#securityChecklistCount", passedChecks + " of 6");

          for (Node n : security.lookupAll(".security-row")) {
            if (n.lookup(".setting-title") instanceof Label title) {
              switch (title.getText()) {
                case "Two-factor authentication" -> {
                  setLabelText(n, ".badge-success", twoFactor ? "On" : "Off");
                  setLabelText(n, ".setting-desc",
                      twoFactor ? "Active on your GitHub account" : "Enable or verify 2FA in GitHub settings");
                }
                case "SSH keys" -> setLabelText(n, ".setting-desc", sshKeys.size() + " SSH key(s) registered");
                case "Signed-in devices" -> {
                  title.setText("GPG commit signing keys");
                  setLabelText(n, ".setting-desc", gpgKeys.size() + " GPG key(s) registered");
                }
                case "Secret scanning" -> {
                  setLabelText(n, ".setting-desc", "Scanned " + ownedSample.size() + " owned repositories");
                  setLabelText(n, ".badge-success", criticalCount == 0 ? "Clean" : alerts.size() + " alerts");
                }
                default -> {
                }
              }
            }
          }

          populateSecurityKeysCard(security, sshKeys, gpgKeys);
          populateTokenScopesCard(security, scopesHeader);
          populateSecurityEvents(security, sshKeys, gpgKeys, alerts.size());

          setLabelText(security, "#dependabotSubtitle", "Scanned " + ownedSample.size() + " owned repositories");
          setLabelText(security, "#dependabotTotalBadge", String.valueOf(alerts.size()));
          setLabelText(security, "#dependabotCritical", String.valueOf(criticalCount));
          setLabelText(security, "#dependabotModerate", String.valueOf(moderateCount));
          setLabelText(security, "#dependabotLow", String.valueOf(lowCount));
          setLabelText(security, "#dependabotStatusText",
              alerts.isEmpty() ? "No open alerts found" : alerts.size() + " open alert(s) found");
        }

        Node overview = tabs.getTabs().get(0).getContent();
        if (overview != null) {
          for (Node n : overview.lookupAll(".security-row")) {
            if (n.lookup(".setting-title") instanceof Label title) {
              if ("Two-factor authentication".equals(title.getText())) {
                setLabelText(n, ".badge-success", twoFactor ? "On" : "Off");
              } else if ("SSH keys".equals(title.getText())) {
                setLabelText(n, ".security-value", sshKeys.size() + " keys");
              }
            }
          }
        }
      });
    });
  }

  private void populateSecurityKeysCard(Node security, List<SshKeyItem> sshKeys, List<GpgKeyItem> gpgKeys) {
    setLabelText(security, "#sshKeysCount", String.valueOf(sshKeys.size() + gpgKeys.size()));
    if (!(security.lookup("#sshKeysListBox") instanceof VBox box))
      return;
    box.getChildren().clear();

    if (sshKeys.isEmpty() && gpgKeys.isEmpty()) {
      Label empty = new Label("No SSH or GPG keys returned for this token.");
      empty.getStyleClass().add("setting-desc");
      empty.setWrapText(true);
      box.getChildren().add(empty);
      return;
    }

    for (SshKeyItem key : sshKeys.stream().limit(4).toList()) {
      box.getChildren().add(createKeyRow("SSH", key.title(),
          key.createdAt() != null ? "Added " + DATE_FMT.format(key.createdAt()) : "SSH key",
          "https://github.com/settings/keys"));
    }
    for (GpgKeyItem key : gpgKeys.stream().limit(2).toList()) {
      String label = key.name() != null && !key.name().isBlank() ? key.name() : ("GPG " + key.keyId());
      box.getChildren().add(createKeyRow("GPG", label,
          key.createdAt() != null ? "Added " + DATE_FMT.format(key.createdAt()) : "GPG key",
          "https://github.com/settings/keys"));
    }
  }

  private HBox createKeyRow(String badgeText, String title, String subtitle, String url) {
    HBox row = new HBox(10.0);
    row.setAlignment(Pos.CENTER_LEFT);
    row.getStyleClass().add("session-row");

    StackPane icon = new StackPane();
    icon.setMinSize(32, 32);
    icon.setMaxSize(32, 32);
    icon.getStyleClass().addAll("session-icon", "SSH".equals(badgeText) ? "session-icon-purple" : "session-icon-green");
    Label glyph = new Label(badgeText);
    glyph.getStyleClass().add("session-glyph");
    icon.getChildren().add(glyph);

    VBox text = new VBox(2.0);
    HBox.setHgrow(text, Priority.ALWAYS);
    Label titleLbl = new Label(title != null && !title.isBlank() ? title : badgeText + " key");
    titleLbl.getStyleClass().add("setting-title");
    Label subLbl = new Label(subtitle);
    subLbl.getStyleClass().add("setting-desc");
    text.getChildren().addAll(titleLbl, subLbl);

    Button openBtn = new Button("Manage");
    openBtn.getStyleClass().add("link-button");
    openBtn.setOnAction(e -> openUrl(url));

    row.getChildren().addAll(icon, text, openBtn);
    return row;
  }

  private void populateTokenScopesCard(Node security, String scopesHeader) {
    String token = AppConfig.getGithubToken();
    boolean isFineGrained = token.startsWith("github_pat_");
    setLabelText(security, "#tokenTypeBadge", isFineGrained ? "Fine-grained" : "Classic PAT");

    if (!(security.lookup("#tokenScopesBox") instanceof VBox box))
      return;
    box.getChildren().clear();

    String scopesText = (scopesHeader != null && !scopesHeader.isBlank())
        ? scopesHeader
        : (isFineGrained ? "Fine-grained permissions (managed on GitHub)" : "No OAuth scopes header returned");

    Label scopeLbl = new Label("Scopes: " + scopesText);
    scopeLbl.getStyleClass().add("setting-desc");
    scopeLbl.setWrapText(true);

    Button manageBtn = new Button("Manage tokens on GitHub ↗");
    manageBtn.getStyleClass().add("button-secondary");
    manageBtn.setMaxWidth(Double.MAX_VALUE);
    manageBtn.setOnAction(e -> openUrl("https://github.com/settings/tokens"));

    box.getChildren().addAll(scopeLbl, manageBtn);
  }

  private void populateSecurityEvents(Node security, List<SshKeyItem> sshKeys, List<GpgKeyItem> gpgKeys, int alertCount) {
    if (!(security.lookup("#securityEventsBox") instanceof VBox box))
      return;
    box.getChildren().clear();

    box.getChildren().add(createSecurityEventRow("CHK", "timeline-icon-green",
        "Security checkup completed", "Live API audit · " + TIME_FMT.format(Instant.now())));

    for (SshKeyItem key : sshKeys.stream().limit(3).toList()) {
      String date = key.createdAt() != null ? DATE_FMT.format(key.createdAt()) : "";
      box.getChildren().add(createSecurityEventRow("SSH", "timeline-icon-purple",
          "SSH key registered: " + key.title(), date.isEmpty() ? "Active SSH key" : "Added " + date));
    }

    for (GpgKeyItem key : gpgKeys.stream().limit(2).toList()) {
      String date = key.createdAt() != null ? DATE_FMT.format(key.createdAt()) : "";
      box.getChildren().add(createSecurityEventRow("GPG", "timeline-icon-blue",
          "GPG key registered: " + (key.keyId() != null ? key.keyId() : "key"),
          date.isEmpty() ? "Active GPG key" : "Added " + date));
    }

    box.getChildren().add(createSecurityEventRow("DEP", "timeline-icon-orange",
        "Dependabot repository scan", alertCount + " open alert(s) detected"));
  }

  private HBox createSecurityEventRow(String badgeText, String iconClass, String titleText, String metaText) {
    HBox row = new HBox(12.0);
    row.setAlignment(Pos.TOP_LEFT);
    row.getStyleClass().add("timeline-item");

    StackPane icon = new StackPane();
    icon.setMinSize(30, 30);
    icon.setMaxSize(30, 30);
    icon.getStyleClass().addAll("timeline-icon", iconClass);
    Label badge = new Label(badgeText);
    badge.getStyleClass().add("timeline-badge");
    icon.getChildren().add(badge);

    VBox text = new VBox(3.0);
    HBox.setHgrow(text, Priority.ALWAYS);
    Label title = new Label(titleText);
    title.getStyleClass().add("timeline-title");
    title.setWrapText(true);
    Label meta = new Label(metaText);
    meta.getStyleClass().add("timeline-meta");
    text.getChildren().addAll(title, meta);

    row.getChildren().addAll(icon, text);
    return row;
  }

  private void showDependabotAlertsDialog() {
    if (latestAlerts.isEmpty()) {
      showInfo("Dependabot Alerts", "No open Dependabot alerts found in your scanned repositories.");
      return;
    }
    StringBuilder sb = new StringBuilder();
    for (DependabotAlertItem alert : latestAlerts) {
      String sev = alert.securityAdvisory() != null ? alert.securityAdvisory().severity().toUpperCase() : "UNKNOWN";
      String sum = alert.securityAdvisory() != null ? alert.securityAdvisory().summary() : "Alert #" + alert.number();
      sb.append("[").append(sev).append("] #").append(alert.number()).append(" — ").append(sum).append('\n');
    }
    showInfo("Open Dependabot Alerts (" + latestAlerts.size() + ")", sb.toString());
  }

  private HBox createEventRow(GitHubEvent ev) {
    HBox row = new HBox(12.0);
    row.setAlignment(Pos.TOP_LEFT);
    row.getStyleClass().add("timeline-item");

    String type = ev.type() != null ? ev.type().replace("Event", "") : "Event";
    String badgeText = type.length() >= 2 ? type.substring(0, 2).toUpperCase() : "EV";

    StackPane icon = new StackPane();
    icon.setMinSize(30, 30);
    icon.setMaxSize(30, 30);
    icon.getStyleClass().addAll("timeline-icon", switch (type) {
      case "Push" -> "timeline-icon-green";
      case "PullRequest" -> "timeline-icon-purple";
      case "Create" -> "timeline-icon-blue";
      default -> "timeline-icon-orange";
    });
    Label badge = new Label(badgeText);
    badge.getStyleClass().add("timeline-badge");
    icon.getChildren().add(badge);

    String repoName = ev.repo() != null && ev.repo().name() != null ? ev.repo().name() : "repository";
    String date = ev.createdAt() != null ? DATE_FMT.format(ev.createdAt()) : "";

    VBox text = new VBox(3.0);
    HBox.setHgrow(text, Priority.ALWAYS);
    Label title = new Label(type + " on " + repoName);
    title.getStyleClass().add("timeline-title");
    title.setWrapText(true);
    Label meta = new Label(date);
    meta.getStyleClass().add("timeline-meta");
    text.getChildren().addAll(title, meta);

    row.getChildren().addAll(icon, text);
    if (ev.repo() != null && ev.repo().name() != null && repositoriesController != null) {
      String repoSlug = ev.repo().name();
      row.setCursor(Cursor.HAND);
      row.setOnMouseClicked(e -> {
        selectTab(1);
        repositoriesController.openExternalRepo(repoSlug);
      });
    }
    return row;
  }

  private void populateSettings(UserProfile profile) {
    if (profile == null)
      return;
    Node settings = tabs.getTabs().get(4).getContent();
    if (settings == null)
      return;

    String displayName = (profile.name() != null && !profile.name().isBlank()) ? profile.name() : profile.login();
    setLabelText(settings, "#settingsInitials", computeInitials(displayName));
    setFieldText(settings, "#settingsName", profile.name());
    setFieldText(settings, "#settingsLogin", profile.login());
    setFieldText(settings, "#settingsEmail", profile.email());
    setFieldText(settings, "#settingsLocation", profile.location());
    setFieldText(settings, "#settingsWebsite", profile.blog());
    if (settings.lookup("#settingsBio") instanceof TextArea bioArea) {
      bioArea.setText(profile.bio() != null ? profile.bio() : "");
    }
  }

  private void saveProfileSettings(Node settings) {
    String name = getFieldText(settings, "#settingsName");
    String location = getFieldText(settings, "#settingsLocation");
    String website = getFieldText(settings, "#settingsWebsite");
    String bio = (settings.lookup("#settingsBio") instanceof TextArea ta) ? ta.getText() : "";

    Thread.ofVirtual().start(() -> {
      var res = service.updateUserProfile(name, website, location, bio);
      Platform.runLater(() -> {
        switch (res) {
          case GitHubResult.Success(var updated) -> {
            this.currentProfile = updated;
            populateUserIdentity(updated);
            populateSettings(updated);
            showInfo("Profile Updated", "Your GitHub profile was saved successfully.");
          }
          case GitHubResult.Error(var code, var msg) ->
            showInfo("Update Failed (" + code + ")", msg);
          default -> showInfo("Update Failed", "Rate limit exceeded.");
        }
      });
    });
  }

  private void openNewRepoDialog() {
    Stage modal = new Stage();
    modal.initOwner(root.getScene().getWindow());
    modal.initModality(Modality.APPLICATION_MODAL);
    modal.setTitle("Create a new repository");
    modal.setResizable(false);

    VBox container = new VBox(16.0);
    container.setPadding(new Insets(24.0));
    container.setPrefWidth(540.0);
    container.getStyleClass().add("app-root");

    Label eyebrow = new Label("NEW REPOSITORY");
    eyebrow.getStyleClass().add("screen-eyebrow");
    Label heading = new Label("Create a new repository");
    heading.getStyleClass().add("screen-title");
    Label subtitle = new Label("A repository contains all project files, including the revision history.");
    subtitle.getStyleClass().add("screen-subtitle");
    subtitle.setWrapText(true);
    VBox headerBox = new VBox(3.0, eyebrow, heading, subtitle);

    String ownerLogin = currentProfile != null && currentProfile.login() != null ? currentProfile.login() : "owner";
    Label ownerBadge = new Label(ownerLogin);
    ownerBadge.getStyleClass().add("repo-branch");
    ownerBadge.setStyle("-fx-font-size: 13px; -fx-padding: 7 12;");
    Label slash = new Label("/");
    slash.getStyleClass().add("screen-title");

    TextField nameField = new TextField();
    nameField.setPromptText("my-awesome-project");
    nameField.getStyleClass().add("search-field");
    HBox.setHgrow(nameField, Priority.ALWAYS);

    HBox nameRow = new HBox(8.0, ownerBadge, slash, nameField);
    nameRow.setAlignment(Pos.CENTER_LEFT);
    VBox nameGroup = new VBox(6.0, new Label("Repository name *"), nameRow);

    TextField descField = new TextField();
    descField.setPromptText("Short description of your repository (optional)");
    descField.getStyleClass().add("search-field");
    VBox descGroup = new VBox(6.0, new Label("Description"), descField);

    ToggleGroup visGroup = new ToggleGroup();
    RadioButton publicRadio = new RadioButton("Public");
    publicRadio.setToggleGroup(visGroup);
    publicRadio.setSelected(true);
    publicRadio.setStyle("-fx-text-fill: #e6edf3; -fx-font-weight: 700;");
    Label publicHint = new Label("Anyone on the internet can see this repository.");
    publicHint.getStyleClass().add("setting-desc");
    VBox publicCard = new VBox(3.0, publicRadio, publicHint);
    publicCard.getStyleClass().add("repo-card");
    publicCard.setCursor(Cursor.HAND);
    publicCard.setOnMouseClicked(e -> publicRadio.setSelected(true));

    RadioButton privateRadio = new RadioButton("Private");
    privateRadio.setToggleGroup(visGroup);
    privateRadio.setStyle("-fx-text-fill: #e6edf3; -fx-font-weight: 700;");
    Label privateHint = new Label("You choose who can see and commit to this repository.");
    privateHint.getStyleClass().add("setting-desc");
    VBox privateCard = new VBox(3.0, privateRadio, privateHint);
    privateCard.getStyleClass().add("repo-card");
    privateCard.setCursor(Cursor.HAND);
    privateCard.setOnMouseClicked(e -> privateRadio.setSelected(true));

    VBox visGroupBox = new VBox(8.0, new Label("Visibility"), publicCard, privateCard);

    CheckBox readmeCheck = new CheckBox("Add a README file");
    readmeCheck.setSelected(true);
    readmeCheck.setStyle("-fx-text-fill: #e6edf3;");

    ComboBox<String> gitignoreCombo = new ComboBox<>();
    gitignoreCombo.getItems().addAll("None", "Java", "Node", "Python", "Go", "Rust");
    gitignoreCombo.setValue("None");
    gitignoreCombo.setPrefWidth(150.0);

    ComboBox<String> licenseCombo = new ComboBox<>();
    licenseCombo.getItems().addAll("None", "MIT", "Apache-2.0", "GPL-3.0", "BSD-3-Clause");
    licenseCombo.setValue("None");
    licenseCombo.setPrefWidth(150.0);

    HBox templatesRow = new HBox(12.0,
        new VBox(4.0, new Label(".gitignore"), gitignoreCombo),
        new VBox(4.0, new Label("License"), licenseCombo));

    VBox initCard = new VBox(10.0, readmeCheck, templatesRow);
    initCard.getStyleClass().add("filter-panel");

    Label feedbackLabel = new Label("");
    feedbackLabel.setStyle("-fx-text-fill: #f85149; -fx-font-size: 11px;");
    feedbackLabel.setWrapText(true);

    Button cancelBtn = new Button("Cancel");
    cancelBtn.getStyleClass().add("button-secondary");
    cancelBtn.setOnAction(e -> modal.close());

    Button createBtn = new Button("Create repository");
    createBtn.getStyleClass().add("button-primary");
    createBtn.setDisable(true);
    nameField.textProperty().addListener((obs, oldV, newV) -> {
      createBtn.setDisable(newV == null || newV.trim().isEmpty());
      feedbackLabel.setText("");
    });

    createBtn.setOnAction(e -> {
      String name = nameField.getText().trim();
      String desc = descField.getText().trim();
      boolean isPrivate = privateRadio.isSelected();
      boolean autoInit = readmeCheck.isSelected();
      String gitignore = gitignoreCombo.getValue();
      String license = licenseCombo.getValue();

      createBtn.setDisable(true);
      createBtn.setText("Creating…");
      feedbackLabel.setText("");

      Thread.ofVirtual().start(() -> {
        var res = service.createRepo(name, desc, isPrivate, autoInit, gitignore, license);
        Platform.runLater(() -> {
          createBtn.setDisable(false);
          createBtn.setText("Create repository");
          switch (res) {
            case GitHubResult.Success(var created) -> {
              modal.close();
              if (repositoriesController != null) {
                repositoriesController.refresh();
                selectTab(1);
                repositoriesController.openDetail(created);
              }
              loadAllData();
            }
            case GitHubResult.Error(var code, var msg) ->
              feedbackLabel.setText("Error (" + code + "): " + msg);
            case GitHubResult.RateLimited(var resetAt) ->
              feedbackLabel.setText("Rate limited until " + TIME_FMT.format(resetAt));
            case GitHubResult.NotModified() -> {
            }
          }
        });
      });
    });

    Region spacer = new Region();
    HBox.setHgrow(spacer, Priority.ALWAYS);
    HBox footer = new HBox(10.0, feedbackLabel, spacer, cancelBtn, createBtn);
    footer.setAlignment(Pos.CENTER_LEFT);

    container.getChildren().addAll(headerBox, nameGroup, descGroup, visGroupBox, initCard, footer);

    Scene scene = new Scene(container);
    scene.getStylesheets().addAll(
        getClass().getResource("/com/iron/css/style.css").toExternalForm(),
        getClass().getResource("/com/iron/css/repositories.css").toExternalForm());
    modal.setScene(scene);
    modal.showAndWait();
  }

  private String computeInitials(String name) {
    if (name == null || name.isBlank())
      return "GH";
    String[] parts = name.trim().split("\\s+");
    if (parts.length >= 2) {
      return ("" + parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase();
    }
    return name.substring(0, Math.min(2, name.length())).toUpperCase();
  }

  private void setLabelText(Node parent, String selector, String text) {
    if (parent != null && parent.lookup(selector) instanceof Label lbl) {
      lbl.setText(text != null ? text : "");
    }
  }

  private void setFieldText(Node parent, String selector, String text) {
    if (parent != null && parent.lookup(selector) instanceof TextField tf) {
      tf.setText(text != null ? text : "");
    }
  }

  private String getFieldText(Node parent, String selector) {
    if (parent != null && parent.lookup(selector) instanceof TextField tf) {
      return tf.getText() != null ? tf.getText().trim() : "";
    }
    return "";
  }

  private void openUrl(String url) {
    Thread.ofVirtual().start(() -> {
      try {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
          Desktop.getDesktop().browse(URI.create(url));
        } else {
          new ProcessBuilder("xdg-open", url).start();
        }
      } catch (IOException ignored) {
      }
    });
  }

  private void showInfo(String title, String message) {
    Alert alert = new Alert(Alert.AlertType.INFORMATION);
    alert.setTitle(title);
    alert.setHeaderText(null);
    alert.setContentText(message);
    alert.showAndWait();
  }
}
