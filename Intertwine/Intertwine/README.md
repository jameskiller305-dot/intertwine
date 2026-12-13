# Intertwine (Paper 1.21.11, Java 21)

## Build
- With Maven installed: `mvn package`, then take the jar from `target/`.
- No installs: upload this folder's contents to a GitHub repo (keep `.github`), open Actions,
  wait for "Build", download the Intertwine artifact and unzip it.

Put the jar in `plugins/` and restart.

## Use
- `/it give <player> <weapon|all>`, `/it list`, `/it reload` (op only)
- **F** (swap hands) = ability, **Sneak + F** = ultimate
- Cooldowns and damage multiplier are in `config.yml`.
