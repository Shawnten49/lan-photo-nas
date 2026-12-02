-- LanPhotoNAS face cluster management, version 2.
-- Adds persistent "ignore as passerby" state for media_faces.

PRAGMA foreign_keys = ON;

BEGIN IMMEDIATE;

ALTER TABLE media_faces
ADD COLUMN is_ignored BOOLEAN NOT NULL DEFAULT 0;

CREATE INDEX IF NOT EXISTS ix_media_faces_unassigned
ON media_faces (cluster_id, is_ignored, media_id);

COMMIT;
