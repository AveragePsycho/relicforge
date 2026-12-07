# Visual QA records

- `../tools/qa/judge.py` + `.github/workflows/judge.yml`: the judge (Opus 5.5, advisory), off until the repo has an
  ANTHROPIC_API_KEY secret. Modes: calibrate, changed, texture, sweep.
- `rubric.md`: what a texture, model, family or screen is judged against (vanilla is the benchmark; keep when unsure).
- `verdicts.jsonl`: every visual call made so far, one JSON object per line, append-only; later lines win for the same
  asset. Seeded 2026-12-07 from plan 09's triage (1,083 block texture calls across phases A to D, the 185 fixes painted
  and playtested) and Jams's rejection of rf808's indexed repaint. Keep counts are re-measured on today's textures, so
  they differ by a few from the triage sheets (textures renamed or added since). `tools/qa/ledger.py` checks, shows,
  counts and appends; CI runs its check.

The automated layers that feed this: asset file checks and tiling (`ModelAssetsTest`, `TilingTest`), screen layout
(`ScreenLayoutTest`), and the photo booth (`.github/workflows/photo-booth.yml`, `tools/photo_booth/report.py`).
