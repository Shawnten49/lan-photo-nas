-- LanPhotoNAS HD face avatar cache, version 3.

PRAGMA foreign_keys = ON;

BEGIN IMMEDIATE;

ALTER TABLE media_faces
ADD COLUMN avatar_path TEXT;

ALTER TABLE media_faces
ADD COLUMN is_hd_avatar BOOLEAN NOT NULL DEFAULT 0;

CREATE INDEX IF NOT EXISTS ix_media_faces_hd_avatar
ON media_faces (is_hd_avatar, id);

COMMIT;
