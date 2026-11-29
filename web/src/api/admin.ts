import { apiClient } from "./client";
import type { AdminJob, MigrateRequest } from "./types";

export async function startLegacyScan(
  path: string,
  userId?: number,
): Promise<AdminJob> {
  const { data } = await apiClient.post<AdminJob>("/api/admin/scan_legacy", {
    path,
    ...(userId ? { user_id: userId } : {}),
  });
  return data;
}

export async function startMigration(
  payload: MigrateRequest,
): Promise<AdminJob> {
  const { data } = await apiClient.post<AdminJob>(
    "/api/admin/migrate_to_disk",
    payload,
  );
  return data;
}

export async function getAdminJob(jobId: string): Promise<AdminJob> {
  const { data } = await apiClient.get<AdminJob>(`/api/admin/jobs/${jobId}`);
  return data;
}

export function isTerminalJob(status: AdminJob["status"]): boolean {
  return [
    "completed",
    "completed_with_errors",
    "failed",
    "cancelled",
  ].includes(status);
}

