-- Reference only. DatabaseInitializer runs the guarded migration in its own transaction.
-- Apply after V1 on a copy with the existing Regular Ludo games table.
BEGIN IMMEDIATE;
CREATE INDEX IF NOT EXISTS team_results ON team_matches(finished DESC) WHERE winner IS NOT NULL;
CREATE VIEW IF NOT EXISTS completed_matches AS
  SELECT 'REGULAR' AS mode, CAST(id AS TEXT) AS match_id, seconds*1000 AS elapsed_ms
    FROM games
  UNION ALL
  SELECT mode, id, elapsed FROM team_matches WHERE winner IS NOT NULL;
UPDATE mode_versions SET version=2 WHERE mode='LUDO13' AND version=1;
COMMIT;
