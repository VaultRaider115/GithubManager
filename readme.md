# GithubManager

App de escritorio (JavaFX) para explorar y gestionar repositorios de GitHub: listar repos, ver detalles (código, commits, ramas, PRs, issues), leer archivos, clonar localmente y crear issues/PRs.

## Requisitos

- JDK 25
- Maven

## Configuración

Copia `src/main/resources/application.properties.example` a `src/main/resources/application.properties` y pon tu token de GitHub:

```
github.token=ghp_TU_TOKEN
```

El token necesita permisos para leer tus repos y, si creas issues/PRs, permisos de escritura.

## Compilar y ejecutar

```bash
mvn clean package
mvn javafx:run
```

O ejecutar el JAR empaquetado en `target/`.

## Qué hace

- **Repositorios:** lista tus repos (públicos/privados/archivados), búsqueda local y exploración de GitHub (`stars:>10000` por defecto).
- **Detalle de repo:** pestañas de código (árbol de archivos con vista previa Markdown), commits, ramas, pull requests y issues.
- **Acciones:** clonar/pull de repos locales, abrir carpeta o terminal, copiar URL de clon, crear issues y pull requests.
- **Local:** inspecciona carpetas clonadas en `~/Proyectos` (configurable con `local.projects.dir`) y muestra rama actual y cambios sin commitear.

## Estructura

```
src/main/java/com/iron/
  App.java                 # punto de entrada JavaFX
  Config/AppConfig.java    # token y directorio de proyectos locales
  Controllers/             # controladores FXML + MarkdownRenderer
  Records/                 # registros de datos de GitHub (Repo, Issue, PR, ...)
  Services/                # GitHubService (API REST) y LocalRepoService (git local)
src/main/resources/com/iron/views/*.fxml   # vistas
src/main/resources/com/iron/css/*.css      # estilos
```

## Licencia

Sin licencia definida.
