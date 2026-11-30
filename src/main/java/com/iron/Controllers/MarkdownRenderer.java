package com.iron.Controllers;

import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javafx.geometry.Insets;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

public final class MarkdownRenderer {

  private static final Pattern INLINE_PATTERN = Pattern.compile(
      "(\\[([^\\]]+)\\]\\(([^)]+)\\)|`([^`]+)`|\\*\\*([^*]+)\\*\\*|\\*([^*]+)\\*)");

  private MarkdownRenderer() {
  }

  public static VBox render(String markdown, Consumer<String> onLinkClick) {
    VBox root = new VBox(8.0);
    root.setPadding(new Insets(16.0));
    root.setFillWidth(true);
    root.setMaxWidth(Double.MAX_VALUE);
    root.setMinHeight(Region.USE_PREF_SIZE);
    root.setStyle("-fx-background-color: #0d1117;");

    if (markdown == null || markdown.isBlank()) {
      Label empty = new Label("(empty file)");
      empty.setStyle("-fx-text-fill: #8b949e;");
      root.getChildren().add(empty);
      return root;
    }

    String[] lines = markdown.split("\\R", -1);
    boolean inCodeBlock = false;
    StringBuilder codeBuffer = new StringBuilder();

    for (String line : lines) {
      String trimmed = line.trim();

      if (trimmed.startsWith("```")) {
        if (!inCodeBlock) {
          inCodeBlock = true;
          codeBuffer.setLength(0);
        } else {
          root.getChildren().add(createCodeBlock(codeBuffer.toString()));
          inCodeBlock = false;
        }
        continue;
      }

      if (inCodeBlock) {
        if (!codeBuffer.isEmpty())
          codeBuffer.append('\n');
        codeBuffer.append(line);
        continue;
      }

      if (trimmed.isEmpty()) {
        continue;
      }

      if (trimmed.equals("---") || trimmed.equals("***") || trimmed.equals("___")) {
        Region hr = new Region();
        hr.setPrefHeight(1.0);
        hr.setMaxWidth(Double.MAX_VALUE);
        hr.setStyle("-fx-background-color: #30363d;");
        root.getChildren().add(hr);
        continue;
      }

      if (trimmed.startsWith("#")) {
        int level = 0;
        while (level < trimmed.length() && trimmed.charAt(level) == '#') {
          level++;
        }
        if (level <= 6 && level < trimmed.length() && trimmed.charAt(level) == ' ') {
          String headingText = trimmed.substring(level + 1).trim();
          root.getChildren().add(createHeading(headingText, level, onLinkClick));
          if (level <= 2) {
            Region hr = new Region();
            hr.setPrefHeight(1.0);
            hr.setMaxWidth(Double.MAX_VALUE);
            hr.setStyle("-fx-background-color: #21262d;");
            root.getChildren().add(hr);
          }
          continue;
        }
      }

      if (trimmed.startsWith("> ")) {
        VBox quote = new VBox(parseInline(trimmed.substring(2), 13.0, "#8b949e", onLinkClick));
        quote.setPadding(new Insets(4, 0, 4, 12));
        quote.setStyle("-fx-border-color: #30363d; -fx-border-width: 0 0 0 3;");
        root.getChildren().add(quote);
        continue;
      }

      if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
        TextFlow bullet = parseInline("•  " + trimmed.substring(2), 13.0, "#e6edf3", onLinkClick);
        bullet.setPadding(new Insets(0, 0, 0, 12));
        root.getChildren().add(bullet);
        continue;
      }

      if (trimmed.matches("^\\d+\\.\\s+.*")) {
        TextFlow numbered = parseInline(trimmed, 13.0, "#e6edf3", onLinkClick);
        numbered.setPadding(new Insets(0, 0, 0, 12));
        root.getChildren().add(numbered);
        continue;
      }

      root.getChildren().add(parseInline(trimmed, 13.0, "#e6edf3", onLinkClick));
    }

    if (inCodeBlock && !codeBuffer.isEmpty()) {
      root.getChildren().add(createCodeBlock(codeBuffer.toString()));
    }

    return root;
  }

  private static TextFlow createHeading(String text, int level, Consumer<String> onLinkClick) {
    double size = switch (level) {
      case 1 -> 22.0;
      case 2 -> 18.0;
      case 3 -> 15.5;
      default -> 14.0;
    };
    TextFlow flow = parseInline(text, size, "#e6edf3", onLinkClick);
    flow.getChildren().forEach(node -> {
      if (node instanceof Text t) {
        t.setFont(Font.font(t.getFont().getFamily(), FontWeight.BOLD, size));
      }
    });
    flow.setPadding(new Insets(level == 1 ? 4 : 8, 0, 2, 0));
    return flow;
  }

  private static Label createCodeBlock(String code) {
    Label lbl = new Label(code);
    lbl.setWrapText(true);
    lbl.setMaxWidth(Double.MAX_VALUE);
    lbl.setPadding(new Insets(10, 12, 10, 12));
    lbl.setStyle(
        "-fx-font-family: 'JetBrains Mono', 'Consolas', monospace; "
            + "-fx-font-size: 12px; "
            + "-fx-text-fill: #e6edf3; "
            + "-fx-background-color: #161b22; "
            + "-fx-background-radius: 6; "
            + "-fx-border-color: #30363d; "
            + "-fx-border-radius: 6;");
    return lbl;
  }

  private static TextFlow parseInline(String text, double fontSize, String baseColor, Consumer<String> onLinkClick) {
    TextFlow flow = new TextFlow();
    flow.setMaxWidth(Double.MAX_VALUE);
    String cleaned = text.replaceAll("!\\[([^\\]]*)\\]\\([^)]+\\)", "[$1]");
    Matcher matcher = INLINE_PATTERN.matcher(cleaned);
    int lastEnd = 0;

    while (matcher.find()) {
      if (matcher.start() > lastEnd) {
        flow.getChildren().add(styledText(cleaned.substring(lastEnd, matcher.start()), fontSize, baseColor, false, false, false));
      }

      if (matcher.group(2) != null && matcher.group(3) != null) {
        String label = matcher.group(2);
        String url = matcher.group(3);
        Hyperlink link = new Hyperlink(label);
        link.setStyle("-fx-text-fill: #58a6ff; -fx-font-size: " + fontSize + "px; -fx-padding: 0;");
        if (onLinkClick != null && (url.startsWith("http://") || url.startsWith("https://"))) {
          link.setOnAction(e -> onLinkClick.accept(url));
        }
        flow.getChildren().add(link);
      } else if (matcher.group(4) != null) {
        flow.getChildren().add(styledText(" " + matcher.group(4) + " ", fontSize - 0.5, "#79c0ff", false, false, true));
      } else if (matcher.group(5) != null) {
        flow.getChildren().add(styledText(matcher.group(5), fontSize, baseColor, true, false, false));
      } else if (matcher.group(6) != null) {
        flow.getChildren().add(styledText(matcher.group(6), fontSize, baseColor, false, true, false));
      }

      lastEnd = matcher.end();
    }

    if (lastEnd < cleaned.length()) {
      flow.getChildren().add(styledText(cleaned.substring(lastEnd), fontSize, baseColor, false, false, false));
    }

    return flow;
  }

  private static Text styledText(String value, double size, String hexColor, boolean bold, boolean italic, boolean mono) {
    Text t = new Text(value);
    t.setFill(Color.web(hexColor));
    String family = mono ? "JetBrains Mono" : "System";
    t.setFont(Font.font(
        family,
        bold ? FontWeight.BOLD : FontWeight.NORMAL,
        italic ? FontPosture.ITALIC : FontPosture.REGULAR,
        size));
    return t;
  }
}
