package com.iron.Controllers;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.iron.Config.AppConfig;
import com.iron.Records.BranchItem;
import com.iron.Records.CommitItem;
import com.iron.Records.GitHubResult;
import com.iron.Records.IssueItem;
import com.iron.Records.PullRequestItem;
import com.iron.Records.Repo;
import com.iron.Records.RepoTreeResponse;
import com.iron.Services.GitHubService;
import com.iron.Services.LocalRepoService;

import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

public class RepoDetailController {

  private record TreeEntry(String name, String fullPath, boolean isDirectory) {
    @Override
    public String toString() {
      return (isDirectory ? "📁 " : "📄 ") + name;
    }
  }

  private static final DateTimeFormatter DATE_FMT = DateTimeFormatter
      .ofPattern("MMM dd, yyyy")
      .withZone(ZoneId.systemDefault());

  @FXML
  private Label repoFullNameLabel;
  @FXML
  private Label visibilityBadge;
  @FXML
  private Label archivedBadge;
  @FXML
  private Label forkBadge;
  @FXML
  private Label repoDescLabel;
  @FXML
  private Label headerStarsLabel;
  @FXML
  private Label headerForksLabel;

  @FXML
  private Button tabCodeBtn;
  @FXML
  private Button tabCommitsBtn;
  @FXML
  private Button tabPrBtn;
  @FXML
  private Button tabIssuesBtn;
  @FXML
  private ComboBox<String> branchSelector;
  @FXML
  private Button httpsCloneBtn;
  @FXML
  private Button sshCloneBtn;
  @FXML
  private TextField cloneUrlField;
  @FXML
  private Button copyCloneBtn;

  @FXML
  private Label localStatusBadge;
  @FXML
  private Label localBranchLabel;
  @FXML
  private Label localPathLabel;
  @FXML
  private Button localCloneBtn;
  @FXML
  private Button localOpenFolderBtn;
  @FXML
  private Button localTerminalBtn;
  @FXML
  private Button localPullBtn;

  @FXML
  private HBox codeTabPane;
  @FXML
  private Label latestCommitAuthorLabel;
  @FXML
  private Label latestCommitMsgLabel;
  @FXML
  private Label latestCommitShaLabel;
  @FXML
  private Label latestCommitDateLabel;
  @FXML
  private TextField fileFilterField;
  @FXML
  private TreeView<TreeEntry> fileTreeView;
  @FXML
  private Label currentFileLabel;
  @FXML
  private Label fileStatusLabel;
  @FXML
  private Button markdownToggleBtn;
  @FXML
  private Button copyFileBtn;
  @FXML
  private TextArea fileContentArea;
  @FXML
  private ScrollPane markdownScrollPane;

  @FXML
  private Label aboutDescLabel;
  @FXML
  private Label aboutLangLabel;
  @FXML
  private Label aboutBranchLabel;
  @FXML
  private Label aboutStarsLabel;
  @FXML
  private Label aboutForksLabel;
  @FXML
  private Label aboutPushedLabel;
  @FXML
  private Label aboutCreatedLabel;
  @FXML
  private Label aboutBranchesTitle;
  @FXML
  private FlowPane branchesPane;

  @FXML
  private VBox commitsTabPane;
  @FXML
  private Label commitsCountLabel;
  @FXML
  private VBox commitsListBox;

  @FXML
  private VBox prTabPane;
  @FXML
  private Label prCountLabel;
  @FXML
  private HBox prFilterBox;
  @FXML
  private Button toggleNewPrBtn;
  @FXML
  private VBox newPrFormCard;
  @FXML
  private ComboBox<String> prBaseBranch;
  @FXML
  private ComboBox<String> prHeadBranch;
  @FXML
  private TextField prTitleField;
  @FXML
  private TextArea prBodyArea;
  @FXML
  private Label prFeedbackLabel;
  @FXML
  private Button submitPrBtn;
  @FXML
  private VBox prListBox;

  @FXML
  private VBox issuesTabPane;
  @FXML
  private Label issuesCountLabel;
  @FXML
  private HBox issueFilterBox;
  @FXML
  private VBox newIssueFormCard;
  @FXML
  private TextField issueTitleField;
  @FXML
  private TextArea issueBodyArea;
  @FXML
  private Label issueFeedbackLabel;
  @FXML
  private Button submitIssueBtn;
  @FXML
  private VBox issuesListBox;

  private Repo repo;
  private GitHubService service;
  private LocalRepoService localService;
  private Runnable onBack;

  private Path currentLocalPath;
  private String activeBranch;
  private String activeFilePath;
  private String activeFileRawContent = "";
  private boolean markdownPreviewActive;
  private boolean updatingBranches;
  private List<RepoTreeResponse.TreeNodeItem> allTreeItems = List.of();
  private List<PullRequestItem> allPullRequests = List.of();
  private String activePrFilter = "All";
  private List<IssueItem> allIssues = List.of();
  private String activeIssueFilter = "All";

  @FXML
  public void initialize() {
    branchSelector.setOnAction(e -> {
      if (updatingBranches)
        return;
      String selected = branchSelector.getValue();
      if (selected != null && !selected.isBlank()) {
        loadRepoTree(selected);
      }
    });

    fileTreeView.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, newItem) -> {
      if (newItem == null || newItem.getValue() == null || newItem.getValue().isDirectory()) {
        return;
      }
      loadFileContent(newItem.getValue().fullPath());
    });

    fileFilterField.textProperty().addListener((obs, oldVal, newVal) -> rebuildFilteredTree());
  }

  public void init(Repo repo, GitHubService service, LocalRepoService localService, Runnable onBack) {
    this.repo = repo;
    this.service = service;
    this.localService = localService;
    this.onBack = onBack;

    repoFullNameLabel.setText(repo.fullName());
    visibilityBadge.setText(repo.isPrivate() ? "Private" : "Public");
    visibilityBadge.getStyleClass().setAll(repo.isPrivate() ? "badge-warning" : "badge-neutral");

    archivedBadge.setVisible(repo.archived());
    archivedBadge.setManaged(repo.archived());
    forkBadge.setVisible(repo.fork());
    forkBadge.setManaged(repo.fork());

    String desc = (repo.description() != null && !repo.description().isBlank())
        ? repo.description()
        : "No description provided.";
    repoDescLabel.setText(desc);
    aboutDescLabel.setText(desc);

    headerStarsLabel.setText("★ " + repo.stargazersCount());
    headerForksLabel.setText("⑂ " + repo.forksCount());

    aboutLangLabel.setText(repo.language() != null && !repo.language().isBlank() ? repo.language() : "—");
    aboutBranchLabel.setText(repo.default_branch() != null ? repo.default_branch() : "main");
    aboutStarsLabel.setText(String.valueOf(repo.stargazersCount()));
    aboutForksLabel.setText(String.valueOf(repo.forksCount()));
    aboutPushedLabel.setText(repo.pushed_at() != null ? DATE_FMT.format(repo.pushed_at()) : "—");
    aboutCreatedLabel.setText(repo.created_at() != null ? DATE_FMT.format(repo.created_at()) : "—");

    selectHttpsClone();
    showCodeTab();
    loadBranches();
    loadCommits();
    loadPullRequests();
    loadIssues();
    inspectLocalRepo();
  }

  private void loadBranches() {
    String fullName = repo.fullName();
    String defaultBranch = repo.default_branch() != null && !repo.default_branch().isBlank()
        ? repo.default_branch()
        : "main";
    branchesPane.getChildren().setAll(new Label("Loading…"));

    Thread.ofVirtual().start(() -> {
      var res = service.fetchBranches(fullName);
      Platform.runLater(() -> {
        if (this.repo == null || !this.repo.fullName().equals(fullName))
          return;

        List<String> names = switch (res) {
          case GitHubResult.Success(var branches) -> branches.stream().map(BranchItem::name).toList();
          default -> List.of(defaultBranch);
        };
        if (names.isEmpty()) {
          names = List.of(defaultBranch);
        }

        renderBranchChips(names);

        updatingBranches = true;
        try {
          branchSelector.getItems().setAll(names);
          prBaseBranch.getItems().setAll(names);
          prHeadBranch.getItems().setAll(names);

          String initial = names.contains(defaultBranch) ? defaultBranch : names.getFirst();
          branchSelector.setValue(initial);
          prBaseBranch.setValue(initial);
          prHeadBranch.setValue(names.size() > 1
              ? names.stream().filter(n -> !n.equals(initial)).findFirst().orElse(initial)
              : initial);
        } finally {
          updatingBranches = false;
        }

        loadRepoTree(branchSelector.getValue());
      });
    });
  }

  private void renderBranchChips(List<String> names) {
    branchesPane.getChildren().clear();
    aboutBranchesTitle.setText("Branches (" + names.size() + ")");
    for (String name : names) {
      Button chip = new Button(name);
      chip.getStyleClass().add("filter-chip");
      chip.setOnAction(e -> branchSelector.setValue(name));
      branchesPane.getChildren().add(chip);
    }
  }

  private void loadCommits() {
    String fullName = repo.fullName();
    latestCommitAuthorLabel.setText("Latest commit");
    latestCommitMsgLabel.setText("Loading…");
    latestCommitShaLabel.setText("");
    latestCommitDateLabel.setText("");
    commitsCountLabel.setText("Loading commits…");
    commitsListBox.getChildren().clear();

    Thread.ofVirtual().start(() -> {
      var res = service.fetchRecentCommits(fullName, 15);
      Platform.runLater(() -> {
        if (this.repo == null || !this.repo.fullName().equals(fullName))
          return;
        renderCommits(res);
      });
    });
  }

  private void renderCommits(GitHubResult<List<CommitItem>> result) {
    commitsListBox.getChildren().clear();
    switch (result) {
      case GitHubResult.Success(var commits) -> {
        commitsCountLabel.setText("Recent Commits (" + commits.size() + ")");
        if (commits.isEmpty()) {
          latestCommitMsgLabel.setText("No commits yet");
          Label empty = new Label("No commits found in this repository.");
          empty.getStyleClass().add("setting-desc");
          commitsListBox.getChildren().add(empty);
          return;
        }

        CommitItem latest = commits.getFirst();
        latestCommitAuthorLabel.setText(extractAuthor(latest));
        latestCommitMsgLabel.setText(extractFirstLine(latest));
        latestCommitShaLabel.setText(extractShortSha(latest));
        latestCommitDateLabel.setText(extractDate(latest));

        for (CommitItem item : commits) {
          VBox card = new VBox(5.0);
          card.getStyleClass().add("repo-card");

          HBox top = new HBox(8.0);
          top.setAlignment(Pos.CENTER_LEFT);
          Label msgLabel = new Label(extractFirstLine(item));
          msgLabel.getStyleClass().add("setting-title");
          msgLabel.setWrapText(true);
          HBox.setHgrow(msgLabel, Priority.ALWAYS);

          Label shaLabel = new Label(extractShortSha(item));
          shaLabel.getStyleClass().add("repo-branch");
          top.getChildren().addAll(msgLabel, shaLabel);

          String date = extractDate(item);
          Label subLabel = new Label(extractAuthor(item) + (date.isEmpty() ? "" : " · committed " + date));
          subLabel.getStyleClass().add("setting-desc");

          card.getChildren().addAll(top, subLabel);
          commitsListBox.getChildren().add(card);
        }
      }
      case GitHubResult.Error(var code, var msg) -> {
        latestCommitMsgLabel.setText("Unavailable (" + code + ")");
        commitsCountLabel.setText("Recent Commits");
        commitsListBox.getChildren().add(new Label("Could not load commits (" + code + "): " + msg));
      }
      case GitHubResult.RateLimited(var resetAt) -> {
        latestCommitMsgLabel.setText("Rate limited");
        commitsCountLabel.setText("Recent Commits");
        commitsListBox.getChildren().add(new Label("Rate limited until " + DATE_FMT.format(resetAt)));
      }
      case GitHubResult.NotModified() -> {
      }
    }
  }

  private String extractFirstLine(CommitItem item) {
    String msg = item.commit() != null && item.commit().message() != null
        ? item.commit().message()
        : "(no message)";
    return msg.lines().findFirst().orElse(msg);
  }

  private String extractShortSha(CommitItem item) {
    return item.sha() != null && item.sha().length() >= 7 ? item.sha().substring(0, 7) : "";
  }

  private String extractAuthor(CommitItem item) {
    return item.commit() != null && item.commit().author() != null && item.commit().author().name() != null
        ? item.commit().author().name()
        : "unknown";
  }

  private String extractDate(CommitItem item) {
    return item.commit() != null && item.commit().author() != null && item.commit().author().date() != null
        ? DATE_FMT.format(item.commit().author().date())
        : "";
  }

  private void loadRepoTree(String branch) {
    this.activeBranch = branch;
    this.activeFilePath = null;
    String fullName = repo.fullName();

    currentFileLabel.setText("Loading tree…");
    fileStatusLabel.setText("");
    fileContentArea.clear();
    fileTreeView.setRoot(null);

    Thread.ofVirtual().start(() -> {
      var res = service.fetchRepoTree(fullName, branch);
      Platform.runLater(() -> {
        if (this.repo == null || !this.repo.fullName().equals(fullName) || !branch.equals(this.activeBranch)) {
          return;
        }
        switch (res) {
          case GitHubResult.Success(var items) -> {
            this.allTreeItems = items;
            buildFileTree(items, null, true);
          }
          case GitHubResult.Error(var code, var msg) -> {
            currentFileLabel.setText("Error loading repository tree (" + code + ")");
            fileStatusLabel.setText(msg);
          }
          case GitHubResult.RateLimited(var resetAt) ->
            currentFileLabel.setText("Rate limit exceeded. Resets at " + DATE_FMT.format(resetAt));
          case GitHubResult.NotModified() -> {
          }
        }
      });
    });
  }

  private void rebuildFilteredTree() {
    if (allTreeItems.isEmpty())
      return;
    String q = fileFilterField.getText() == null ? "" : fileFilterField.getText().trim().toLowerCase();
    if (q.isEmpty()) {
      buildFileTree(allTreeItems, null, false);
      return;
    }
    List<RepoTreeResponse.TreeNodeItem> matching = allTreeItems.stream()
        .filter(item -> "blob".equalsIgnoreCase(item.type()) && item.path() != null
            && item.path().toLowerCase().contains(q))
        .toList();
    buildFileTree(matching, q, false);
  }

  private void buildFileTree(List<RepoTreeResponse.TreeNodeItem> items, String filterQuery, boolean autoLoadReadme) {
    TreeItem<TreeEntry> root = new TreeItem<>(new TreeEntry("", "", true));
    Map<String, TreeItem<TreeEntry>> dirNodes = new HashMap<>();
    dirNodes.put("", root);

    String readmePath = null;

    for (RepoTreeResponse.TreeNodeItem item : items) {
      if (item.path() == null || item.path().isBlank())
        continue;

      boolean isDir = "tree".equalsIgnoreCase(item.type());
      String[] parts = item.path().split("/");
      TreeItem<TreeEntry> parent = root;
      StringBuilder pathAcc = new StringBuilder();

      for (int i = 0; i < parts.length; i++) {
        if (i > 0)
          pathAcc.append('/');
        pathAcc.append(parts[i]);
        String currentPath = pathAcc.toString();

        boolean lastSegment = (i == parts.length - 1);
        if (!lastSegment || isDir) {
          TreeItem<TreeEntry> dirNode = dirNodes.get(currentPath);
          if (dirNode == null) {
            dirNode = new TreeItem<>(new TreeEntry(parts[i], currentPath, true));
            if (filterQuery != null) {
              dirNode.setExpanded(true);
            }
            dirNodes.put(currentPath, dirNode);
            parent.getChildren().add(dirNode);
          }
          parent = dirNode;
        } else {
          TreeItem<TreeEntry> fileNode = new TreeItem<>(new TreeEntry(parts[i], currentPath, false));
          parent.getChildren().add(fileNode);
          if (readmePath == null && item.path().equalsIgnoreCase("README.md")) {
            readmePath = item.path();
          }
        }
      }
    }

    sortTreeRecursively(root);
    fileTreeView.setRoot(root);

    if (autoLoadReadme) {
      if (readmePath != null) {
        loadFileContent(readmePath);
      } else if (items.isEmpty()) {
        currentFileLabel.setText("Repository is empty");
      } else {
        currentFileLabel.setText("Select a file to inspect");
      }
    }
  }

  private void sortTreeRecursively(TreeItem<TreeEntry> node) {
    if (node.getChildren().isEmpty())
      return;
    node.getChildren().sort(Comparator
        .comparing((TreeItem<TreeEntry> item) -> !item.getValue().isDirectory())
        .thenComparing(item -> item.getValue().name(), String.CASE_INSENSITIVE_ORDER));
    for (TreeItem<TreeEntry> child : node.getChildren()) {
      if (child.getValue().isDirectory()) {
        sortTreeRecursively(child);
      }
    }
  }

  private void loadFileContent(String path) {
    this.activeFilePath = path;
    this.activeFileRawContent = "";
    String fullName = repo.fullName();
    String branch = this.activeBranch;

    currentFileLabel.setText(path);
    fileStatusLabel.setText("Loading…");
    copyFileBtn.setText("Copy");
    fileContentArea.clear();
    setMarkdownViewerVisible(false, false);

    Thread.ofVirtual().start(() -> {
      var res = service.fetchFileContent(fullName, path, branch);
      Platform.runLater(() -> {
        if (this.repo == null || !this.repo.fullName().equals(fullName)
            || !path.equals(this.activeFilePath) || !branch.equals(this.activeBranch)) {
          return;
        }
        switch (res) {
          case GitHubResult.Success(var content) -> {
            this.activeFileRawContent = content;
            fileContentArea.setText(content);
            fileContentArea.positionCaret(0);
            fileStatusLabel.setText(content.lines().count() + " lines");

            boolean isMarkdown = path.toLowerCase().endsWith(".md") || path.toLowerCase().endsWith(".markdown");
            if (isMarkdown) {
              markdownScrollPane.setContent(MarkdownRenderer.render(content, this::openUrl));
              markdownScrollPane.setVvalue(0);
              setMarkdownViewerVisible(true, true);
            } else {
              setMarkdownViewerVisible(false, false);
            }
          }
          case GitHubResult.Error(var code, var msg) -> {
            fileStatusLabel.setText("Error (" + code + ")");
            fileContentArea.setText(msg);
          }
          case GitHubResult.RateLimited(var resetAt) ->
            fileStatusLabel.setText("Rate limited until " + DATE_FMT.format(resetAt));
          case GitHubResult.NotModified() -> {
          }
        }
      });
    });
  }

  private void setMarkdownViewerVisible(boolean isMarkdownFile, boolean showRendered) {
    markdownToggleBtn.setVisible(isMarkdownFile);
    markdownToggleBtn.setManaged(isMarkdownFile);
    this.markdownPreviewActive = showRendered;

    markdownScrollPane.setVisible(showRendered);
    markdownScrollPane.setManaged(showRendered);
    fileContentArea.setVisible(!showRendered);
    fileContentArea.setManaged(!showRendered);
    markdownToggleBtn.setText(showRendered ? "Raw" : "Preview");
  }

  @FXML
  private void toggleMarkdownMode() {
    if (markdownToggleBtn.isVisible()) {
      setMarkdownViewerVisible(true, !markdownPreviewActive);
    }
  }

  @FXML
  private void handleCopyFile() {
    if (activeFileRawContent != null && !activeFileRawContent.isEmpty()) {
      ClipboardContent content = new ClipboardContent();
      content.putString(activeFileRawContent);
      Clipboard.getSystemClipboard().setContent(content);
      copyFileBtn.setText("Copied!");
    }
  }

  private void loadPullRequests() {
    String fullName = repo.fullName();
    prCountLabel.setText("Loading pull requests…");
    prListBox.getChildren().clear();

    Thread.ofVirtual().start(() -> {
      var res = service.fetchPullRequests(fullName);
      Platform.runLater(() -> {
        if (this.repo == null || !this.repo.fullName().equals(fullName))
          return;
        switch (res) {
          case GitHubResult.Success(var prs) -> {
            this.allPullRequests = prs;
            long openCount = prs.stream().filter(p -> "open".equalsIgnoreCase(p.state())).count();
            tabPrBtn.setText("Pull Requests (" + openCount + ")");
            renderPullRequests();
          }
          case GitHubResult.Error(var code, var msg) -> {
            prCountLabel.setText("Pull Requests");
            prListBox.getChildren().setAll(new Label("Could not load pull requests (" + code + "): " + msg));
          }
          case GitHubResult.RateLimited(var resetAt) -> {
            prCountLabel.setText("Pull Requests");
            prListBox.getChildren().setAll(new Label("Rate limited until " + DATE_FMT.format(resetAt)));
          }
          case GitHubResult.NotModified() -> {
          }
        }
      });
    });
  }

  @FXML
  private void handlePrFilter(ActionEvent event) {
    if (event.getSource() instanceof Button clicked) {
      activePrFilter = clicked.getText();
      prFilterBox.getChildren().forEach(node -> {
        if (node instanceof Button btn) {
          btn.getStyleClass().remove("filter-chip-active");
          if (btn == clicked) {
            btn.getStyleClass().add("filter-chip-active");
          }
        }
      });
      renderPullRequests();
    }
  }

  private void renderPullRequests() {
    prListBox.getChildren().clear();
    List<PullRequestItem> filtered = allPullRequests.stream()
        .filter(pr -> switch (activePrFilter) {
          case "Open" -> "open".equalsIgnoreCase(pr.state());
          case "Closed" -> "closed".equalsIgnoreCase(pr.state());
          default -> true;
        })
        .toList();

    prCountLabel.setText("Pull Requests (" + filtered.size() + ")");
    if (filtered.isEmpty()) {
      Label empty = new Label("No pull requests match this filter.");
      empty.getStyleClass().add("setting-desc");
      prListBox.getChildren().add(empty);
      return;
    }

    for (PullRequestItem pr : filtered) {
      VBox card = new VBox(6.0);
      card.getStyleClass().add("repo-card");
      if (pr.htmlUrl() != null) {
        card.setCursor(Cursor.HAND);
        card.setOnMouseClicked(e -> openUrl(pr.htmlUrl()));
      }

      HBox top = new HBox(8.0);
      top.setAlignment(Pos.CENTER_LEFT);

      String state = pr.state() != null ? pr.state().toUpperCase() : "OPEN";
      Label stateBadge = new Label(state);
      stateBadge.getStyleClass().add("open".equalsIgnoreCase(pr.state()) ? "badge-success" : "badge-neutral");

      Label titleLabel = new Label("#" + pr.number() + " " + pr.title());
      titleLabel.getStyleClass().add("repo-name");
      titleLabel.setWrapText(true);
      HBox.setHgrow(titleLabel, Priority.ALWAYS);

      top.getChildren().addAll(stateBadge, titleLabel);

      String headRef = pr.head() != null ? pr.head().ref() : "?";
      String baseRef = pr.base() != null ? pr.base().ref() : "?";
      String author = pr.user() != null && pr.user().login() != null ? "@" + pr.user().login() : "unknown";
      String date = pr.createdAt() != null ? DATE_FMT.format(pr.createdAt()) : "";

      Label meta = new Label(headRef + " → " + baseRef + " · " + author + (date.isEmpty() ? "" : " · " + date));
      meta.getStyleClass().add("setting-desc");

      card.getChildren().addAll(top, meta);
      prListBox.getChildren().add(card);
    }
  }

  private void inspectLocalRepo() {
    Repo target = this.repo;
    localStatusBadge.setText("Checking…");
    localStatusBadge.getStyleClass().setAll("badge-neutral");
    localBranchLabel.setText("");
    localPathLabel.setText("Scanning " + AppConfig.getLocalProjectsDir() + "…");
    setLocalButtonsVisible(false, false);

    Thread.ofVirtual().start(() -> {
      var status = localService.inspect(target);
      Platform.runLater(() -> {
        if (this.repo == null || !this.repo.fullName().equals(target.fullName()))
          return;
        applyLocalStatus(status);
      });
    });
  }

  private void applyLocalStatus(LocalRepoService.LocalStatus status) {
    if (status.cloned()) {
      this.currentLocalPath = status.localPath();
      localStatusBadge.setText("Cloned locally");
      localStatusBadge.getStyleClass().setAll("badge-success");

      String changes = status.uncommittedChanges() == 0
          ? "clean working tree"
          : status.uncommittedChanges() + " uncommitted changes";
      localBranchLabel.setText("HEAD: " + status.currentBranch() + " · " + changes);
      localPathLabel.setText(status.localPath().toString());
      setLocalButtonsVisible(false, true);
    } else {
      this.currentLocalPath = null;
      localStatusBadge.setText("Not cloned");
      localStatusBadge.getStyleClass().setAll("badge-neutral");
      localBranchLabel.setText("");
      localPathLabel.setText("Not found in " + AppConfig.getLocalProjectsDir());
      setLocalButtonsVisible(true, false);
    }
  }

  private void setLocalButtonsVisible(boolean showClone, boolean showActions) {
    localCloneBtn.setVisible(showClone);
    localCloneBtn.setManaged(showClone);
    localCloneBtn.setDisable(false);

    localOpenFolderBtn.setVisible(showActions);
    localOpenFolderBtn.setManaged(showActions);
    localTerminalBtn.setVisible(showActions);
    localTerminalBtn.setManaged(showActions);
    localPullBtn.setVisible(showActions);
    localPullBtn.setManaged(showActions);
    localPullBtn.setDisable(false);
  }

  @FXML
  private void handleLocalClone() {
    if (repo == null)
      return;
    Repo target = repo;
    localCloneBtn.setDisable(true);
    localStatusBadge.setText("Cloning…");
    localPathLabel.setText("Cloning into " + AppConfig.getLocalProjectsDir() + "…");

    Thread.ofVirtual().start(() -> {
      String msg = localService.cloneRepo(target, AppConfig.getLocalProjectsDir());
      var updated = localService.inspect(target);
      Platform.runLater(() -> {
        if (this.repo == null || !this.repo.fullName().equals(target.fullName()))
          return;
        applyLocalStatus(updated);
        if (!updated.cloned()) {
          localPathLabel.setText(msg);
        }
      });
    });
  }

  @FXML
  private void handleOpenLocalFolder() {
    if (currentLocalPath != null) {
      Thread.ofVirtual().start(() -> localService.openFolder(currentLocalPath));
    }
  }

  @FXML
  private void handleOpenLocalTerminal() {
    if (currentLocalPath != null) {
      Thread.ofVirtual().start(() -> localService.openTerminal(currentLocalPath));
    }
  }

  @FXML
  private void handleLocalPull() {
    if (currentLocalPath == null || repo == null)
      return;
    Repo target = repo;
    Path dir = currentLocalPath;
    localPullBtn.setDisable(true);
    localPathLabel.setText("Running git pull…");

    Thread.ofVirtual().start(() -> {
      String output = localService.pullRepo(dir);
      var updated = localService.inspect(target);
      Platform.runLater(() -> {
        localPullBtn.setDisable(false);
        if (this.repo == null || !this.repo.fullName().equals(target.fullName()))
          return;
        applyLocalStatus(updated);
        localPathLabel.setText(dir + " — " + output);
      });
    });
  }

  @FXML
  private void showCodeTab() {
    activateTab(codeTabPane, tabCodeBtn);
  }

  @FXML
  private void showCommitsTab() {
    activateTab(commitsTabPane, tabCommitsBtn);
  }

  @FXML
  private void showPrTab() {
    activateTab(prTabPane, tabPrBtn);
  }

  @FXML
  private void showIssuesTab() {
    activateTab(issuesTabPane, tabIssuesBtn);
  }

  private void activateTab(Node activePane, Button activeBtn) {
    for (Node pane : List.of(codeTabPane, commitsTabPane, prTabPane, issuesTabPane)) {
      boolean show = (pane == activePane);
      pane.setVisible(show);
      pane.setManaged(show);
    }
    for (Button btn : List.of(tabCodeBtn, tabCommitsBtn, tabPrBtn, tabIssuesBtn)) {
      btn.getStyleClass().remove("filter-chip-active");
      if (btn == activeBtn) {
        btn.getStyleClass().add("filter-chip-active");
      }
    }
  }

  private void loadIssues() {
    String fullName = repo.fullName();
    issuesCountLabel.setText("Loading issues…");
    issuesListBox.getChildren().clear();

    Thread.ofVirtual().start(() -> {
      var res = service.fetchIssues(fullName);
      Platform.runLater(() -> {
        if (this.repo == null || !this.repo.fullName().equals(fullName))
          return;
        switch (res) {
          case GitHubResult.Success(var items) -> {
            this.allIssues = items.stream().filter(i -> i.pullRequest() == null).toList();
            long openCount = allIssues.stream().filter(i -> "open".equalsIgnoreCase(i.state())).count();
            tabIssuesBtn.setText("Issues (" + openCount + ")");
            renderIssues();
          }
          case GitHubResult.Error(var code, var msg) -> {
            issuesCountLabel.setText("Issues");
            issuesListBox.getChildren().setAll(new Label("Could not load issues (" + code + "): " + msg));
          }
          case GitHubResult.RateLimited(var resetAt) -> {
            issuesCountLabel.setText("Issues");
            issuesListBox.getChildren().setAll(new Label("Rate limited until " + DATE_FMT.format(resetAt)));
          }
          case GitHubResult.NotModified() -> {
          }
        }
      });
    });
  }

  @FXML
  private void handleIssueFilter(ActionEvent event) {
    if (event.getSource() instanceof Button clicked) {
      activeIssueFilter = clicked.getText();
      issueFilterBox.getChildren().forEach(node -> {
        if (node instanceof Button btn) {
          btn.getStyleClass().remove("filter-chip-active");
          if (btn == clicked) {
            btn.getStyleClass().add("filter-chip-active");
          }
        }
      });
      renderIssues();
    }
  }

  private void renderIssues() {
    issuesListBox.getChildren().clear();
    List<IssueItem> filtered = allIssues.stream()
        .filter(issue -> switch (activeIssueFilter) {
          case "Open" -> "open".equalsIgnoreCase(issue.state());
          case "Closed" -> "closed".equalsIgnoreCase(issue.state());
          default -> true;
        })
        .toList();

    issuesCountLabel.setText("Issues (" + filtered.size() + ")");
    if (filtered.isEmpty()) {
      Label empty = new Label("No issues match this filter.");
      empty.getStyleClass().add("setting-desc");
      issuesListBox.getChildren().add(empty);
      return;
    }

    for (IssueItem issue : filtered) {
      VBox card = new VBox(6.0);
      card.getStyleClass().add("repo-card");
      if (issue.htmlUrl() != null) {
        card.setCursor(Cursor.HAND);
        card.setOnMouseClicked(e -> openUrl(issue.htmlUrl()));
      }

      HBox top = new HBox(8.0);
      top.setAlignment(Pos.CENTER_LEFT);

      String state = issue.state() != null ? issue.state().toUpperCase() : "OPEN";
      Label stateBadge = new Label(state);
      stateBadge.getStyleClass().add("open".equalsIgnoreCase(issue.state()) ? "badge-success" : "badge-neutral");

      Label titleLabel = new Label("#" + issue.number() + " " + issue.title());
      titleLabel.getStyleClass().add("repo-name");
      titleLabel.setWrapText(true);
      HBox.setHgrow(titleLabel, Priority.ALWAYS);

      top.getChildren().addAll(stateBadge, titleLabel);

      String author = issue.user() != null && issue.user().login() != null ? "@" + issue.user().login() : "unknown";
      String date = issue.createdAt() != null ? DATE_FMT.format(issue.createdAt()) : "";
      Label meta = new Label("opened by " + author + (date.isEmpty() ? "" : " · " + date));
      meta.getStyleClass().add("setting-desc");

      card.getChildren().addAll(top, meta);
      issuesListBox.getChildren().add(card);
    }
  }

  @FXML
  private void toggleNewIssueForm() {
    boolean show = !newIssueFormCard.isVisible();
    newIssueFormCard.setVisible(show);
    newIssueFormCard.setManaged(show);
    issueFeedbackLabel.setText("");
  }

  @FXML
  private void handleCreateIssue() {
    if (repo == null)
      return;
    String title = issueTitleField.getText() == null ? "" : issueTitleField.getText().trim();
    String body = issueBodyArea.getText();
    if (title.isEmpty()) {
      issueFeedbackLabel.setText("Title is required.");
      return;
    }

    String fullName = repo.fullName();
    submitIssueBtn.setDisable(true);
    issueFeedbackLabel.setText("Creating issue…");

    Thread.ofVirtual().start(() -> {
      var res = service.createIssue(fullName, title, body);
      Platform.runLater(() -> {
        submitIssueBtn.setDisable(false);
        if (this.repo == null || !this.repo.fullName().equals(fullName))
          return;
        switch (res) {
          case GitHubResult.Success(var created) -> {
            issueTitleField.clear();
            issueBodyArea.clear();
            issueFeedbackLabel.setText("");
            newIssueFormCard.setVisible(false);
            newIssueFormCard.setManaged(false);
            loadIssues();
          }
          case GitHubResult.Error(var code, var msg) ->
            issueFeedbackLabel.setText("Error (" + code + "): " + msg);
          case GitHubResult.RateLimited(var resetAt) ->
            issueFeedbackLabel.setText("Rate limited until " + DATE_FMT.format(resetAt));
          case GitHubResult.NotModified() -> {
          }
        }
      });
    });
  }

  @FXML
  private void selectHttpsClone() {
    if (repo != null && repo.clone_url() != null) {
      cloneUrlField.setText(repo.clone_url());
      copyCloneBtn.setText("Copy");
      if (!httpsCloneBtn.getStyleClass().contains("filter-chip-active")) {
        httpsCloneBtn.getStyleClass().add("filter-chip-active");
      }
      sshCloneBtn.getStyleClass().remove("filter-chip-active");
    }
  }

  @FXML
  private void selectSshClone() {
    if (repo != null && repo.ssh_url() != null) {
      cloneUrlField.setText(repo.ssh_url());
      copyCloneBtn.setText("Copy");
      if (!sshCloneBtn.getStyleClass().contains("filter-chip-active")) {
        sshCloneBtn.getStyleClass().add("filter-chip-active");
      }
      httpsCloneBtn.getStyleClass().remove("filter-chip-active");
    }
  }

  @FXML
  private void toggleNewPrForm() {
    boolean show = !newPrFormCard.isVisible();
    newPrFormCard.setVisible(show);
    newPrFormCard.setManaged(show);
    prFeedbackLabel.setText("");
  }

  @FXML
  private void handleCreatePr() {
    if (repo == null)
      return;
    String title = prTitleField.getText() == null ? "" : prTitleField.getText().trim();
    String body = prBodyArea.getText();
    String base = prBaseBranch.getValue();
    String head = prHeadBranch.getValue();

    if (title.isEmpty()) {
      prFeedbackLabel.setText("Title is required.");
      return;
    }
    if (base == null || head == null || base.equals(head)) {
      prFeedbackLabel.setText("Choose two different branches for base and compare.");
      return;
    }

    String fullName = repo.fullName();
    submitPrBtn.setDisable(true);
    prFeedbackLabel.setText("Creating pull request…");

    Thread.ofVirtual().start(() -> {
      var res = service.createPullRequest(fullName, title, body, head, base);
      Platform.runLater(() -> {
        submitPrBtn.setDisable(false);
        if (this.repo == null || !this.repo.fullName().equals(fullName))
          return;
        switch (res) {
          case GitHubResult.Success(var created) -> {
            prTitleField.clear();
            prBodyArea.clear();
            prFeedbackLabel.setText("");
            newPrFormCard.setVisible(false);
            newPrFormCard.setManaged(false);
            loadPullRequests();
          }
          case GitHubResult.Error(var code, var msg) ->
            prFeedbackLabel.setText("Error (" + code + "): " + msg);
          case GitHubResult.RateLimited(var resetAt) ->
            prFeedbackLabel.setText("Rate limited until " + DATE_FMT.format(resetAt));
          case GitHubResult.NotModified() -> {
          }
        }
      });
    });
  }

  @FXML
  private void handleCopyClone() {
    String url = cloneUrlField.getText();
    if (url != null && !url.isBlank()) {
      ClipboardContent content = new ClipboardContent();
      content.putString(url);
      Clipboard.getSystemClipboard().setContent(content);
      copyCloneBtn.setText("Copied!");
    }
  }

  @FXML
  private void handleOpenBrowser() {
    if (repo != null && repo.html_url() != null) {
      openUrl(repo.html_url());
    }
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

  @FXML
  private void handleBack() {
    this.repo = null;
    if (onBack != null) {
      onBack.run();
    }
  }
}
