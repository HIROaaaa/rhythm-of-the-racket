# Repository Engineering Conventions

1. **Workspace Isolation**: Store all session handoffs, stage plans, audit reports, manual logs, and local scripts under `.ai/` (`.ai/handoffs/`, `.ai/plans/`, `.ai/audits/`, `.ai/logs/`, `.ai/scripts/`). Never commit them to the repository root or `docs/`.
2. **Source Comment Hygiene**: Keep code comments focused on implementation intent, physical constraints, and boundary invariants. Do not record conversation history, feedback rounds, internal section numbers, or local paths.
3. **Dual-Branch Build Rules**: Only `main` (MC 1.20.1 Forge / JDK 17, supports root `./gradlew build`) and `mc/1.21.1` (MC 1.21.1 NeoForge / JDK 21, requires launching Gradle with JDK 21) are actively maintained. Never hardcode local JDK paths in `gradle.properties`.
4. **Architecture & Package Boundaries**: Root package is `io.github.hiroaaaa.ballsports` and `MOD_ID` is fixed as `ballsports`. Keep `common/` compliant with `tools/java8_check.js` and `tools/arch_check.js`, and avoid static references to client-only classes from non-client packages.
5. **Versioning & Changelog**: Follow Semantic Versioning (use `-beta.x` for pre-releases; never overwrite published releases). Keep `CHANGELOG.md` concise and limited to player-facing changes and fixes.
