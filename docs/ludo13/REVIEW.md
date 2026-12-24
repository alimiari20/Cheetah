# Release review · 24 December 2026

Source under test is `92c1f8257edbb169174790a4c1e2909fe990c164`. The [test report](TESTING.md) records the release decision and evidence paths.

## Scope and findings

The clean build compiled 130 production Java files and 139 files in the Jupiter source tree. The project also tracks 25 independent Java test files. The review used source searches, focused code inspection, compilation, automated tests and packaged desktop runs. It does not certify a line-by-line independent review of every file.

| Finding | Resolution and check |
| --- | --- |
| All-games view grouped by mode, making some newer matches appear later | Sort completion timestamps across both sources. Resolve the selected view index back to the model before showing details or opening a replay. The regression places a team result between two regular ones across a year boundary. |
| Statistics could favor a local regular replay and repair a missing file | Use SQLite recording bytes first, then a read-only legacy file fallback. Missing replay-specific values remain unknown. |
| An inconsistent winner or home count could disagree with the board | Reconstruct and validate the frame before writing. Compare the latest result and final replay revision with the match header. The invalid-victory test confirms the original save survives rejection. |
| Language refresh erased both initial partner summaries | Bind each summary to the current pair. Refresh in Hebrew and English without editing either field and check both names. |
| Replay exposed internal piece IDs | Reuse the guide’s color and hero names. Capture attribution follows the acting seat. |
| Mixed test engines | Convert seven classes and remove Vintage. Preserve the complete standalone regression tools. |
| Intel macOS exact-only duplicate detection with the optional model installed | The original native loader reported a missing osx-x86_64 tokenizer. Use DJL API and tokenizers 0.29.0 together on Intel macOS. Keep 0.33.0 elsewhere. Rebuild the matching library directory. |

The semantic comparison initially failed on the sequence-diagram paraphrase in QuestionAnalysisTests. Inspection found the Intel Mac binary absent in 0.33.0. The corrected run used the same MiniLM model, vocabulary, paraphrase examples and threshold. The reported English pair scored 0.877042 with a 0.830 threshold. The packaged Java 17 question analysis, difficulty, editor workflow and administrator setup tests all exited successfully. An authentication exception in the editor log belongs to the test that attempts a save after logout.

## Data and security

- The SQLite schema is exported without data. Authentication remains under the existing protected profile files. SQLite mirrors verifier, lockout and audit data. The offline owner controls the OS profile and distribution. Keep backup files and external authentication keys private. Never use the evaluation account as a general deployment credential.
- Login, authorization expiry, logout during a modal decision, lockout recovery, account replacement and busy writers have dedicated fixtures. A waiting writer rechecks authorization. No new credential paths, secrets or authorization exemptions were introduced.
- Match values use bound parameters. Foreign keys and revision checks apply inside transactions. Digests detect accidental damage. They cannot establish the identity of a player or provide tamper resistance against someone controlling the local files. Interrupted work recovers the last committed state.
- Names are checked for empty, duplicate, overlong and control-character input in team setup. The CSV tests cover formula prefixes, embedded commas, escaping and shared results. Use the original regular eight-column contract or the separate UTF-8 team contract. Do not round-trip the team CSV as a regular ranking.
- The test profiles use synthetic names and the factory question bank. The evidence excludes profiles, verifier exports, authentication keys, raw desktop logs and unrelated windows. The schema includes table definitions only.
- The pinned model and tokenizer JSON passed the Ant SHA-256 checks. This review covers application controls and exercised behaviors. A full external dependency advisory review, independent penetration test and forensic audit were outside the measured evidence.

## Performance

The baseline is the fetched `146e7b36b26680a598833b2b3d7b29a62d541d2e` JAR. The candidate is the Ant JAR from the source above. Same Intel Mac and Temurin Java 17 runtime. Other regression work was running. These are local samples with scheduling noise. No speedup claim is inferred from them.

| Measurement | Baseline | Candidate |
| --- | ---: | ---: |
| Fresh-profile diagnostic, median wall time of three | 3.23 s | 2.84 s |
| Median user / system CPU time | 2.98 / 0.33 s | 2.88 / 0.30 s |
| Median maximum resident size | 96,182,272 B | 95,735,808 B |
| Restore 556 frames and sum turn and legal counts, median of seven | 181.117 ms | 152.131 ms |
| Hard AI selection p95 across 213 legal positions | 0.794 ms | 0.206 ms |
| Active read p50 across 100 samples | 2.041 ms | 2.906 ms |
| Revision save p50 across 100 samples | 4.780 ms | 5.569 ms |

Both restoration checksums were 71,670. The candidate spends more time on the measured persistence path, which now checks the board and result. Writes, database-backed history and statistics run in background workers. Higher storage cost is a trade-off for rejecting inconsistent state. No long-session heap or frame-rate guarantee follows from these samples.

In the final Jupiter SRS test, five samples per scenario gave worst observed times of 12 ms for board construction, 4 ms for regular roll and move, 109 ms for surprise, 176 ms for question and 21 ms for history save. The test thresholds were respectively 3,000, 1,000, 2,000, 2,000 and 3,000 ms.

See the [reproduction instructions](verification/README.md) for the timing and recovery probes. Playback uses a Swing timer stopped on dialog exit. Timers and late callbacks are covered by separate interaction tests. Reading very large replay histories still scales with recording length.
