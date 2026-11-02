# Verified source review — 2026-11-02

- `8bda4df` restored unit-error setter contracts for three race types. The earlier template/build checkpoint is `d60980a`; it is not new source coverage.
- Sync `getOrInit` and `getOrTryInit` were missing upstream's reentrant-initialization warning. Their runtime behavior was not changed in this documentation pass.
- Fallible initialization remains incomplete as a public API: upstream exposes generic errors `E`, while Kotlin hides the methods and callbacks as `internal` and uses `kotlin.Result<T>` restricted to `Throwable`. Changing visibility alone would not restore the error-type contract. Resolve the canonical shared result representation before exposing the full API; do not add a local substitute result type.
- `imp/ImpCs.kt` omits upstream's `Mutex<unsync.OnceCell<T>>` and `critical_section::with` guard. A plain unsynchronized call plus an atomic initialized flag does not preserve exclusion around initialization. The current CLI translation of `imp_cs.rs` retains the mutex/guard structure but is not claimed compilable. A faithful repair requires the platform critical-section provider and its reentrancy contract, not a guessed spin lock or suspending mutex. The workspace has no `critical-section-kotlin` project; the dependency graph records `critical-section` as unresolved external. Public sync cells currently select `imp.std`, not this backend.
- Previously validated at `8bda4df`: 67 JVM tests, 67 macOS ARM64 tests, four actual Rust oracle tests and global ktlint passed. Detekt had three package-path findings in the unchanged `imp` files. This review adds no runtime fixes, concurrency oracle coverage or platform validation.

The inventory below is historical tool output, not a completion or correctness assessment.

# Immediate Actions - High-Value Files

Based on AST analysis, here are the concrete next steps.

## Summary

- **Files Present:** 4/5 (80.0%)
- **Function parity:** 76/76 matched (target 123) — 100.0%
- **Class/type parity:** 12/12 matched (target 23) — 100.0%
- **Combined symbol parity:** 88/88 matched (target 146) — 100.0%
- **Average inline-code cosine:** 0.15 (function body across 4 matched files)
- **Average documentation cosine:** 0.23 (doc text across 4 matched files)
- **Cheat-zeroed Files:** 0
- **Critical Issues:** 4 files with <0.60 function similarity
- **Needs Review:** 0 files with 0.60-0.84 function similarity
- **Excellent:** 0 files with >=0.85 function similarity

## Priority 1: Fix Incomplete High-Dependency Files

No incomplete high-dependency files detected.

## Priority 2: Port Missing High-Value Files

Critical missing files (>10 dependencies):

No missing high-value files detected.

## Detailed Work Items

Every matched file is listed below with function and type symbol parity.

### 1. race

- **Target:** `race.Race`
- **Similarity:** 0.17
- **Dependents:** 0
- **Priority Score:** 4308.3
- **Functions:** 38/38 matched (target 67)
- **Missing functions:** _none_
- **Types:** 5/5 matched (target 14)
- **Missing types:** _none_

### 2. imp_std

- **Target:** `imp.ImpStd`
- **Similarity:** 0.15
- **Dependents:** 0
- **Priority Score:** 2408.5
- **Functions:** 20/20 matched (target 35)
- **Missing functions:** _none_
- **Types:** 4/4 matched (target 5)
- **Missing types:** _none_
- **Tests:** 6/6 matched

### 3. imp_pl

- **Target:** `imp.ImpPl`
- **Similarity:** 0.11
- **Dependents:** 0
- **Priority Score:** 1308.9
- **Functions:** 11/11 matched (target 14)
- **Missing functions:** _none_
- **Types:** 2/2 matched (target 3)
- **Missing types:** _none_
- **Tests:** 1/1 matched

### 4. imp_cs

- **Target:** `imp.ImpCs`
- **Similarity:** 0.17
- **Dependents:** 0
- **Priority Score:** 808.3
- **Functions:** 7/7 matched
- **Missing functions:** _none_
- **Types:** 1/1 matched
- **Missing types:** _none_

## Success Criteria

For each file to be considered "complete":
- **Similarity ≥ 0.85** (Excellent threshold)
- All public APIs ported
- All tests ported
- Documentation ported
- port-lint header present

## Reexport / Wiring Modules

These files match `reexport_modules` patterns in `.ast_distance_config.json`. They are filtered out of
normal priority and missing-file ladders because they are wiring
modules, not direct logic ports. Consult them for call-site routing;
do not treat them as the next implementation target by default.

### Missing

| Source | Expected target | Deps | Source path | Expected path |
|--------|-----------------|------|-------------|---------------|
| `lib` | `Lib` | 0 | `lib.rs` | `Lib.kt` |

