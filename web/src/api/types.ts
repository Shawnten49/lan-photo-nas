export type StorageType = "mac_local" | "external_disk";
export type StorageFilter = "all" | StorageType;
export type MediaType = "image" | "video";

export interface FamilyUser {
  id: number;
  username: string;
  display_name: string;
}

export interface AuthUser extends FamilyUser {
  is_admin: boolean;
}

export interface LoginResponse {
  access_token: string;
  token_type: "bearer";
  user: AuthUser;
}

export interface LicenseStatus {
  is_pro: boolean;
  license_id: string | null;
  tier: "FREE" | "PRO";
  trial_limit: number;
  current_count: number;
}

export interface MediaItem {
  id: number;
  user_id: number;
  username: string;
  display_name: string;
  file_hash: string;
  file_name: string;
  media_type: MediaType;
  taken_at: string;
  width: number;
  height: number;
  duration: number;
  storage_type: StorageType;
  disk_uuid: string | null;
  relative_path: string;
  folder_name: string;
  thumb_path: string;
  file_size: number;
  created_at: string;
  thumb_url: string;
  raw_url: string;
  disk_name: string | null;
  is_online: boolean;
  is_available: boolean;
}

export interface TimelineResponse {
  items: MediaItem[];
  total: number;
  page: number;
  page_size: number;
  total_pages: number;
  year: number | null;
  month: number | null;
  day: number | null;
  storage_type: StorageFilter;
  folder_name: string | null;
}

export interface TimelineParams {
  page?: number;
  page_size?: number;
  year?: number;
  month?: number;
  day?: number;
  storage_type?: StorageFilter;
  media_type?: MediaType;
  folder_name?: string;
  user_id?: number;
}

export interface MediaStats {
  total_items: number;
  total_images: number;
  total_videos: number;
  mac_local_count: number;
  external_disk_count: number;
  mac_local_bytes: number;
  external_disk_bytes: number;
}

export interface MediaFolderSummary {
  user_id: number;
  username: string;
  display_name: string;
  folder_name: string;
  cover_media_id: number;
  cover_thumb_url: string;
  cover_media_type: MediaType;
  media_count: number;
  total_size: number;
  storage_location: "mac_local" | "external_disk" | "mixed";
  mac_local_count: number;
  external_disk_count: number;
}

export type FaceScanStatus =
  | "idle"
  | "queued"
  | "running"
  | "completed"
  | "completed_with_errors"
  | "failed"
  | "cancelled";

export interface FaceScanProgress {
  job_id: string | null;
  user_id: number;
  status: FaceScanStatus;
  total_items: number;
  processed_items: number;
  succeeded_items: number;
  no_face_items: number;
  faces_detected: number;
  failed_items: number;
  pending_items: number;
  progress_percent: number;
  current_media_id: number | null;
  current_file_name: string | null;
  error_message: string | null;
  errors: string[];
  providers: string[];
  started_at: string | null;
  finished_at: string | null;
}

export interface FaceCluster {
  id: number;
  user_id: number;
  name: string;
  cover_face_id: number | null;
  face_count: number;
  is_hidden: boolean;
  created_at: string;
  cover_thumb_path: string | null;
  cover_thumb_url: string | null;
  cover_width: number | null;
  cover_height: number | null;
  avatar_path: string | null;
  avatar_url: string | null;
  is_hd_avatar: boolean;
  bbox_x1: number | null;
  bbox_y1: number | null;
  bbox_x2: number | null;
  bbox_y2: number | null;
}

export interface PersonFaceBox {
  id: number;
  bbox_x1: number;
  bbox_y1: number;
  bbox_x2: number;
  bbox_y2: number;
  det_score: number;
}

export interface PersonMediaItem extends MediaItem {
  face_ids: number[];
  faces: PersonFaceBox[];
}

export interface PersonMediaPage {
  cluster_id: number;
  total: number;
  page: number;
  page_size: number;
  total_pages: number;
  items: PersonMediaItem[];
}

export interface FaceClusterRunResult {
  user_id: number;
  incremental_matches: number;
  clusters_created: number;
  dbscan_faces: number;
  remaining_unclustered: number;
  duration_ms: number;
}

export interface FaceClusterDetachResult {
  action: "new_cluster" | "ignore";
  affected_faces: number;
  original_cluster: FaceCluster | null;
  new_cluster: FaceCluster | null;
}

export interface ArchiveRule {
  id: number;
  user_id: number;
  folder_name: string;
  start_date: string;
  end_date: string;
  created_at: string;
}

export interface ArchiveRuleCreate {
  folder_name: string;
  start_date: string;
  end_date?: string;
  apply_immediately: boolean;
  user_id?: number;
}

export interface StorageDisk {
  disk_uuid: string;
  disk_name: string;
  mount_path: string | null;
  is_online: boolean;
  last_seen_at: string | null;
}

export interface DiskMetadata {
  disk_uuid: string;
  disk_name: string;
  format_version: number;
}

export interface NetworkInfo {
  ips: string[];
  port: number;
  device_name: string;
  os_type: "windows" | "macos" | "linux" | "other";
  default_storage_path: string;
}

export interface SystemCapabilities {
  face_recognition: boolean;
}

export interface DiskCandidate {
  volume_name: string;
  mount_path: string;
  metadata: DiskMetadata | null;
}

export interface RegisterDiskRequest {
  mount_path: string;
  disk_name: string;
}

export type AdminJobType = "scan_legacy" | "migrate_to_disk";
export type AdminJobStatus =
  | "queued"
  | "running"
  | "completed"
  | "completed_with_errors"
  | "failed"
  | "cancelled";

export interface AdminJob {
  job_id: string;
  job_type: AdminJobType;
  status: AdminJobStatus;
  total_items: number;
  processed_items: number;
  succeeded_items: number;
  failed_items: number;
  progress_percent: number;
  current_path: string | null;
  error_message: string | null;
  result: Record<string, unknown> | null;
  created_at: string;
  started_at: string | null;
  finished_at: string | null;
}

export interface MigrateRequest {
  disk_uuid: string;
  user_id?: number;
  media_ids?: number[];
  year?: number;
  month?: number;
  folder_name?: string;
}

