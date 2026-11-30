package com.iron.Config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Properties;

public class AppConfig {

  private static final Properties props = new Properties();

  static {
    try (InputStream in = AppConfig.class.getResourceAsStream("/application.properties")) {
      if (in != null) {
        props.load(in);
      }
    } catch (IOException e) {
      throw new RuntimeException("Error cargando application.properties", e);
    }
  }

  public static String getGithubToken() {
    String token = props.getProperty("github.token");
    if (token == null || token.isBlank()) {
      throw new IllegalStateException("Falta github.token en application.properties");
    }
    return token.trim();
  }

  public static Path getLocalProjectsDir() {
    String configured = props.getProperty("local.projects.dir");
    if (configured != null && !configured.isBlank()) {
      return Path.of(configured.trim());
    }
    return Path.of(System.getProperty("user.home"), "Proyectos");
  }
}
