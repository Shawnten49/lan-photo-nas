-- LanPhotoNAS face recognition schema, version 1.
-- This migration is intentionally idempotent for new tables and indexes.
-- For an existing database, run the ALTER TABLE statement only when
-- media_items.face_scanned does not already exist.

PRAGMA foreign_keys = ON;

BEGIN IMMEDIATE;

ALTER TABLE media_items
ADD COLUMN face_scanned BOOLEAN NOT NULL DEFAULT 0;

CREATE INDEX IF NOT EXISTS ix_media_items_face_scanned
ON media_items (face_scanned);

CREATE INDEX IF NOT EXISTS ix_media_items_face_pending
ON media_items (user_id, media_type, face_scanned, id);

CREATE TABLE IF NOT EXISTS face_clusters (
    id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL,
    name VARCHAR(128) NOT NULL DEFAULT '未命名人物',
    cover_face_id INTEGER,
    centroid_embedding BLOB,
    face_count INTEGER NOT NULL DEFAULT 0,
    is_hidden BOOLEAN NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_face_clusters_face_count CHECK (face_count >= 0),
    FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS ix_face_clusters_user
ON face_clusters (user_id);

CREATE INDEX IF NOT EXISTS ix_face_clusters_user_hidden
ON face_clusters (user_id, is_hidden);

CREATE TABLE IF NOT EXISTS media_faces (
    id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
    media_id INTEGER NOT NULL,
    cluster_id INTEGER,
    bbox_x1 FLOAT NOT NULL,
    bbox_y1 FLOAT NOT NULL,
    bbox_x2 FLOAT NOT NULL,
    bbox_y2 FLOAT NOT NULL,
    det_score FLOAT NOT NULL,
    embedding BLOB NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_media_faces_bbox_x1
        CHECK (bbox_x1 >= 0.0 AND bbox_x1 <= 1.0),
    CONSTRAINT ck_media_faces_bbox_y1
        CHECK (bbox_y1 >= 0.0 AND bbox_y1 <= 1.0),
    CONSTRAINT ck_media_faces_bbox_x2
        CHECK (bbox_x2 >= 0.0 AND bbox_x2 <= 1.0),
    CONSTRAINT ck_media_faces_bbox_y2
        CHECK (bbox_y2 >= 0.0 AND bbox_y2 <= 1.0),
    CONSTRAINT ck_media_faces_bbox_order
        CHECK (bbox_x2 > bbox_x1 AND bbox_y2 > bbox_y1),
    CONSTRAINT ck_media_faces_det_score
        CHECK (det_score >= 0.0 AND det_score <= 1.0),
    FOREIGN KEY (media_id) REFERENCES media_items (id) ON DELETE CASCADE,
    FOREIGN KEY (cluster_id) REFERENCES face_clusters (id) ON DELETE SET NULL
);

CREATE INDEX IF NOT EXISTS ix_media_faces_media
ON media_faces (media_id);

CREATE INDEX IF NOT EXISTS ix_media_faces_cluster
ON media_faces (cluster_id);

COMMIT;
